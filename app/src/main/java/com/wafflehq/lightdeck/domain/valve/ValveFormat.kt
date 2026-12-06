package com.wafflehq.lightdeck.domain.valve

import com.wafflehq.homeserver.shared.model.ValveLimits
import java.util.Locale
import kotlin.math.roundToInt

object ValveFormat {
    fun celsius(value: Double?, locale: Locale = Locale.getDefault()): String =
        value?.let { String.format(locale, "%.1f °C", it) } ?: "–"

    fun step(current: Double, steps: Int): Double {
        val next = current + steps * ValveLimits.STEP_CELSIUS
        return ValveLimits.clampTarget((next / ValveLimits.STEP_CELSIUS).roundToInt() * ValveLimits.STEP_CELSIUS)
    }

    fun parseDecimal(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
}
