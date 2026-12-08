package com.wafflehq.lightdeck.domain.trv

import com.wafflehq.homeserver.shared.model.ValveLimits
import kotlin.math.ceil
import kotlin.math.floor

object TrvTemperature {
    const val MIN_CELSIUS = ValveLimits.MIN_CELSIUS
    const val MAX_CELSIUS = ValveLimits.MAX_CELSIUS
    const val STEP_CELSIUS = ValveLimits.STEP_CELSIUS
    const val DEFAULT_CELSIUS = 20.0

    private const val TOLERANCE = 1e-6

    fun warmer(celsius: Double): Double =
        clamp((floor(celsius / STEP_CELSIUS + TOLERANCE) + 1) * STEP_CELSIUS)

    fun colder(celsius: Double): Double =
        clamp((ceil(celsius / STEP_CELSIUS - TOLERANCE) - 1) * STEP_CELSIUS)

    fun clamp(celsius: Double): Double = ValveLimits.clampTarget(celsius)
}
