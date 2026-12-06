package com.wafflehq.lightdeck.domain.valve

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class ValveFormatTest {
    @Test
    fun `formats celsius with locale`() {
        assertEquals("21.5 °C", ValveFormat.celsius(21.5, Locale.US))
        assertEquals("21,5 °C", ValveFormat.celsius(21.5, Locale.GERMANY))
        assertEquals("–", ValveFormat.celsius(null))
    }

    @Test
    fun `step snaps and clamps`() {
        assertEquals(21.5, ValveFormat.step(21.0, 1), 0.0)
        assertEquals(20.5, ValveFormat.step(21.2, -1), 0.0)
        assertEquals(30.0, ValveFormat.step(29.8, 4), 0.0)
        assertEquals(4.0, ValveFormat.step(4.0, -2), 0.0)
    }

    @Test
    fun `parses decimals with comma or dot`() {
        assertEquals(21.5, ValveFormat.parseDecimal(" 21,5 ")!!, 0.0)
        assertEquals(-1.0, ValveFormat.parseDecimal("-1.0")!!, 0.0)
        assertNull(ValveFormat.parseDecimal("abc"))
        assertNull(ValveFormat.parseDecimal("NaN"))
        assertNull(ValveFormat.parseDecimal("Infinity"))
    }
}
