package com.wafflehq.homeserver.shared.model

import kotlinx.serialization.Serializable

@Serializable
enum class EventSource { HUE, VALVE, ROUTINE, SYSTEM, SENSOR }

@Serializable
data class EventDto(
    val id: Long,
    val timestamp: String,
    val source: EventSource,
    val type: String,
    val subjectId: String? = null,
    val subjectName: String? = null,
    val value: String? = null,
    val message: String? = null,
)

@Serializable
data class EventPageDto(val events: List<EventDto>, val nextBefore: Long? = null)

@Serializable
data class ServerStatusDto(
    val version: String,
    val startedAt: String,
    val now: String,
    val bridge: BridgeStatusDto,
    val bluetoothAvailable: Boolean,
    val valveCount: Int,
    val routineCount: Int,
    val locationConfigured: Boolean,
    val sunrise: String? = null,
    val sunset: String? = null,
    val sensorCount: Int = 0,
)

@Serializable
data class ServerSettingsDto(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val valvePollMinutes: Int = DEFAULT_VALVE_POLL_MINUTES,
    val eventRetentionDays: Int = DEFAULT_EVENT_RETENTION_DAYS,
) {
    companion object {
        const val DEFAULT_VALVE_POLL_MINUTES = 15
        const val DEFAULT_EVENT_RETENTION_DAYS = 30
        const val MIN_VALVE_POLL_MINUTES = 1
        const val MAX_VALVE_POLL_MINUTES = 240
        const val MIN_RETENTION_DAYS = 1
        const val MAX_RETENTION_DAYS = 365
    }
}

@Serializable
data class ErrorDto(val code: String, val message: String, val details: List<String> = emptyList())

object ErrorCodes {
    const val BAD_REQUEST = "bad_request"
    const val NOT_FOUND = "not_found"
    const val UNAUTHORIZED = "unauthorized"
    const val VALIDATION = "validation"
    const val BRIDGE_NOT_CONFIGURED = "bridge_not_configured"
    const val BRIDGE_UNREACHABLE = "bridge_unreachable"
    const val BRIDGE_UNAUTHORIZED = "bridge_unauthorized"
    const val BRIDGE_ERROR = "bridge_error"
    const val LINK_BUTTON_NOT_PRESSED = "link_button_not_pressed"
    const val CERTIFICATE_MISMATCH = "certificate_mismatch"
    const val BLUETOOTH_UNAVAILABLE = "bluetooth_unavailable"
    const val VALVE_UNREACHABLE = "valve_unreachable"
    const val VALVE_ERROR = "valve_error"
    const val HEATING_LOCKED = "heating_locked"
    const val INTERNAL = "internal"
}
