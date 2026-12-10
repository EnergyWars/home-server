package com.wafflehq.homeserver.shared.alexa

import com.wafflehq.homeserver.shared.model.XyColor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class HueSaturation(val hue: Int, val saturation: Int)

object AlexaColors {
    val WHITE = XyColor(0.3227, 0.329)
    const val DEFAULT_MIREK = 366

    fun xyOf(color: HueSaturation): XyColor {
        val (r, g, b) = rgbOf(color)
        val red = toLinear(r)
        val green = toLinear(g)
        val blue = toLinear(b)
        val x = red * 0.664511 + green * 0.154324 + blue * 0.162028
        val y = red * 0.283881 + green * 0.668433 + blue * 0.047685
        val z = red * 0.000088 + green * 0.072310 + blue * 0.986039
        val sum = x + y + z
        return XyColor(round(x / sum), round(y / sum))
    }

    fun hueSaturationOf(xy: XyColor): HueSaturation {
        if (xy.y <= 0.0) return HueSaturation(0, 0)
        val luminance = 1.0
        val x = luminance / xy.y * xy.x
        val z = luminance / xy.y * (1.0 - xy.x - xy.y)
        val linear = listOf(
            x * 1.656492 - luminance * 0.354851 - z * 0.255038,
            -x * 0.707196 + luminance * 1.655397 + z * 0.036152,
            x * 0.051713 - luminance * 0.121364 + z * 1.011530,
        ).map { it.coerceAtLeast(0.0) }
        val peak = linear.max()
        if (!(peak > 0.0)) return HueSaturation(0, 0)
        val (r, g, b) = linear.map { toGamma(it / peak) }
        return hsvOf(r, g, b)
    }

    private fun rgbOf(color: HueSaturation): Triple<Double, Double, Double> {
        val hue = color.hue.coerceIn(0, AlexaLimits.MAX_HUE) * DEGREES / AlexaLimits.MAX_HUE
        val saturation = color.saturation.coerceIn(0, AlexaLimits.MAX_SATURATION).toDouble() / AlexaLimits.MAX_SATURATION
        val sector = (hue / SECTOR_DEGREES).toInt() % SECTORS
        val fraction = hue / SECTOR_DEGREES - (hue / SECTOR_DEGREES).toInt()
        val p = 1.0 - saturation
        val q = 1.0 - saturation * fraction
        val t = 1.0 - saturation * (1.0 - fraction)
        return when (sector) {
            0 -> Triple(1.0, t, p)
            1 -> Triple(q, 1.0, p)
            2 -> Triple(p, 1.0, t)
            3 -> Triple(p, q, 1.0)
            4 -> Triple(t, p, 1.0)
            else -> Triple(1.0, p, q)
        }
    }

    private fun hsvOf(r: Double, g: Double, b: Double): HueSaturation {
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min
        val saturation = if (max <= 0.0) 0.0 else delta / max
        val degrees = when {
            delta <= 0.0 -> 0.0
            max == r -> SECTOR_DEGREES * (((g - b) / delta).mod(SECTORS.toDouble()))
            max == g -> SECTOR_DEGREES * ((b - r) / delta + 2.0)
            else -> SECTOR_DEGREES * ((r - g) / delta + 4.0)
        }
        return HueSaturation(
            (degrees / DEGREES * AlexaLimits.MAX_HUE).roundToInt().coerceIn(0, AlexaLimits.MAX_HUE),
            (saturation * AlexaLimits.MAX_SATURATION).roundToInt().coerceIn(0, AlexaLimits.MAX_SATURATION),
        )
    }

    private fun toLinear(value: Double): Double =
        if (value > 0.04045) ((value + 0.055) / 1.055).pow(2.4) else value / 12.92

    private fun toGamma(value: Double): Double =
        if (value <= 0.0031308) 12.92 * value else 1.055 * value.pow(1.0 / 2.4) - 0.055

    private fun round(value: Double): Double = (value * PRECISION).roundToLong() / PRECISION

    private const val DEGREES = 360.0
    private const val SECTOR_DEGREES = 60.0
    private const val SECTORS = 6
    private const val PRECISION = 10_000.0
}
