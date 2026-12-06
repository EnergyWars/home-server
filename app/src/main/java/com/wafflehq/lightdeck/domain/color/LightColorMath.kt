package com.wafflehq.lightdeck.domain.color

import com.wafflehq.lightdeck.domain.model.LightColor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow

data class RgbColor(val red: Float, val green: Float, val blue: Float)

object LightColorMath {

    private const val WHITE_X = 0.3227
    private const val WHITE_Y = 0.3290

    fun previewOf(color: LightColor?): RgbColor = when (color) {
        is LightColor.Temperature -> kelvinToRgb(color.kelvin)
        is LightColor.Xy -> xyToRgb(color.x, color.y)
        null -> kelvinToRgb(LightColor.Temperature(DEFAULT_MIREK).kelvin)
    }

    fun kelvinToRgb(kelvin: Int): RgbColor {
        val t = kelvin.coerceIn(1_000, 40_000) / 100.0
        val red = if (t <= 66) 255.0 else 329.698727446 * (t - 60).pow(-0.1332047592)
        val green = if (t <= 66) {
            99.4708025861 * ln(t) - 161.1195681661
        } else {
            288.1221695283 * (t - 60).pow(-0.0755148492)
        }
        val blue = when {
            t >= 66 -> 255.0
            t <= 19 -> 0.0
            else -> 138.5177312231 * ln(t - 10) - 305.0447927307
        }
        return RgbColor(channel(red / 255.0), channel(green / 255.0), channel(blue / 255.0))
    }

    fun xyToRgb(x: Double, y: Double): RgbColor {
        if (y <= 0.0) return RgbColor(1f, 1f, 1f)
        val z = 1.0 - x - y
        val bigY = 1.0
        val bigX = bigY / y * x
        val bigZ = bigY / y * z
        var r = bigX * 1.656492 - bigY * 0.354851 - bigZ * 0.255038
        var g = -bigX * 0.707196 + bigY * 1.655397 + bigZ * 0.036152
        var b = bigX * 0.051713 - bigY * 0.121364 + bigZ * 1.011530
        val peak = max(r, max(g, b))
        if (peak > 1.0) {
            r /= peak
            g /= peak
            b /= peak
        }
        return RgbColor(channel(gamma(r)), channel(gamma(g)), channel(gamma(b)))
    }

    fun rgbToXy(rgb: RgbColor): LightColor.Xy {
        val r = inverseGamma(rgb.red.toDouble())
        val g = inverseGamma(rgb.green.toDouble())
        val b = inverseGamma(rgb.blue.toDouble())
        val bigX = r * 0.664511 + g * 0.154324 + b * 0.162028
        val bigY = r * 0.283881 + g * 0.668433 + b * 0.047685
        val bigZ = r * 0.000088 + g * 0.072310 + b * 0.986039
        val sum = bigX + bigY + bigZ
        if (sum <= 0.0) return LightColor.Xy(WHITE_X, WHITE_Y)
        return LightColor.Xy(round4(bigX / sum), round4(bigY / sum))
    }

    fun hueToRgb(hueDegrees: Float, saturation: Float = 1f): RgbColor {
        val h = ((hueDegrees % 360f) + 360f) % 360f / 60f
        val s = saturation.coerceIn(0f, 1f)
        val sector = h.toInt()
        val fraction = h - sector
        val p = 1f - s
        val q = 1f - s * fraction
        val t = 1f - s * (1f - fraction)
        return when (sector) {
            0 -> RgbColor(1f, t, p)
            1 -> RgbColor(q, 1f, p)
            2 -> RgbColor(p, 1f, t)
            3 -> RgbColor(p, q, 1f)
            4 -> RgbColor(t, p, 1f)
            else -> RgbColor(1f, p, q)
        }
    }

    private fun gamma(value: Double): Double =
        if (value <= 0.0031308) 12.92 * value else 1.055 * value.pow(1.0 / 2.4) - 0.055

    private fun inverseGamma(value: Double): Double =
        if (value > 0.04045) ((value + 0.055) / 1.055).pow(2.4) else value / 12.92

    private fun channel(value: Double): Float = value.coerceIn(0.0, 1.0).toFloat()

    private fun round4(value: Double): Double = kotlin.math.round(value * 10_000) / 10_000

    const val DEFAULT_MIREK = 370
}
