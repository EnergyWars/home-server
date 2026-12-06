package com.wafflehq.lightdeck.domain.trv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrvTemperatureOffsetTest {

    @Test
    fun `room temperatures are parsed with comma or dot`() {
        assertEquals(23.0, TrvTemperatureOffset.parse("23")!!, 0.0)
        assertEquals(23.4, TrvTemperatureOffset.parse(" 23,4 ")!!, 0.0)
        assertEquals(22.75, TrvTemperatureOffset.parse("22.75")!!, 0.0)
        assertEquals(-1.5, TrvTemperatureOffset.parse("-1,5")!!, 0.0)
    }

    @Test
    fun `invalid room temperatures are rejected`() {
        listOf("", " ", "abc", "23,", ",5", "1e3", "23,4,5", "1234", "--2", "NaN").forEach {
            assertNull(it, TrvTemperatureOffset.parse(it))
        }
    }

    @Test
    fun `the offset moves the measurement onto the room temperature`() {
        assertEquals(-3.8, TrvTemperatureOffset.forReference(26.8, 0.0, 23.0)!!, 0.0)
        assertEquals(-4.3, TrvTemperatureOffset.forReference(23.5, -3.8, 23.0)!!, 0.0)
        assertEquals(1.5, TrvTemperatureOffset.forReference(20.0, 0.0, 21.5)!!, 0.0)
        assertEquals(0.0, TrvTemperatureOffset.forReference(19.0, -2.0, 21.0)!!, 0.0)
    }

    @Test
    fun `offsets beyond the device limit are refused`() {
        assertEquals(-12.5, TrvTemperatureOffset.forReference(35.5, 0.0, 23.0)!!, 0.0)
        assertNull(TrvTemperatureOffset.forReference(35.6, 0.0, 23.0))
        assertNull(TrvTemperatureOffset.forReference(20.0, 5.0, 28.0))
    }

    @Test
    fun `sent offsets are rounded and limited`() {
        assertEquals(12.5, TrvTemperatureOffset.clamp(40.0), 0.0)
        assertEquals(-12.5, TrvTemperatureOffset.clamp(-40.0), 0.0)
        assertEquals(-3.8, TrvTemperatureOffset.clamp(-3.79), 0.0)
        assertEquals(Double.POSITIVE_INFINITY, 1 / TrvTemperatureOffset.clamp(-0.01), 0.0)
    }
}
