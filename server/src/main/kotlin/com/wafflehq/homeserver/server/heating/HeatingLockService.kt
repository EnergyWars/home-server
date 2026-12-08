package com.wafflehq.homeserver.server.heating

import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.server.TimeSource
import com.wafflehq.homeserver.server.events.EventBus
import com.wafflehq.homeserver.server.events.HomeEvent
import com.wafflehq.homeserver.server.persistence.HeatingLockRepository
import com.wafflehq.homeserver.server.persistence.LockedValveState
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.server.valve.HeatingGuard
import com.wafflehq.homeserver.server.valve.ValveService
import com.wafflehq.homeserver.shared.heating.ConditionResult
import com.wafflehq.homeserver.shared.heating.HeatingLockEvaluator
import com.wafflehq.homeserver.shared.heating.HeatingRules
import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.model.HeatingLockStatusDto
import com.wafflehq.homeserver.shared.model.LockOffMode
import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.util.ApiJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.Instant

class HeatingLockService(
    private val repository: HeatingLockRepository,
    private val settings: SettingsRepository,
    private val valves: ValveService,
    private val bus: EventBus,
    private val time: TimeSource,
    private val evaluate: suspend (ConditionDto) -> ConditionResult,
) : HeatingGuard {
    private val log = LoggerFactory.getLogger(HeatingLockService::class.java)
    private val evaluation = Mutex()
    private val enforcement = Mutex()
    private val pending = HashMap<String, Instant>()
    private var wake: Job? = null
    private var scope: CoroutineScope? = null
    private var startedAt: Instant? = null

    @Volatile private var locks: List<HeatingLockDto> = emptyList()

    @Volatile private var active: Set<String> = emptySet()

    suspend fun load() {
        locks = repository.all()
        active = settings.get(ACTIVE_KEY)
            ?.let { runCatching { ApiJson.decodeFromString(activeSerializer, it) }.getOrNull() }
            .orEmpty()
    }

    suspend fun start(scope: CoroutineScope) {
        this.scope = scope
        startedAt = time.now()
        load()
        valves.guard = this
        scope.launch { bus.events.collect { handle(it) } }
        scope.launch {
            while (isActive) {
                safely {
                    update()
                    supervise()
                }
                delay(TICK_MS)
            }
        }
    }

    private fun handle(event: HomeEvent) {
        when (event) {
            is HomeEvent.ContactChanged, is HomeEvent.HumidityChanged, is HomeEvent.TemperatureChanged,
            is HomeEvent.BrightnessChanged, is HomeEvent.MotionChanged, is HomeEvent.LightStateChanged,
            is HomeEvent.LightLevelChanged,
            -> launchSafely { update() }
            is HomeEvent.ValveStatusChanged ->
                if (lockedBy(event.address).isNotEmpty() && HeatingRules.isHeating(event.status)) launchSafely { enforce() }
            else -> Unit
        }
    }

    private fun launchSafely(block: suspend () -> Unit) {
        scope?.launch { safely(block) }
    }

    private suspend fun safely(block: suspend () -> Unit) {
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            log.warn("Evaluating heating locks failed: {}", error.message)
        }
    }

    fun all(): List<HeatingLockDto> = locks

    fun status(): HeatingLockStatusDto = HeatingLockStatusDto(locks.filter { it.enabled && it.id in active })

    override fun lockedBy(address: String): List<String> = status().locksFor(address).map { it.name }

    override fun childLockEnforced(address: String): Boolean = status().locksFor(address).any { it.childLock }

    override suspend fun switchedOff(address: String) = enforcement.withLock {
        val state = repository.lockedValves()[address] ?: return@withLock
        repository.saveLockedValve(address, state.copy(restore = null, restoreWanted = false))
    }

    suspend fun create(lock: HeatingLockDto): HeatingLockDto = repository.create(lock).also { reload() }

    suspend fun update(id: String, lock: HeatingLockDto): HeatingLockDto? = repository.update(id, lock)?.also { reload() }

    suspend fun delete(id: String): Boolean = repository.delete(id).also { if (it) reload() }

    private suspend fun reload() {
        evaluation.withLock { locks = repository.all() }
        update()
    }

    suspend fun update() {
        refreshActive()
        enforce()
    }

    suspend fun refreshActive() = evaluation.withLock {
        val now = time.now()
        val enabled = locks.filter { it.enabled }
        val next = active.filterTo(HashSet()) { id -> enabled.any { it.id == id } }
        pending.keys.retainAll { id -> enabled.any { it.id == id } }
        var due: Duration? = null
        val grace = startedAt?.let { STARTUP_GRACE - Duration.between(it, now) }?.takeIf { it > Duration.ZERO }
        enabled.forEach { lock ->
            val wanted = HeatingLockEvaluator.isTriggered(lock, evaluate)
            if (!wanted && lock.id in next && grace != null) {
                pending.remove(lock.id)
                if (due == null || grace < due) due = grace
                return@forEach
            }
            if (wanted == lock.id in next) {
                pending.remove(lock.id)
                return@forEach
            }
            val since = pending.getOrPut(lock.id) { now }
            val wait = Duration.ofSeconds((if (wanted) lock.delaySeconds else lock.releaseDelaySeconds).toLong())
            val remaining = wait - Duration.between(since, now)
            if (remaining <= Duration.ZERO) {
                if (wanted) next.add(lock.id) else next.remove(lock.id)
                pending.remove(lock.id)
            } else if (due == null || remaining < due) {
                due = remaining
            }
        }
        publishChanges(active, next, now)
        schedule(due)
    }

    private suspend fun publishChanges(before: Set<String>, after: Set<String>, now: Instant) {
        if (before == after) return
        active = after
        settings.put(ACTIVE_KEY, ApiJson.encodeToString(activeSerializer, after))
        ((before - after) + (after - before)).forEach { id ->
            val name = locks.firstOrNull { it.id == id }?.name.orEmpty()
            bus.publish(HomeEvent.HeatingLockChanged(id, name, id in after, now))
        }
    }

    private fun schedule(due: Duration?) {
        wake?.cancel()
        wake = if (due == null) {
            null
        } else {
            scope?.launch {
                delay(due.toMillis().coerceAtLeast(1))
                launchSafely { update() }
            }
        }
    }

    suspend fun enforce() = enforcement.withLock {
        val records = repository.lockedValves()
        val known = valves.list()
        (records.keys - known.map { it.address }.toSet()).forEach { repository.deleteLockedValve(it) }
        known.forEach { valve ->
            val applying = status().locksFor(valve.address)
            val record = records[valve.address]
            try {
                if (applying.isNotEmpty()) {
                    lock(valve, applying, record)
                } else if (record != null) {
                    release(valve.address, record)
                }
            } catch (error: ValveException) {
                log.warn("Enforcing heating lock on {} failed: {}", valve.address, error.message)
            }
        }
    }

    private suspend fun lock(valve: ValveDto, applying: List<HeatingLockDto>, record: LockedValveState?) {
        val mode = if (applying.any { it.offMode == LockOffMode.CLOSE }) LockOffMode.CLOSE else LockOffMode.FROST
        val childLock = applying.any { it.childLock }
        var state = record ?: LockedValveState(
            restore = runCatching { valves.refresh(valve.address).status }.getOrNull() ?: valve.status,
            restoreWanted = applying.all { it.restore },
        ).also { repository.saveLockedValve(valve.address, it) }
        val status = valves.status(valve.address)
        val drifted = status != null &&
            (HeatingRules.isHeating(status) || (mode == LockOffMode.CLOSE && status.thermostatEnabled))
        if (state.applied != mode || drifted) {
            valves.forceOff(valve.address, mode)
            state = state.copy(applied = mode)
            repository.saveLockedValve(valve.address, state)
        }
        if (childLock != state.childLockSet) {
            val before = if (childLock) valves.childLock(valve.address) else state.childLockBefore
            if (!before) valves.forceChildLock(valve.address, childLock)
            repository.saveLockedValve(valve.address, state.copy(childLockSet = childLock, childLockBefore = before))
        }
    }

    private suspend fun release(address: String, record: LockedValveState) {
        if (record.childLockSet) {
            if (!record.childLockBefore) valves.forceChildLock(address, false)
            repository.saveLockedValve(address, record.copy(childLockSet = false))
        }
        val previous = record.restore.takeIf { record.restoreWanted }
        if (previous != null) {
            valves.restore(address, previous)
        } else if (record.applied == LockOffMode.CLOSE) {
            valves.forceOff(address, LockOffMode.FROST)
        }
        repository.deleteLockedValve(address)
    }

    suspend fun supervise() {
        val now = time.now()
        valves.list()
            .filter { lockedBy(it.address).isNotEmpty() }
            .filter { valve ->
                val updated = valve.lastUpdated?.let { runCatching { Instant.parse(it) }.getOrNull() }
                updated == null || Duration.between(updated, now) >= SUPERVISE_AFTER
            }
            .forEach { valve ->
                try {
                    valves.refresh(valve.address)
                } catch (error: ValveException) {
                    log.warn("Checking locked valve {} failed: {}", valve.address, error.message)
                }
            }
    }

    private companion object {
        const val ACTIVE_KEY = "heating.activeLocks"
        const val TICK_MS = 30_000L
        val STARTUP_GRACE: Duration = Duration.ofMinutes(3)
        val SUPERVISE_AFTER: Duration = Duration.ofMinutes(5)
        val activeSerializer = SetSerializer(String.serializer())
    }
}
