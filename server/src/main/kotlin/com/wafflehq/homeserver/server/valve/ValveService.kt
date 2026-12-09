package com.wafflehq.homeserver.server.valve

import com.wafflehq.homeserver.core.valve.BleAdvertisement
import com.wafflehq.homeserver.core.valve.BleRadio
import com.wafflehq.homeserver.core.valve.BthomeBatteryParser
import com.wafflehq.homeserver.core.valve.ShellyValveClient
import com.wafflehq.homeserver.core.valve.ValveCandidates
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.server.TimeSource
import com.wafflehq.homeserver.core.valve.ClockTime
import com.wafflehq.homeserver.server.events.EventBus
import com.wafflehq.homeserver.server.events.HomeEvent
import com.wafflehq.homeserver.server.history.ValveSampleSink
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.server.persistence.StoredValve
import com.wafflehq.homeserver.server.persistence.ValveRepository
import com.wafflehq.homeserver.shared.heating.HeatingRequest
import com.wafflehq.homeserver.shared.model.HeatingMode
import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.homeserver.shared.model.LockOffMode
import com.wafflehq.homeserver.shared.model.ValveCandidateDto
import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.homeserver.shared.model.ValveLimits
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

interface HeatingGuard {
    fun lockedBy(address: String): List<String>

    fun childLockEnforced(address: String): Boolean

    suspend fun switchedOff(address: String)

    object Open : HeatingGuard {
        override fun lockedBy(address: String): List<String> = emptyList()

        override fun childLockEnforced(address: String): Boolean = false

        override suspend fun switchedOff(address: String) = Unit
    }
}

class HeatingLockedException(val locks: List<String>) : Exception("heating locked: ${locks.joinToString()}")

class ValveService(
    private val radio: BleRadio,
    private val client: ShellyValveClient,
    private val repository: ValveRepository,
    private val settings: SettingsRepository,
    private val bus: EventBus,
    private val time: TimeSource,
    private val history: ValveSampleSink = ValveSampleSink.None,
    private val scanDurationMs: Long = DEFAULT_SCAN_MS,
    private val batteryScanMs: Long = BATTERY_SCAN_MS,
) {
    private val log = LoggerFactory.getLogger(ValveService::class.java)
    private val states = ConcurrentHashMap<String, ValveState>()
    private var poller: Job? = null

    @Volatile var guard: HeatingGuard = HeatingGuard.Open

    @Volatile var roomTemperature: (String) -> Double? = { null }

    private data class ValveState(
        val status: ValveStatusDto? = null,
        val offset: Double? = null,
        val battery: Int? = null,
        val updated: String? = null,
        val error: String? = null,
    )

    val bluetoothAvailable: Boolean get() = radio.available

    fun start(scope: CoroutineScope) {
        poller?.cancel()
        poller = scope.launch {
            while (isActive) {
                pollAll()
                delay(settings.serverSettings().valvePollMinutes.coerceAtLeast(1) * MINUTE_MS)
            }
        }
    }

    fun stop() {
        poller?.cancel()
        poller = null
    }

    suspend fun pollAll() {
        val valves = repository.all()
        if (valves.isEmpty() || !radio.available) return
        runCatching { updateBatteries(radio.scan(batteryScanMs)) }
            .onFailure {
                if (it is CancellationException) throw it
                log.warn("Valve battery scan failed: {}", it.message)
            }
        valves.forEach { valve ->
            try {
                refresh(valve.address)
            } catch (error: CancellationException) {
                throw error
            } catch (error: ValveException) {
                log.warn("Valve {} poll failed: {}", valve.address, error.message)
            }
        }
    }

    suspend fun list(): List<ValveDto> = repository.all().map { it.toDto() }

    suspend fun get(address: String): ValveDto = require(address).toDto()

    fun status(address: String): ValveStatusDto? = states[address]?.status

    suspend fun scan(): List<ValveCandidateDto> {
        val advertisements = radio.scan(scanDurationMs)
        updateBatteries(advertisements)
        val known = repository.all().map { it.address }.toSet()
        return ValveCandidates.from(advertisements).filterNot { it.address in known }
    }

    suspend fun add(address: String, name: String): ValveDto {
        val normalized = ValveCandidates.normalizeAddress(address) ?: throw IllegalArgumentException("invalid address")
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_NAME_LENGTH) throw IllegalArgumentException("invalid name")
        radio.pair(normalized)
        val status = client.readStatus(normalized)
        repository.upsert(StoredValve(normalized, trimmed))
        record(normalized, trimmed, status)
        return get(normalized)
    }

    suspend fun rename(address: String, name: String): ValveDto {
        val valve = require(address)
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_NAME_LENGTH) throw IllegalArgumentException("invalid name")
        repository.upsert(valve.copy(name = trimmed))
        return get(valve.address)
    }

    suspend fun remove(address: String) {
        val valve = require(address)
        repository.delete(valve.address)
        states.remove(valve.address)
        runCatching { radio.remove(valve.address) }
    }

    suspend fun refresh(address: String): ValveDto = command(address) { client.readStatus(it) }

    suspend fun setTarget(address: String, celsius: Double): ValveDto {
        if (celsius.isNaN()) throw IllegalArgumentException("invalid temperature")
        val target = ValveLimits.clampTarget(celsius)
        return heating(address, HeatingRequest.Target(target)) { client.setTarget(it, target) }
    }

    suspend fun setStage(address: String, level: Int): ValveDto {
        val stage = requireNotNull(HeatingStage.ofLevel(level)) { "invalid stage" }
        return heating(address, HeatingRequest.Stage(level)) { client.setStage(it, stage) }
    }

    suspend fun startBoost(address: String, durationSeconds: Int): ValveDto {
        if (durationSeconds !in 1..ValveLimits.MAX_BOOST_SECONDS) throw IllegalArgumentException("invalid duration")
        return heating(address, HeatingRequest.Boost) { client.startBoost(it, durationSeconds) }
    }

    suspend fun stopBoost(address: String): ValveDto = command(address) { client.stopBoost(it) }

    suspend fun setPosition(address: String, percent: Int): ValveDto {
        if (!ValveLimits.isPositionAllowed(percent)) throw IllegalArgumentException("invalid position")
        return heating(address, HeatingRequest.Position(percent)) { client.setPosition(it, percent) }
    }

    suspend fun resumeThermostat(address: String): ValveDto =
        heating(address, HeatingRequest.ResumeThermostat) { client.resumeThermostat(it) }

    suspend fun calibrate(address: String): ValveDto = heating(address, HeatingRequest.Calibrate) { client.calibrate(it) }

    suspend fun syncClock(address: String): ValveDto =
        command(address) { client.setClock(it, ClockTime.of(time.now(), time.zone)) }

    suspend fun setChildLock(address: String, locked: Boolean): ValveDto {
        val valve = require(address)
        if (!locked && guard.childLockEnforced(valve.address)) throw HeatingLockedException(guard.lockedBy(valve.address))
        return command(valve.address) { client.setChildLock(it, locked) }
    }

    suspend fun forceOff(address: String, mode: LockOffMode): ValveDto {
        if (states[address]?.status?.boostActive == true) command(address) { client.stopBoost(it) }
        return when (mode) {
            LockOffMode.FROST -> command(address) { client.setTarget(it, ValveLimits.MIN_CELSIUS) }
            LockOffMode.CLOSE -> command(address) { client.setPosition(it, ValveLimits.MIN_POSITION_PERCENT) }
        }
    }

    suspend fun childLock(address: String): Boolean {
        val valve = require(address)
        return guarded(valve.address) { client.readChildLock(valve.address) }
    }

    suspend fun forceChildLock(address: String, locked: Boolean): ValveDto =
        command(address) { client.setChildLock(it, locked) }

    suspend fun restore(address: String, previous: ValveStatusDto): ValveDto = command(address) { valve ->
        val stage = previous.stage
        val target = previous.targetCelsius
        when {
            previous.mode == HeatingMode.MANUAL ->
                client.setPosition(valve, previous.valvePercent ?: ValveLimits.DEFAULT_POSITION_PERCENT)
            stage != null -> client.setStage(valve, stage)
            target != null -> client.setTarget(valve, target)
            else -> client.resumeThermostat(valve)
        }
    }

    suspend fun setExternalSensor(address: String, sensorAddress: String?): ValveDto {
        val valve = require(address)
        repository.setExternalSensor(valve.address, sensorAddress)
        return get(valve.address)
    }

    suspend fun pushExternalTemperature(address: String, celsius: Double?): ValveDto =
        command(address) { client.setExternalTemperature(it, celsius) }

    private suspend fun heating(
        address: String,
        request: HeatingRequest,
        action: suspend (String) -> ValveStatusDto,
    ): ValveDto {
        val valve = require(address)
        val locks = guard.lockedBy(valve.address)
        if (locks.isNotEmpty() && request.heats) throw HeatingLockedException(locks)
        if (locks.isNotEmpty()) guard.switchedOff(valve.address)
        return command(valve.address, action)
    }

    suspend fun readOffset(address: String): ValveDto {
        val valve = require(address)
        val calibration = guarded(valve.address) { client.readCalibration(valve.address) }
        states.compute(valve.address) { _, state -> (state ?: ValveState()).copy(offset = calibration.offsetCelsius) }
        record(valve.address, valve.name, calibration.status)
        return get(valve.address)
    }

    suspend fun setOffset(address: String, offset: Double): ValveDto {
        if (!ValveLimits.isOffsetAllowed(offset)) throw IllegalArgumentException("offset out of range")
        val valve = require(address)
        val calibration = guarded(valve.address) { client.setOffset(valve.address, offset) }
        states.compute(valve.address) { _, state -> (state ?: ValveState()).copy(offset = calibration.offsetCelsius) }
        record(valve.address, valve.name, calibration.status)
        return get(valve.address)
    }

    private suspend fun command(address: String, action: suspend (String) -> ValveStatusDto): ValveDto {
        val valve = require(address)
        val started = System.nanoTime()
        val status = guarded(valve.address) { action(valve.address) }
        log.info(
            "Valve {} answered in {} ms: position={} minimum={} target={} thermostat={}",
            valve.address,
            (System.nanoTime() - started) / NANOS_PER_MS,
            status.valvePercent,
            status.minValvePercent,
            status.targetCelsius,
            status.thermostatEnabled,
        )
        record(valve.address, valve.name, status)
        return get(valve.address)
    }

    private suspend fun <T> guarded(address: String, block: suspend () -> T): T = try {
        block()
    } catch (error: ValveException) {
        states.compute(address) { _, state -> (state ?: ValveState()).copy(error = error.error.name) }
        throw error
    }

    private suspend fun record(address: String, name: String, status: ValveStatusDto) {
        val now = time.now()
        val previous = states[address]?.status
        states.compute(address) { _, state ->
            (state ?: ValveState()).copy(status = status, updated = now.toString(), error = null)
        }
        history.record(address, name, status, now)
        if (previous != status) bus.publish(HomeEvent.ValveStatusChanged(address, name, status, now))
        status.currentCelsius?.takeIf { it != previous?.currentCelsius }?.let { celsius ->
            bus.publish(HomeEvent.TemperatureChanged(TemperatureSource.VALVE, address, name, celsius, now))
        }
    }

    private suspend fun updateBatteries(advertisements: List<BleAdvertisement>) {
        val known = repository.all().map { it.address }.toSet()
        advertisements.forEach { advertisement ->
            val address = advertisement.address.uppercase()
            if (address !in known) return@forEach
            val battery = BthomeBatteryParser.batteryPercent(advertisement) ?: return@forEach
            states.compute(address) { _, state -> (state ?: ValveState()).copy(battery = battery) }
        }
    }

    private suspend fun require(address: String): StoredValve {
        val normalized = ValveCandidates.normalizeAddress(address)
            ?: throw ValveException(ValveError.UNKNOWN_VALVE, address)
        return repository.find(normalized) ?: throw ValveException(ValveError.UNKNOWN_VALVE, address)
    }

    private fun StoredValve.toDto(): ValveDto {
        val state = states[address]
        return ValveDto(
            address = address,
            name = name,
            status = state?.status,
            temperatureOffset = state?.offset,
            batteryPercent = state?.battery,
            lastUpdated = state?.updated,
            lastError = state?.error,
            lockedBy = guard.lockedBy(address),
            externalSensor = externalSensor,
            externalCelsius = externalSensor?.let(roomTemperature),
        )
    }

    companion object {
        const val DEFAULT_SCAN_MS = 15_000L
        const val BATTERY_SCAN_MS = 4_000L
        const val MAX_NAME_LENGTH = 60
        private const val MINUTE_MS = 60_000L
        private const val NANOS_PER_MS = 1_000_000L
    }
}
