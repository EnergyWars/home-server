package com.wafflehq.lightdeck.domain.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetDisplayTest {

    private val now = 10_000L

    private fun display(
        on: Boolean? = null,
        connection: WidgetConnection = WidgetConnection.CONNECTED,
        cooldownUntil: Long = 0L,
        cooldownSeconds: Int = 0,
    ) = WidgetDisplay.of(WidgetState(on, connection, cooldownUntil, cooldownSeconds), now)

    @Test
    fun `confirmed state shows on and off`() {
        assertEquals(WidgetDisplay(WidgetStatus.ON), display(on = true))
        assertEquals(WidgetDisplay(WidgetStatus.OFF), display(on = false))
        assertEquals(WidgetDisplay(WidgetStatus.UNKNOWN), display(on = null))
        assertTrue(display(on = true).active)
        assertFalse(display(on = false).active)
    }

    @Test
    fun `missing or failed connection never shows the last known state`() {
        assertEquals(WidgetStatus.UNKNOWN, display(on = true, connection = WidgetConnection.UNKNOWN).status)
        assertEquals(WidgetStatus.OFFLINE, display(on = true, connection = WidgetConnection.OFFLINE).status)
        assertEquals(WidgetStatus.ERROR, display(on = false, connection = WidgetConnection.ERROR).status)
        assertEquals(WidgetStatus.NOT_CONFIGURED, display(on = true, connection = WidgetConnection.NOT_CONFIGURED).status)
        assertFalse(display(on = true, connection = WidgetConnection.OFFLINE).active)
    }

    @Test
    fun `running cooldown wins over every other state and blocks taps`() {
        val failed = display(on = true, connection = WidgetConnection.OFFLINE, cooldownUntil = now + 3_000, cooldownSeconds = 3)
        assertEquals(WidgetDisplay(WidgetStatus.FAILED, 3), failed)
        assertFalse(failed.clickable)
        assertFalse(failed.active)
        assertTrue(display(on = true).clickable)
        assertTrue(display(connection = WidgetConnection.OFFLINE).clickable)
    }

    @Test
    fun `only unconfirmed connections turn a tap into a status fetch`() {
        val fetchOnly = setOf(WidgetStatus.OFFLINE, WidgetStatus.ERROR)
        WidgetStatus.entries.forEach { status ->
            assertEquals(status.name, status in fetchOnly, WidgetDisplay(status).tapOnlyFetches)
        }
    }

    @Test
    fun `expired or empty cooldown is ignored`() {
        assertEquals(WidgetStatus.ON, display(on = true, cooldownUntil = now, cooldownSeconds = 2).status)
        assertEquals(WidgetStatus.ON, display(on = true, cooldownUntil = now + 5_000, cooldownSeconds = 0).status)
        assertFalse(WidgetState(cooldownUntil = now - 1, cooldownSeconds = 1).isCoolingDown(now))
        assertTrue(WidgetState(cooldownUntil = now + 1, cooldownSeconds = 1).isCoolingDown(now))
    }
}
