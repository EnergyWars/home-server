package com.wafflehq.lightdeck.domain.climate

import org.junit.Assert.assertEquals
import org.junit.Test

class TemperatureScaleTest {

    @Test
    fun `comfort range is solid green`() {
        listOf(19.0, 20.5, 22.0).forEach {
            assertEquals(TemperatureTone.COMFORT, TemperatureScale.tone(it))
            val mix = TemperatureScale.mix(it)
            assertEquals(TemperatureTone.COMFORT, if (mix.fraction == 1f) mix.to else mix.from)
        }
    }

    @Test
    fun `colder gets dark blue then light blue and warmer yellow then red`() {
        assertEquals(
            listOf(TemperatureTone.COLD, TemperatureTone.COOL, TemperatureTone.WARM, TemperatureTone.HOT),
            listOf(12.0, 17.0, 23.5, 28.0).map(TemperatureScale::tone),
        )
        assertEquals(ToneMix(TemperatureTone.COLD, TemperatureTone.COLD, 0f), TemperatureScale.mix(-5.0))
        assertEquals(ToneMix(TemperatureTone.HOT, TemperatureTone.HOT, 0f), TemperatureScale.mix(40.0))
        assertEquals(ToneMix(TemperatureTone.WARM, TemperatureTone.HOT, 0.5f), TemperatureScale.mix(25.0))
    }
}
