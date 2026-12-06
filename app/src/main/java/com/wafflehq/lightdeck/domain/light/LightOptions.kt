package com.wafflehq.lightdeck.domain.light

import androidx.annotation.StringRes
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.homeserver.shared.model.XyColor

data class GradientPalette(@param:StringRes val nameRes: Int, val hues: List<Float>) {
    fun points(count: Int): List<XyColor> {
        val size = count.coerceAtLeast(2)
        return List(size) { index ->
            val position = index * (hues.size - 1).toFloat() / (size - 1)
            LightColorMath.hueToXy(hues[position.toInt().coerceAtMost(hues.lastIndex)])
        }
    }
}

object LightOptions {
    const val NO_EFFECT = "no_effect"
    const val NO_SIGNAL = "no_signal"
    const val ALERT_BREATHE = "breathe"
    const val DEFAULT_TIMED_MINUTES = 30
    const val DEFAULT_SIGNAL_SECONDS = 10

    val swatchHues: List<Float> = listOf(0f, 30f, 55f, 120f, 180f, 220f, 270f, 310f)

    val gradientPalettes: List<GradientPalette> = listOf(
        GradientPalette(R.string.gradient_sunset, listOf(0f, 20f, 40f)),
        GradientPalette(R.string.gradient_ocean, listOf(180f, 210f, 240f)),
        GradientPalette(R.string.gradient_forest, listOf(80f, 120f, 150f)),
        GradientPalette(R.string.gradient_aurora, listOf(140f, 200f, 280f)),
        GradientPalette(R.string.gradient_rainbow, listOf(0f, 60f, 120f, 240f, 300f)),
    )

    private val effectNames = mapOf(
        NO_EFFECT to R.string.effect_none,
        "candle" to R.string.effect_candle,
        "fire" to R.string.effect_fire,
        "prism" to R.string.effect_prism,
        "sparkle" to R.string.effect_sparkle,
        "opal" to R.string.effect_opal,
        "glisten" to R.string.effect_glisten,
        "underwater" to R.string.effect_underwater,
        "cosmos" to R.string.effect_cosmos,
        "sunbeam" to R.string.effect_sunbeam,
        "enchant" to R.string.effect_enchant,
        "sunrise" to R.string.effect_sunrise,
        "sunset" to R.string.effect_sunset,
    )

    private val signalNames = mapOf(
        NO_SIGNAL to R.string.signal_none,
        "on_off" to R.string.signal_on_off,
        "on_off_color" to R.string.signal_on_off_color,
        "alternating" to R.string.signal_alternating,
    )

    private val powerUpNames = mapOf(
        "safety" to R.string.powerup_safety,
        "powerfail" to R.string.powerup_powerfail,
        "last_on_state" to R.string.powerup_last_on_state,
        "custom" to R.string.powerup_custom,
    )

    val powerUpPresets: List<String> = powerUpNames.keys.toList()

    fun effectLabel(id: String): UiText = label(effectNames, id)

    fun signalLabel(id: String): UiText = label(signalNames, id)

    fun powerUpLabel(id: String): UiText = label(powerUpNames, id)

    private fun label(names: Map<String, Int>, id: String): UiText =
        names[id]?.let { UiText.Res(it) } ?: UiText.Plain(id.replace('_', ' ').replaceFirstChar { it.uppercase() })
}
