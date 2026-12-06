package com.wafflehq.lightdeck.domain.trv

import com.wafflehq.homeserver.shared.model.ValveLimits
import kotlin.math.abs
import kotlin.math.roundToLong

object TrvTemperatureOffset {
    const val LIMIT_CELSIUS = ValveLimits.MAX_OFFSET_CELSIUS

    private const val STEPS_PER_DEGREE = 10.0
    private const val TOLERANCE = 1e-6
    private val number = Regex("""^-?\d{1,3}([.,]\d+)?$""")

    fun parse(text: String): Double? = text.trim()
        .takeIf(number::matches)
        ?.replace(',', '.')
        ?.toDoubleOrNull()

    fun forReference(measuredCelsius: Double, currentOffsetCelsius: Double, referenceCelsius: Double): Double? =
        round(currentOffsetCelsius + referenceCelsius - measuredCelsius)
            .takeIf { abs(it) <= LIMIT_CELSIUS + TOLERANCE }

    fun clamp(celsius: Double): Double = round(celsius.coerceIn(-LIMIT_CELSIUS, LIMIT_CELSIUS))

    private fun round(celsius: Double): Double = (celsius * STEPS_PER_DEGREE).roundToLong() / STEPS_PER_DEGREE + 0.0
}
