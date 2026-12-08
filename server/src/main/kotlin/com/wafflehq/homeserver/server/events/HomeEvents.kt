package com.wafflehq.homeserver.server.events

import com.wafflehq.homeserver.shared.model.Brightness
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.shared.routine.TargetType
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.time.Instant

sealed interface HomeEvent {
    val at: Instant

    data class MotionChanged(
        val sensorId: String,
        val name: String,
        val motion: Boolean,
        override val at: Instant,
        val source: EventSource = EventSource.HUE,
    ) : HomeEvent

    data class LightLevelChanged(
        val lightLevelId: String,
        val name: String,
        val lux: Double,
        override val at: Instant,
        val source: EventSource = EventSource.HUE,
    ) : HomeEvent

    data class TemperatureChanged(
        val source: TemperatureSource,
        val sourceId: String,
        val name: String,
        val celsius: Double,
        override val at: Instant,
    ) : HomeEvent

    data class ButtonPressed(
        val buttonId: String,
        val name: String,
        val event: String,
        override val at: Instant,
        val source: EventSource = EventSource.HUE,
    ) : HomeEvent

    data class ContactChanged(val sensorId: String, val name: String, val open: Boolean, override val at: Instant) : HomeEvent

    data class HumidityChanged(val sensorId: String, val name: String, val percent: Int, override val at: Instant) : HomeEvent

    data class BrightnessChanged(
        val sensorId: String,
        val name: String,
        val brightness: Brightness,
        override val at: Instant,
    ) : HomeEvent

    data class HeatingLockChanged(val lockId: String, val name: String, val active: Boolean, override val at: Instant) : HomeEvent

    data class LightStateChanged(
        val targetType: TargetType,
        val targetId: String,
        val name: String,
        val on: Boolean,
        override val at: Instant,
    ) : HomeEvent

    data class ValveStatusChanged(
        val address: String,
        val name: String,
        val status: ValveStatusDto,
        override val at: Instant,
    ) : HomeEvent

    data class BridgeConnectionChanged(val connected: Boolean, val detail: String?, override val at: Instant) : HomeEvent

    data class RoutineFinished(
        val routineId: String,
        val name: String,
        val success: Boolean,
        val detail: String?,
        override val at: Instant,
    ) : HomeEvent
}

class EventBus {
    private val flow = MutableSharedFlow<HomeEvent>(extraBufferCapacity = BUFFER)

    val events: SharedFlow<HomeEvent> = flow.asSharedFlow()

    suspend fun publish(event: HomeEvent) = flow.emit(event)

    fun tryPublish(event: HomeEvent): Boolean = flow.tryEmit(event)

    private companion object {
        const val BUFFER = 256
    }
}
