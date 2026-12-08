package com.wafflehq.homeserver.server.events

import com.wafflehq.homeserver.server.TimeSource
import com.wafflehq.homeserver.server.persistence.EventRepository
import com.wafflehq.homeserver.server.persistence.NewEvent
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.shared.model.EventDto
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.homeserver.shared.routine.TargetType
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Duration

class EventRecorder(
    private val bus: EventBus,
    private val repository: EventRepository,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) {
    private val recorded = MutableSharedFlow<EventDto>(extraBufferCapacity = BUFFER)

    val events: SharedFlow<EventDto> = recorded.asSharedFlow()

    fun start(scope: CoroutineScope) {
        scope.launch { bus.events.collect { record(it) } }
        scope.launch {
            while (isActive) {
                prune()
                delay(PRUNE_INTERVAL_MS)
            }
        }
    }

    suspend fun record(event: HomeEvent): EventDto {
        val stored = repository.append(event.at, toNewEvent(event))
        recorded.emit(stored)
        return stored
    }

    suspend fun prune(): Int {
        val days = settings.serverSettings().eventRetentionDays.toLong()
        return repository.pruneBefore(time.now().minus(Duration.ofDays(days)))
    }

    companion object {
        private const val BUFFER = 128
        private const val PRUNE_INTERVAL_MS = 6 * 60 * 60 * 1000L

        fun toNewEvent(event: HomeEvent): NewEvent = when (event) {
            is HomeEvent.MotionChanged ->
                NewEvent(event.source, "motion", event.sensorId, event.name, event.motion.toString())
            is HomeEvent.LightLevelChanged ->
                NewEvent(event.source, "light_level", event.lightLevelId, event.name, event.lux.toString())
            is HomeEvent.TemperatureChanged -> NewEvent(
                when (event.source) {
                    TemperatureSource.VALVE -> EventSource.VALVE
                    TemperatureSource.BLE_SENSOR -> EventSource.SENSOR
                    TemperatureSource.HUE_SENSOR -> EventSource.HUE
                },
                "temperature",
                event.sourceId,
                event.name,
                event.celsius.toString(),
            )
            is HomeEvent.ButtonPressed -> NewEvent(event.source, "button", event.buttonId, event.name, event.event)
            is HomeEvent.LightStateChanged -> NewEvent(
                EventSource.HUE,
                if (event.targetType == TargetType.GROUP) "group_state" else "light_state",
                event.targetId,
                event.name,
                event.on.toString(),
            )
            is HomeEvent.ValveStatusChanged -> NewEvent(
                EventSource.VALVE,
                "valve_status",
                event.address,
                event.name,
                event.status.targetCelsius?.toString(),
                listOfNotNull(
                    event.status.currentCelsius?.let { "current=$it" },
                    event.status.valvePercent?.let { "position=$it" },
                    "boost=${event.status.boostActive}",
                ).joinToString(";"),
            )
            is HomeEvent.ContactChanged ->
                NewEvent(EventSource.SENSOR, "contact", event.sensorId, event.name, event.open.toString())
            is HomeEvent.HumidityChanged ->
                NewEvent(EventSource.SENSOR, "humidity", event.sensorId, event.name, event.percent.toString())
            is HomeEvent.BrightnessChanged ->
                NewEvent(EventSource.SENSOR, "brightness", event.sensorId, event.name, event.brightness.name.lowercase())
            is HomeEvent.HeatingLockChanged ->
                NewEvent(EventSource.SYSTEM, "heating_lock", event.lockId, event.name, event.active.toString())
            is HomeEvent.BridgeConnectionChanged ->
                NewEvent(EventSource.SYSTEM, "bridge_connection", null, null, event.connected.toString(), event.detail)
            is HomeEvent.RoutineFinished -> NewEvent(
                EventSource.ROUTINE,
                if (event.success) "routine_run" else "routine_failed",
                event.routineId,
                event.name,
                event.success.toString(),
                event.detail,
            )
        }
    }
}
