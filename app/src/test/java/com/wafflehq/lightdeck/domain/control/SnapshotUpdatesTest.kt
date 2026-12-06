package com.wafflehq.lightdeck.domain.control

import com.wafflehq.lightdeck.domain.model.ControlTarget
import com.wafflehq.lightdeck.domain.model.LightColor
import com.wafflehq.lightdeck.domain.model.LightCommand
import com.wafflehq.lightdeck.domain.model.LightEffect
import com.wafflehq.lightdeck.testutil.sampleSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotUpdatesTest {

    private val snapshot = sampleSnapshot()

    @Test
    fun `group command updates the group and its lights`() {
        val color = LightColor.Temperature(465)
        val updated = snapshot.applying(ControlTarget.Group("gl-desk"), LightCommand(on = true, brightness = 30f, color = color))

        val desk = updated.group("desk")!!
        assertTrue(desk.isOn)
        assertEquals(30f, desk.brightness)
        assertEquals(color, desk.color)
        assertEquals(30f, updated.light("l3")!!.brightness)
        assertTrue(updated.light("l3")!!.isOn)
        assertEquals(snapshot.group("ceiling"), updated.group("ceiling"))
    }

    @Test
    fun `home command switches every light and group`() {
        val updated = snapshot.applying(ControlTarget.Group("home"), LightCommand(on = false))

        assertTrue(updated.lights.none { it.isOn })
        assertTrue(updated.groups.none { it.isOn })
    }

    @Test
    fun `single light command recalculates the groups that contain it`() {
        val updated = snapshot.applying(ControlTarget.SingleLight("l3"), LightCommand(on = true, effect = LightEffect.CANDLE))

        assertTrue(updated.group("desk")!!.isOn)
        assertEquals(LightEffect.CANDLE, updated.light("l3")!!.effect)

        val off = snapshot
            .applying(ControlTarget.SingleLight("l1"), LightCommand(on = false))
            .applying(ControlTarget.SingleLight("l2"), LightCommand(on = false))
        assertFalse(off.group("ceiling")!!.isOn)
    }

    @Test
    fun `unknown targets leave the snapshot untouched`() {
        assertSame(snapshot, snapshot.applying(ControlTarget.Group("unknown"), LightCommand(on = true)))
    }

    @Test
    fun `recalled scene becomes the only active scene of its group`() {
        val updated = snapshot.withActiveScene("s1")

        assertTrue(updated.scenes.first { it.id == "s1" }.isActive)
        assertFalse(updated.scenes.first { it.id == "s2" }.isActive)
        assertEquals(snapshot.scenes.first { it.id == "s3" }, updated.scenes.first { it.id == "s3" })
        assertSame(snapshot, snapshot.withActiveScene("missing"))
    }

    @Test
    fun `motion sensors can be toggled`() {
        val updated = snapshot.withMotionEnabled("m1", false)

        assertFalse(updated.motionSensors.single().enabled)
        assertEquals(snapshot.motionSensors, snapshot.withMotionEnabled("other", false).motionSensors)
    }
}
