package com.wafflehq.lightdeck.domain.model

import com.wafflehq.lightdeck.testutil.Ceiling
import com.wafflehq.lightdeck.testutil.preset
import com.wafflehq.lightdeck.testutil.sampleSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelTest {

    @Test
    fun `temperature converts between mirek and kelvin and clamps to the supported range`() {
        assertEquals(2702, LightColor.Temperature(370).kelvin)
        assertEquals(LightColor.Temperature(370), LightColor.Temperature.fromKelvin(2702))
        assertEquals(LightColor.Temperature.MAX_MIREK, LightColor.Temperature.fromKelvin(1000).mirek)
        assertEquals(LightColor.Temperature.MIN_MIREK, LightColor.Temperature.fromKelvin(20_000).mirek)
        assertEquals(LightColor.Temperature.MAX_MIREK, LightColor.Temperature.fromKelvin(0).mirek)
    }

    @Test
    fun `light command merge prefers newer values and keeps older ones`() {
        val older = LightCommand(on = true, brightness = 20f, color = LightColor.Temperature(300))
        val newer = LightCommand(brightness = 60f, effect = LightEffect.CANDLE)

        assertEquals(
            LightCommand(on = true, brightness = 60f, color = LightColor.Temperature(300), effect = LightEffect.CANDLE),
            older.mergedWith(newer),
        )
        assertTrue(LightCommand().isEmpty)
        assertFalse(LightCommand(effect = LightEffect.NONE).isEmpty)
    }

    @Test
    fun `preset becomes an on command with brightness and color`() {
        val command = preset(1, "g", brightness = 40, color = LightColor.Xy(0.3, 0.4)).toCommand()

        assertEquals(LightCommand(on = true, brightness = 40f, color = LightColor.Xy(0.3, 0.4)), command)
    }

    @Test
    fun `light effect lookup by api value`() {
        assertEquals(LightEffect.CANDLE, LightEffect.fromApi("candle"))
        assertEquals(LightEffect.NONE, LightEffect.fromApi("no_effect"))
        assertNull(LightEffect.fromApi("unknown"))
        assertNull(LightEffect.fromApi(null))
    }

    @Test
    fun `snapshot resolves groups lights and scenes`() {
        val snapshot = sampleSnapshot()

        assertTrue(snapshot.anyOn)
        assertEquals(listOf("l1", "l2"), snapshot.lightsOf(Ceiling).map { it.id })
        assertEquals(listOf("s1", "s2"), snapshot.scenesOf("ceiling").map { it.id })
        assertEquals("Desk lamp", snapshot.group("desk")?.name)
        assertNull(snapshot.group("missing"))
        assertEquals("Desk", snapshot.light("l3")?.name)
        assertNull(snapshot.light("missing"))
        assertFalse(HomeSnapshot.Empty.anyOn)
    }

    @Test
    fun `lights of a group skip unknown ids`() {
        val snapshot = sampleSnapshot()
        val group = Ceiling.copy(lightIds = listOf("l1", "gone"))

        assertEquals(listOf("l1"), snapshot.lightsOf(group).map { it.id })
    }

    @Test
    fun `capabilities report temperature support`() {
        assertFalse(LightCapabilities.OnOffOnly.supportsTemperature)
        assertTrue(LightCapabilities(true, 153..500, false, emptyList()).supportsTemperature)
    }
}
