package com.wafflehq.lightdeck.domain.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalSwitchDetectorTest {

    private fun event(level: Int, source: ChangeSource, id: String = "l1") = LightEvent(id, "Lamp", 1L, level, source)

    private val previousOff = mapOf("l1" to event(0, ChangeSource.UNKNOWN))
    private val previousOn = mapOf("l1" to event(80, ChangeSource.UNKNOWN))

    @Test
    fun `external switch on is reported`() {
        val change = event(80, ChangeSource.EXTERNAL)
        assertEquals(listOf(change), ExternalSwitchDetector.switches(previousOff, listOf(change)))
    }

    @Test
    fun `switch off by wall switch or motion is reported`() {
        val switch = event(0, ChangeSource.SWITCH)
        val motion = event(0, ChangeSource.MOTION, "l2")
        val previous = previousOn + ("l2" to event(50, ChangeSource.UNKNOWN, "l2"))
        assertEquals(listOf(switch, motion), ExternalSwitchDetector.switches(previous, listOf(switch, motion)))
    }

    @Test
    fun `app and widget changes are ignored`() {
        val changes = listOf(event(80, ChangeSource.APP), event(80, ChangeSource.WIDGET, "l2"))
        assertTrue(ExternalSwitchDetector.switches(previousOff + ("l2" to event(0, ChangeSource.UNKNOWN, "l2")), changes).isEmpty())
    }

    @Test
    fun `brightness only change is ignored`() {
        assertTrue(ExternalSwitchDetector.switches(previousOn, listOf(event(30, ChangeSource.EXTERNAL))).isEmpty())
    }

    @Test
    fun `first observation of a light is ignored`() {
        assertTrue(ExternalSwitchDetector.switches(emptyMap(), listOf(event(80, ChangeSource.UNKNOWN))).isEmpty())
    }
}
