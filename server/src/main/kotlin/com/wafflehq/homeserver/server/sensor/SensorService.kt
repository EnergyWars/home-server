package com.wafflehq.homeserver.server.sensor

import com.wafflehq.homeserver.core.sensor.SensorFrame
import com.wafflehq.homeserver.core.sensor.SensorParsers
import com.wafflehq.homeserver.core.valve.BleAdvertisement
import com.wafflehq.homeserver.core.valve.BleRadio
import com.wafflehq.homeserver.core.valve.ValveCandidates
import com.wafflehq.homeserver.server.TimeSource
import com.wafflehq.homeserver.server.events.EventBus
import com.wafflehq.homeserver.server.events.HomeEvent
import com.wafflehq.homeserver.server.history.SensorSampleSink
import com.wafflehq.homeserver.server.persistence.SensorRepository
import com.wafflehq.homeserver.server.persistence.SensorSampleRecord
import com.wafflehq.homeserver.server.persistence.StoredSensor
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.homeserver.shared.model.SensorCandidateDto
import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.homeserver.shared.model.SensorLimits
import com.wafflehq.homeserver.shared.routine.ButtonEvents
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

class SensorService(
    private val radio: BleRadio,
    private val repository: SensorRepository,
    private val bus: EventBus,
    private val time: TimeSource,
    private val history: SensorSampleSink = SensorSampleSink.None,
    private val scanDurationMs: Long = DEFAULT_SCAN_MS,
) {
    private val log = LoggerFactory.getLogger(SensorService::class.java)
    private val states = ConcurrentHashMap<String, SensorState>()
    private val registered = MutableStateFlow<Set<String>>(emptySet())
    private val mutex = Mutex()

    private data class SensorState(
        val sensor: StoredSensor,
        val rssi: Int? = null,
        val buttonCounter: Int? = null,
        val packetId: Int? = null,
        val pressedAt: Instant? = null,
        val persistedAt: Instant? = null,
        val sampledAt: Instant? = null,
    )

    suspend fun load() = mutex.withLock {
        repository.all().forEach { states.putIfAbsent(it.address, SensorState(it)) }
        registered.value = states.keys.toSet()
    }

    suspend fun start(scope: CoroutineScope) {
        load()
        scope.launch {
            registered.map { it.isNotEmpty() }.distinctUntilChanged().collectLatest { needed -> if (needed) listen() }
        }
    }

    private suspend fun listen() = kotlinx.coroutines.coroutineScope {
        while (isActive) {
            try {
                radio.advertisements().collect { handle(it) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                log.warn("Listening for sensors failed: {}", error.message)
            }
            delay(RETRY_MS)
        }
    }

    suspend fun handle(advertisement: BleAdvertisement) {
        val address = advertisement.address.uppercase()
        if (address !in registered.value) return
        mutex.withLock {
            val state = states[address] ?: return
            val frame = SensorParsers.parse(state.sensor.kind, advertisement) ?: return
            states[address] = apply(state, frame, advertisement.rssi)
        }
    }

    private suspend fun apply(state: SensorState, frame: SensorFrame, rssi: Int?): SensorState {
        val now = time.now()
        val previous = state.sensor.reading
        val reading = previous.mergedWith(frame.reading)
        val sensor = state.sensor
        val contactChanged = reading.contactOpen != previous.contactOpen
        val updated = sensor.copy(
            reading = reading,
            lastSeen = now,
            contactChangedAt = if (contactChanged) now else sensor.contactChangedAt,
        )
        val address = sensor.address
        val name = sensor.name
        reading.contactOpen?.takeIf { contactChanged }?.let { bus.publish(HomeEvent.ContactChanged(address, name, it, now)) }
        reading.motion?.takeIf { it != previous.motion }
            ?.let { bus.publish(HomeEvent.MotionChanged(address, name, it, now, EventSource.SENSOR)) }
        reading.temperature?.takeIf { it != previous.temperature }
            ?.let { bus.publish(HomeEvent.TemperatureChanged(TemperatureSource.BLE_SENSOR, address, name, it, now)) }
        reading.humidity?.takeIf { it != previous.humidity }?.let { bus.publish(HomeEvent.HumidityChanged(address, name, it, now)) }
        reading.brightness?.takeIf { it != previous.brightness }
            ?.let { bus.publish(HomeEvent.BrightnessChanged(address, name, it, now)) }
        reading.lux?.takeIf { it != previous.lux }
            ?.let { bus.publish(HomeEvent.LightLevelChanged(address, name, it, now, EventSource.SENSOR)) }

        val pressed = isPress(state, frame, now)
        if (pressed) bus.publish(HomeEvent.ButtonPressed(address, name, ButtonEvents.SHORT_RELEASE, now, EventSource.SENSOR))

        val sample = contactChanged || sampleDue(state, previous.temperature != reading.temperature || previous.humidity != reading.humidity, now)
        if (sample) {
            history.record(SensorSampleRecord(address, now.toEpochMilli(), reading.temperature, reading.humidity, reading.contactOpen))
        }
        val persist = reading != previous || state.persistedAt == null || state.persistedAt.isOlderThan(PERSIST_INTERVAL, now)
        if (persist) repository.save(updated)
        return state.copy(
            sensor = updated,
            rssi = rssi ?: state.rssi,
            buttonCounter = frame.buttonCounter ?: state.buttonCounter,
            packetId = if (frame.buttonPressed) frame.packetId else state.packetId,
            pressedAt = if (pressed) now else state.pressedAt,
            persistedAt = if (persist) now else state.persistedAt,
            sampledAt = if (sample) now else state.sampledAt,
        )
    }

    private fun isPress(state: SensorState, frame: SensorFrame, now: Instant): Boolean {
        val counter = frame.buttonCounter
        if (counter != null) return state.buttonCounter != null && counter != state.buttonCounter
        if (!frame.buttonPressed) return false
        if (frame.packetId != null && frame.packetId == state.packetId) return false
        return frame.packetId != null || state.pressedAt?.isOlderThan(BUTTON_REPEAT, now) != false
    }

    private fun sampleDue(state: SensorState, changed: Boolean, now: Instant): Boolean {
        val last = state.sampledAt ?: return true
        return if (changed) last.isOlderThan(SAMPLE_INTERVAL, now) else last.isOlderThan(HEARTBEAT_INTERVAL, now)
    }

    private fun Instant.isOlderThan(age: Duration, now: Instant): Boolean = Duration.between(this, now) >= age

    fun list(): List<SensorDto> = states.values.map { it.toDto() }.sortedBy { it.name.lowercase() }

    fun find(address: String): SensorDto? = states[address.uppercase()]?.toDto()

    fun get(address: String): SensorDto = find(address) ?: throw UnknownSensorException(address)

    suspend fun scan(): List<SensorCandidateDto> {
        val known = registered.value
        return radio.scan(scanDurationMs)
            .filterNot { it.address.uppercase() in known }
            .mapNotNull { advertisement ->
                SensorParsers.identify(advertisement)?.let { frame ->
                    SensorCandidateDto(advertisement.address.uppercase(), frame.kind, advertisement.name, advertisement.rssi, frame.reading)
                }
            }
            .sortedByDescending { it.rssi ?: Int.MIN_VALUE }
    }

    suspend fun add(address: String, name: String, kind: SensorKind): SensorDto {
        val normalized = ValveCandidates.normalizeAddress(address) ?: throw IllegalArgumentException("invalid address")
        val trimmed = validName(name)
        mutex.withLock {
            val sensor = states[normalized]?.sensor?.takeIf { it.kind == kind }?.copy(name = trimmed)
                ?: StoredSensor(normalized, trimmed, kind)
            repository.save(sensor)
            states[normalized] = SensorState(sensor)
            registered.value = states.keys.toSet()
        }
        return get(normalized)
    }

    suspend fun rename(address: String, name: String): SensorDto {
        val trimmed = validName(name)
        mutex.withLock {
            val state = states[address.uppercase()] ?: throw UnknownSensorException(address)
            val sensor = state.sensor.copy(name = trimmed)
            repository.save(sensor)
            states[sensor.address] = state.copy(sensor = sensor)
        }
        return get(address)
    }

    suspend fun remove(address: String) {
        mutex.withLock {
            val state = states.remove(address.uppercase()) ?: throw UnknownSensorException(address)
            repository.delete(state.sensor.address)
            registered.value = states.keys.toSet()
        }
    }

    private fun validName(name: String): String =
        name.trim().also { require(it.isNotEmpty() && it.length <= SensorLimits.MAX_NAME_LENGTH) { "invalid name" } }

    private fun SensorState.toDto() = SensorDto(
        address = sensor.address,
        name = sensor.name,
        kind = sensor.kind,
        reading = sensor.reading,
        rssi = rssi,
        lastSeen = sensor.lastSeen?.toString(),
        contactChangedAt = sensor.contactChangedAt?.toString(),
        stale = sensor.lastSeen?.isOlderThan(Duration.ofMinutes(SensorLimits.STALE_AFTER_MINUTES), time.now()) ?: true,
    )

    companion object {
        const val DEFAULT_SCAN_MS = 15_000L
        private const val RETRY_MS = 30_000L
        private val PERSIST_INTERVAL = Duration.ofMinutes(1)
        private val SAMPLE_INTERVAL = Duration.ofMinutes(5)
        private val HEARTBEAT_INTERVAL = Duration.ofMinutes(30)
        private val BUTTON_REPEAT = Duration.ofMillis(2_500)
    }
}

class UnknownSensorException(address: String) : Exception("unknown sensor $address")
