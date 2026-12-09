package com.wafflehq.homeserver.server.sensor

import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.server.TimeSource
import com.wafflehq.homeserver.server.events.EventBus
import com.wafflehq.homeserver.server.events.HomeEvent
import com.wafflehq.homeserver.server.valve.ValveService
import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.Instant
import kotlin.math.abs

class ExternalTemperatureFeeder(
    private val valves: ValveService,
    private val sensors: SensorService,
    private val bus: EventBus,
    private val time: TimeSource,
) {
    private val log = LoggerFactory.getLogger(ExternalTemperatureFeeder::class.java)
    private val mutex = Mutex()
    private val sent = HashMap<String, Pair<Double?, Instant>>()

    init {
        valves.roomTemperature = ::temperatureOf
    }

    fun start(scope: CoroutineScope) {
        scope.launch {
            bus.events.collect { event ->
                if (event is HomeEvent.TemperatureChanged && event.source == TemperatureSource.BLE_SENSOR) {
                    scope.launch { feedAll(event.sourceId) }
                }
            }
        }
        scope.launch {
            while (isActive) {
                feedAll()
                delay(TICK_MS)
            }
        }
    }

    suspend fun assign(address: String, sensorAddress: String?): ValveDto {
        val sensor = sensorAddress?.let { sensors.get(it) }
        require(sensor == null || sensor.reading.temperature != null) { "sensor has no temperature" }
        val valve = valves.setExternalSensor(address, sensor?.address)
        if (sensor == null) release(valve.address) else {
            mutex.withLock { sent.remove(valve.address) }
            feed(valve)
        }
        return valves.get(valve.address)
    }

    suspend fun removeSensor(sensorAddress: String) {
        val assigned = valves.list().filter { it.externalSensor.equals(sensorAddress, ignoreCase = true) }
        sensors.remove(sensorAddress)
        assigned.forEach { release(it.address) }
    }

    private suspend fun release(address: String) = mutex.withLock {
        sent.remove(address)
        push(address, null)
    }

    suspend fun feedAll(sensorAddress: String? = null) {
        valves.list()
            .filter { it.externalSensor != null && (sensorAddress == null || it.externalSensor.equals(sensorAddress, ignoreCase = true)) }
            .forEach { feed(it) }
    }

    private suspend fun feed(valve: ValveDto) = mutex.withLock {
        val celsius = valve.externalSensor?.let(::temperatureOf)
        if (due(valve.address, celsius)) push(valve.address, celsius)
    }

    private fun temperatureOf(sensorAddress: String): Double? =
        sensors.find(sensorAddress)?.takeUnless { it.stale }?.reading?.temperature

    private fun due(address: String, celsius: Double?): Boolean {
        val (value, at) = sent[address] ?: return true
        val age = Duration.between(at, time.now())
        return when {
            celsius == null -> value != null
            value == null -> true
            abs(celsius - value) >= MIN_CHANGE -> age >= MIN_INTERVAL
            else -> age >= REFRESH_INTERVAL
        }
    }

    private suspend fun push(address: String, celsius: Double?) {
        try {
            valves.pushExternalTemperature(address, celsius)
            sent[address] = celsius to time.now()
        } catch (error: ValveException) {
            log.warn("Sending room temperature to {} failed: {}", address, error.message)
        }
    }

    companion object {
        private const val TICK_MS = 5 * 60_000L
        private const val MIN_CHANGE = 0.3
        private val MIN_INTERVAL = Duration.ofMinutes(2)
        private val REFRESH_INTERVAL = Duration.ofMinutes(15)
    }
}
