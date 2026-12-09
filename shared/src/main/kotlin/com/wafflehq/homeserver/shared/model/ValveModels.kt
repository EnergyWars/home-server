package com.wafflehq.homeserver.shared.model

import kotlinx.serialization.Serializable
import kotlin.math.abs

@Serializable
enum class ValveIssue { NOT_CALIBRATED, NOT_MOUNTED, BATTERY_LOW, EXTERNAL_TEMPERATURE_MISSING }

@Serializable
data class ValveStatusDto(
    val currentCelsius: Double? = null,
    val targetCelsius: Double? = null,
    val valvePercent: Int? = null,
    val boostActive: Boolean = false,
    val issues: Set<ValveIssue> = emptySet(),
    val minValvePercent: Int? = null,
    val thermostatEnabled: Boolean = true,
) {
    val mode: HeatingMode
        get() = when {
            !thermostatEnabled -> HeatingMode.MANUAL
            (minValvePercent ?: 0) > 0 || isFrostTarget -> HeatingMode.STAGE
            else -> HeatingMode.TEMPERATURE
        }

    val stage: HeatingStage? get() = if (mode == HeatingMode.STAGE) HeatingStage.of(minValvePercent ?: 0) else null

    private val isFrostTarget: Boolean get() = targetCelsius?.let { it <= ValveLimits.MIN_CELSIUS } == true
}

enum class HeatingMode { TEMPERATURE, STAGE, MANUAL }

enum class HeatingStage(val level: Int, val valvePercent: Int) {
    ZERO(0, 0),
    ONE(1, 15),
    TWO(2, 25),
    THREE(3, 35),
    FOUR(4, 50),
    FIVE(5, 99);

    fun isReachedBy(position: Int): Boolean =
        if (this == ZERO) position <= valvePercent else position >= valvePercent

    companion object {
        fun ofLevel(level: Int): HeatingStage? = entries.firstOrNull { it.level == level }

        fun of(valvePercent: Int): HeatingStage =
            if (valvePercent <= 0) ZERO else entries.filter { it != ZERO }.minBy { abs(it.valvePercent - valvePercent) }
    }
}

@Serializable
data class ValveDto(
    val address: String,
    val name: String,
    val status: ValveStatusDto? = null,
    val temperatureOffset: Double? = null,
    val batteryPercent: Int? = null,
    val lastUpdated: String? = null,
    val lastError: String? = null,
    val lockedBy: List<String> = emptyList(),
    val externalSensor: String? = null,
    val externalCelsius: Double? = null,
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
data class ValveStageRequest(val stage: Int)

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
