package com.wafflehq.homeserver.shared.util

import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

object LightLevels {
    private const val SCALE = 10_000.0

    fun toLux(lightLevel: Int): Double {
        if (lightLevel <= 0) return 0.0
        val lux = 10.0.pow((lightLevel - 1) / SCALE)
        return (lux * 10.0).roundToInt() / 10.0
    }

    fun fromLux(lux: Double): Int = if (lux <= 0.0) 0 else (SCALE * log10(lux) + 1).roundToInt()
}
