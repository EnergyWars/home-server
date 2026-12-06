package com.wafflehq.lightdeck.domain.trv

import org.junit.Assert.assertEquals
import org.junit.Test

class TrvTemperatureTest {

    @Test
    fun `steps move in half degrees`() {
        assertEquals(21.5, TrvTemperature.warmer(21.0), 0.0)
        assertEquals(20.5, TrvTemperature.colder(21.0), 0.0)
    }

    @Test
    fun `values off the grid snap to the next step`() {
        assertEquals(21.5, TrvTemperature.warmer(21.2), 0.0)
        assertEquals(21.0, TrvTemperature.colder(21.2), 0.0)
    }

    @Test
    fun `values stay within the device limits`() {
        assertEquals(30.0, TrvTemperature.warmer(30.0), 0.0)
        assertEquals(4.0, TrvTemperature.colder(4.0), 0.0)
        assertEquals(4.0, TrvTemperature.clamp(-3.0), 0.0)
        assertEquals(30.0, TrvTemperature.clamp(99.0), 0.0)
    }
}
