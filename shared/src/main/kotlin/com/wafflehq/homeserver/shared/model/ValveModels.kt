package com.wafflehq.homeserver.shared.model

import kotlinx.serialization.Serializable

@Serializable
enum class ValveIssue { NOT_CALIBRATED, NOT_MOUNTED, BATTERY_LOW, EXTERNAL_TEMPERATURE_MISSING }

@Serializable
data class ValveStatusDto(
    val currentCelsius: Double? = null,
    val targetCelsius: Double? = null,
    val valvePercent: Int? = null,
    val boostActive: Boolean = false,
    val issues: Set<ValveIssue> = emptySet(),
)

@Serializable
data class ValveDto(
    val address: String,
    val name: String,
    val status: ValveStatusDto? = null,
    val temperatureOffset: Double? = null,
    val batteryPercent: Int? = null,
    val lastUpdated: String? = null,
    val lastError: String? = null,
)

@Serializable
data class ValveCandidateDto(
    val address: String,
    val name: String?,
    val rssi: Int?,
    val likelyValve: Boolean,
)

@Serializable
data class AddValveRequest(val address: String, val name: String)

@Serializable
data class RenameValveRequest(val name: String)

@Serializable
data class ValveTargetRequest(val celsius: Double)

@Serializable
data class ValveBoostRequest(val durationSeconds: Int = ValveLimits.DEFAULT_BOOST_SECONDS)

@Serializable
data class ValvePositionRequest(val percent: Int)

@Serializable
data class ValveLockRequest(val locked: Boolean)

@Serializable
data class ValveOffsetRequest(val offsetCelsius: Double)

object ValveLimits {
    const val MIN_CELSIUS = 4.0
    const val MAX_CELSIUS = 30.0
    const val STEP_CELSIUS = 0.5
    const val MAX_OFFSET_CELSIUS = 12.5
    const val DEFAULT_BOOST_SECONDS = 1800
    const val MAX_BOOST_SECONDS = 86_400
    const val MIN_POSITION_PERCENT = 0
    const val MAX_POSITION_PERCENT = 100
    const val DEFAULT_POSITION_PERCENT = 0

    fun clampTarget(celsius: Double): Double = celsius.coerceIn(MIN_CELSIUS, MAX_CELSIUS)

    fun clampPosition(percent: Int): Int = percent.coerceIn(MIN_POSITION_PERCENT, MAX_POSITION_PERCENT)

    fun isPositionAllowed(percent: Int): Boolean = percent in MIN_POSITION_PERCENT..MAX_POSITION_PERCENT

    fun clampOffset(celsius: Double): Double = celsius.coerceIn(-MAX_OFFSET_CELSIUS, MAX_OFFSET_CELSIUS)

    fun offsetFor(currentOffset: Double, measuredCelsius: Double, referenceCelsius: Double): Double =
        Math.round((currentOffset + referenceCelsius - measuredCelsius) * 10.0) / 10.0

    fun isOffsetAllowed(offset: Double): Boolean = offset in -MAX_OFFSET_CELSIUS..MAX_OFFSET_CELSIUS
}
