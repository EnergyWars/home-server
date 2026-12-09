package com.wafflehq.homeserver.server.routine

import com.wafflehq.homeserver.server.TimeSource
import com.wafflehq.homeserver.server.events.EventBus
import com.wafflehq.homeserver.server.events.HomeEvent
import com.wafflehq.homeserver.server.persistence.RoutineRepository
import com.wafflehq.homeserver.shared.routine.BrightnessTrigger
import com.wafflehq.homeserver.shared.routine.ButtonTrigger
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.ContactTrigger
import com.wafflehq.homeserver.shared.routine.HumidityTrigger
import com.wafflehq.homeserver.shared.routine.DelayAction
import com.wafflehq.homeserver.shared.routine.IntervalTrigger
import com.wafflehq.homeserver.shared.routine.LightLevelTrigger
import com.wafflehq.homeserver.shared.routine.LightStateTrigger
import com.wafflehq.homeserver.shared.routine.MotionTrigger
import com.wafflehq.homeserver.shared.routine.NoMotionTrigger
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.routine.RoutineRunDto
import com.wafflehq.homeserver.shared.routine.SunEvent
import com.wafflehq.homeserver.shared.routine.SunTrigger
import com.wafflehq.homeserver.shared.routine.TemperatureTrigger
import com.wafflehq.homeserver.shared.routine.TimeTrigger
import com.wafflehq.homeserver.shared.util.TimeOfDay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import java.time.Instant
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap

class RoutineEngine(
    private val repository: RoutineRepository,
    private val executor: ActionExecutor,
    private val conditions: ConditionEvaluator,
    private val sun: SunSchedule,
    private val bus: EventBus,
    private val time: TimeSource,
) {
    private val log = LoggerFactory.getLogger(RoutineEngine::class.java)

    @Volatile private var routines: List<RoutineDto> = emptyList()
    private val running = ConcurrentHashMap<String, Job>()
    private val delayTimers = ConcurrentHashMap<String, Job>()
    private val crossingState = ConcurrentHashMap<String, Boolean>()
    private val lastStarted = ConcurrentHashMap<String, Instant>()
    private var lastTickMinute: ZonedDateTime? = null
    private lateinit var scope: CoroutineScope

    suspend fun start(scope: CoroutineScope) {
        this.scope = scope
        reload()
        scope.launch { bus.events.collect { handle(it) } }
        scope.launch { schedulerLoop() }
    }

    suspend fun reload() {
        val all = repository.all()
        all.forEach { routine ->
            routine.lastRunAt?.let { runCatching { Instant.parse(it) }.getOrNull() }?.let { lastStarted.putIfAbsent(routine.id, it) }
        }
        val enabled = all.filter { it.enabled }
        val ids = enabled.map { it.id }.toSet()
        running.keys.filterNot { it in ids }.forEach { running.remove(it)?.cancel() }
        delayTimers.keys.filterNot { key -> key.substringBefore(KEY_SEPARATOR) in ids }.forEach { delayTimers.remove(it)?.cancel() }
        crossingState.keys.removeIf { key -> key.substringBefore(KEY_SEPARATOR) !in ids }
        routines = enabled
    }

    fun activeRoutines(): List<RoutineDto> = routines

    suspend fun runNow(id: String): RoutineRunDto {
        val routine = repository.find(id) ?: return RoutineRunDto(id, false, REASON_NOT_FOUND)
        launchRun(routine, alternatives = listOf(emptyList()), ignoreCooldown = true)
        return RoutineRunDto(id, true)
    }

    private suspend fun schedulerLoop() {
        while (scope.isActive) {
            val now = time.now()
            val nextMinute = now.truncatedTo(ChronoUnit.MINUTES).plus(1, ChronoUnit.MINUTES)
            delay((nextMinute.toEpochMilli() - now.toEpochMilli()).coerceAtLeast(1))
            try {
                tick(time.localNow())
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                log.error("Scheduled routine check failed", error)
            }
        }
    }

    suspend fun tick(now: ZonedDateTime) {
        val minute = now.truncatedTo(ChronoUnit.MINUTES)
        if (minute == lastTickMinute) return
        lastTickMinute = minute
        val sunTimes = if (routines.any { r -> r.allBranches.any { b -> b.triggers.any { it is SunTrigger } } }) {
            sun.times(minute.toLocalDate(), minute.zone)
        } else {
            null
        }
        val epochMinute = minute.toEpochSecond() / SECONDS_PER_MINUTE
        routines.forEach { routine ->
            val fired = routine.allBranches.filter { branch ->
                branch.triggers.any { trigger ->
                    when (trigger) {
                        is TimeTrigger -> TimeOfDay.parse(trigger.at) == minute.toLocalTime() && minute.weekday() in trigger.days
                        is SunTrigger -> sunTimes != null && minute.weekday() in trigger.days && run {
                            val base = if (trigger.event == SunEvent.SUNRISE) sunTimes.sunrise else sunTimes.sunset
                            base.plusMinutes(trigger.offsetMinutes.toLong()) == minute.toLocalTime()
                        }
                        is IntervalTrigger -> trigger.minutes > 0 && epochMinute % trigger.minutes == 0L
                        else -> false
                    }
                }
            }
            if (fired.isNotEmpty()) launchRun(routine, fired.map { it.conditions })
        }
    }

    suspend fun handle(event: HomeEvent) {
        routines.forEach { routine ->
            val fired = routine.allBranches.filterIndexed { branch, entry ->
                var fire = false
                entry.triggers.forEachIndexed { index, trigger ->
                    val key = listOf(routine.id, branch, index).joinToString(KEY_SEPARATOR)
                    when (trigger) {
                        is MotionTrigger -> if (event is HomeEvent.MotionChanged && event.sensorId == trigger.sensorId && event.motion) fire = true
                        is NoMotionTrigger -> if (event is HomeEvent.MotionChanged && event.sensorId == trigger.sensorId) {
                            delayTimers.remove(key)?.cancel()
                            if (!event.motion) scheduleDelayed(key, routine.id, branch, trigger.minutes)
                        }
                        is ContactTrigger -> if (event is HomeEvent.ContactChanged &&
                            event.sensorId.equals(trigger.sensorId, ignoreCase = true)
                        ) {
                            delayTimers.remove(key)?.cancel()
                            if (event.open == trigger.open) {
                                if (trigger.minutes == 0) fire = true else scheduleDelayed(key, routine.id, branch, trigger.minutes)
                            }
                        }
                        is HumidityTrigger -> if (event is HomeEvent.HumidityChanged &&
                            event.sensorId.equals(trigger.sensorId, ignoreCase = true)
                        ) {
                            val satisfied = ConditionEvaluator.compare(event.percent.toDouble(), trigger.comparison, trigger.percent.toDouble())
                            fire = crossed(key, satisfied) || fire
                        }
                        is BrightnessTrigger -> if (event is HomeEvent.BrightnessChanged &&
                            event.sensorId.equals(trigger.sensorId, ignoreCase = true) && event.brightness == trigger.brightness
                        ) {
                            fire = true
                        }
                        is LightLevelTrigger -> if (event is HomeEvent.LightLevelChanged && event.lightLevelId == trigger.sensorId) {
                            fire = crossed(key, ConditionEvaluator.compare(event.lux, trigger.comparison, trigger.lux)) || fire
                        }
                        is TemperatureTrigger -> if (event is HomeEvent.TemperatureChanged &&
                            event.source == trigger.source && event.sourceId.equals(trigger.sourceId, ignoreCase = true)
                        ) {
                            fire = crossed(key, ConditionEvaluator.compare(event.celsius, trigger.comparison, trigger.celsius)) || fire
                        }
                        is ButtonTrigger -> if (event is HomeEvent.ButtonPressed && event.buttonId == trigger.buttonId && event.event == trigger.event) {
                            fire = true
                        }
                        is LightStateTrigger -> if (event is HomeEvent.LightStateChanged && event.targetType == trigger.targetType &&
                            event.targetId == trigger.targetId && event.on == trigger.on
                        ) {
                            fire = true
                        }
                        else -> Unit
                    }
                }
                fire
            }
            if (fired.isNotEmpty()) launchRun(routine, fired.map { it.conditions })
        }
    }

    private fun crossed(key: String, satisfied: Boolean): Boolean {
        val previous = crossingState.put(key, satisfied) ?: false
        return satisfied && !previous
    }

    private fun scheduleDelayed(key: String, routineId: String, branch: Int, minutes: Int) {
        delayTimers[key] = scope.launch {
            delay(minutes * MINUTE_MS)
            delayTimers.remove(key)
            val routine = routines.firstOrNull { it.id == routineId } ?: return@launch
            val entry = routine.allBranches.getOrNull(branch) ?: return@launch
            launchRun(routine, listOf(entry.conditions))
        }
    }

    private fun launchRun(routine: RoutineDto, alternatives: List<List<ConditionDto>>, ignoreCooldown: Boolean = false) {
        scope.launch {
            if (alternatives.none { conditions.allMet(it) }) return@launch
            val start = time.now()
            if (!ignoreCooldown && coolingDown(routine, start)) return@launch
            lastStarted[routine.id] = start
            val job = coroutineContext.job
            running.put(routine.id, job)?.cancel()
            try {
                execute(routine)
            } finally {
                running.remove(routine.id, job)
            }
        }
    }

    private fun coolingDown(routine: RoutineDto, now: Instant): Boolean {
        if (routine.cooldownSeconds <= 0) return false
        val last = lastStarted[routine.id] ?: return false
        return now.isBefore(last.plusSeconds(routine.cooldownSeconds.toLong()))
    }

    private suspend fun execute(routine: RoutineDto) {
        val failures = mutableListOf<String>()
        for (action in routine.actions) {
            if (action is DelayAction) {
                delay(action.seconds * SECOND_MS)
                continue
            }
            try {
                executor.execute(action)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                log.warn("Routine {} action {} failed: {}", routine.name, action::class.simpleName, error.message)
                failures += "${action::class.simpleName}: ${error.message ?: error::class.simpleName}"
            }
        }
        val result = if (failures.isEmpty()) RESULT_OK else failures.joinToString("; ").take(MAX_RESULT_LENGTH)
        val finished = time.now()
        repository.recordRun(routine.id, finished, result)
        log.info("Routine {} finished: {}", routine.name, result)
        bus.publish(HomeEvent.RoutineFinished(routine.id, routine.name, failures.isEmpty(), result.takeIf { failures.isNotEmpty() }, finished))
    }

    companion object {
        const val RESULT_OK = RoutineRunDto.RESULT_OK
        const val REASON_NOT_FOUND = "not_found"
        private const val KEY_SEPARATOR = "#"
        private const val MINUTE_MS = 60_000L
        private const val SECOND_MS = 1_000L
        private const val SECONDS_PER_MINUTE = 60L
        private const val MAX_RESULT_LENGTH = 500
    }
}
