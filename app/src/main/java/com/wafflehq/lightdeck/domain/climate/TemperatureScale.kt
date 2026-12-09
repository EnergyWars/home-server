package com.wafflehq.lightdeck.domain.climate

enum class TemperatureTone { COLD, COOL, COMFORT, WARM, HOT }

data class ToneMix(val from: TemperatureTone, val to: TemperatureTone, val fraction: Float)

object TemperatureScale {
    const val COMFORT_FROM = 19.0
    const val COMFORT_TO = 22.0

    private val stops = listOf(
        13.0 to TemperatureTone.COLD,
        18.0 to TemperatureTone.COOL,
        COMFORT_FROM to TemperatureTone.COMFORT,
        COMFORT_TO to TemperatureTone.COMFORT,
        23.0 to TemperatureTone.WARM,
        27.0 to TemperatureTone.HOT,
    )

    fun mix(celsius: Double): ToneMix {
        val upper = stops.indexOfFirst { celsius <= it.first }
        if (upper == 0) return solid(stops.first().second)
        if (upper < 0) return solid(stops.last().second)
        val (low, from) = stops[upper - 1]
        val (high, to) = stops[upper]
        return ToneMix(from, to, ((celsius - low) / (high - low)).toFloat())
    }

    fun tone(celsius: Double): TemperatureTone = when {
        celsius < stops[1].first - COOL_BAND -> TemperatureTone.COLD
        celsius < COMFORT_FROM -> TemperatureTone.COOL
        celsius <= COMFORT_TO -> TemperatureTone.COMFORT
        celsius < HOT_FROM -> TemperatureTone.WARM
        else -> TemperatureTone.HOT
    }

    private fun solid(tone: TemperatureTone) = ToneMix(tone, tone, 0f)

    private const val COOL_BAND = 2.0
    private const val HOT_FROM = 25.0
}
