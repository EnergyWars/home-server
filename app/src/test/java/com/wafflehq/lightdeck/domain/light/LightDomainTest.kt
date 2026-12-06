package com.wafflehq.lightdeck.domain.light

import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.homeserver.shared.model.GroupDto
import com.wafflehq.homeserver.shared.model.GroupKind
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCapabilities
import com.wafflehq.homeserver.shared.model.XyColor
import com.wafflehq.homeserver.shared.routine.TargetType
import com.wafflehq.lightdeck.testutil.ServerTestData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LightColorMathTest {
    private fun assertRgb(expected: RgbColor, actual: RgbColor) {
        assertEquals(expected.red, actual.red, 0.02f)
        assertEquals(expected.green, actual.green, 0.02f)
        assertEquals(expected.blue, actual.blue, 0.02f)
    }

    @Test
    fun `mirek and kelvin convert both ways`() {
        assertEquals(2702, LightColorMath.mirekToKelvin(370))
        assertEquals(370, LightColorMath.kelvinToMirek(2700))
        assertEquals(1_000_000, LightColorMath.mirekToKelvin(0))
    }

    @Test
    fun `kelvin covers warm neutral and cold ranges`() {
        assertEquals(0f, LightColorMath.kelvinToRgb(1500).blue, 0.001f)
        val warm = LightColorMath.kelvinToRgb(2700)
        assertTrue(warm.red > warm.blue)
        val cold = LightColorMath.kelvinToRgb(10_000)
        assertEquals(1f, cold.blue, 0.001f)
        assertTrue(cold.red < 1f)
    }

    @Test
    fun `xy round trips through rgb`() {
        val red = LightColorMath.hueToRgb(0f)
        val xy = LightColorMath.rgbToXy(red)
        assertRgb(red, LightColorMath.xyToRgb(xy))
    }

    @Test
    fun `degenerate xy and black map to defaults`() {
        assertEquals(RgbColor(1f, 1f, 1f), LightColorMath.xyToRgb(XyColor(0.3, 0.0)))
        assertEquals(XyColor(0.3227, 0.3290), LightColorMath.rgbToXy(RgbColor(0f, 0f, 0f)))
        val dim = LightColorMath.xyToRgb(XyColor(0.3127, 0.329).let { XyColor(it.x, 0.9) })
        assertTrue(dim.green >= 0f)
    }

    @Test
    fun `hue sectors produce saturated colors`() {
        assertRgb(RgbColor(1f, 0f, 0f), LightColorMath.hueToRgb(0f))
        assertRgb(RgbColor(1f, 1f, 0f), LightColorMath.hueToRgb(60f))
        assertRgb(RgbColor(0f, 1f, 0f), LightColorMath.hueToRgb(120f))
        assertRgb(RgbColor(0f, 1f, 1f), LightColorMath.hueToRgb(180f))
        assertRgb(RgbColor(0f, 0f, 1f), LightColorMath.hueToRgb(240f))
        assertRgb(RgbColor(1f, 0f, 1f), LightColorMath.hueToRgb(300f))
        assertRgb(RgbColor(1f, 0f, 0f), LightColorMath.hueToRgb(-360f))
        assertRgb(RgbColor(1f, 1f, 1f), LightColorMath.hueToRgb(90f, saturation = 0f))
    }

    @Test
    fun `preview prefers xy then mirek then default`() {
        assertEquals(LightColorMath.xyToRgb(XyColor(0.6, 0.3)), LightColorMath.previewOf(XyColor(0.6, 0.3), 300))
        assertEquals(LightColorMath.kelvinToRgb(LightColorMath.mirekToKelvin(300)), LightColorMath.previewOf(null, 300))
        assertEquals(LightColorMath.kelvinToRgb(LightColorMath.mirekToKelvin(LightColorMath.DEFAULT_MIREK)), LightColorMath.previewOf(null, null))
        assertEquals(LightColorMath.rgbToXy(LightColorMath.hueToRgb(200f)), LightColorMath.hueToXy(200f))
    }
}

class LightOptionsTest {
    @Test
    fun `labels known ids and humanizes unknown ones`() {
        assertEquals(UiText.Res(R.string.effect_candle), LightOptions.effectLabel("candle"))
        assertEquals(UiText.Plain("Rainbow mode"), LightOptions.effectLabel("rainbow_mode"))
        assertEquals(UiText.Res(R.string.signal_on_off), LightOptions.signalLabel("on_off"))
        assertEquals(UiText.Res(R.string.powerup_safety), LightOptions.powerUpLabel("safety"))
        assertEquals(listOf("safety", "powerfail", "last_on_state", "custom"), LightOptions.powerUpPresets)
    }

    @Test
    fun `gradient palettes spread points`() {
        val palette = LightOptions.gradientPalettes.last()
        val points = palette.points(5)
        assertEquals(5, points.size)
        assertEquals(LightColorMath.hueToXy(0f), points.first())
        assertEquals(LightColorMath.hueToXy(300f), points.last())
        assertEquals(2, palette.points(1).size)
    }
}

class LightTargetTest {
    @Test
    fun `light target mirrors light`() {
        val target = LightTarget.of(ServerTestData.gradientLight)

        assertEquals(TargetType.LIGHT, target.type)
        assertEquals(UiText.Plain("Volora"), target.name)
        assertEquals("last_on_state", target.powerUpPreset)
        assertTrue(target.reachable)
        assertFalse(LightTarget.of(ServerTestData.plainLight).reachable)
        assertEquals(LightColorMath.previewOf(target.xy, target.mirek), target.preview)
    }

    @Test
    fun `group target aggregates member capabilities`() {
        val target = LightTarget.of(ServerTestData.zone, ServerTestData.snapshot)

        assertEquals(TargetType.GROUP, target.type)
        assertTrue(target.capabilities.color)
        assertTrue(target.capabilities.dimming)
        assertEquals(153, target.capabilities.mirekMin)
        assertEquals(listOf("breathe"), target.capabilities.alerts)
        assertEquals(ServerTestData.gradientLight.xy, target.xy)
        assertNull(target.effect)
    }

    @Test
    fun `empty group is dimmable and home group uses localized name`() {
        val home = GroupDto("h", "o", "Home", GroupKind.HOME, on = false)
        val target = LightTarget.of(home, HomeSnapshotDto())

        assertTrue(target.capabilities.dimming)
        assertFalse(target.capabilities.color)
        assertEquals(UiText.Res(R.string.group_home), target.name)
    }

    @Test
    fun `mirek range falls back to defaults`() {
        assertEquals(153..500, LightTarget.mirekRange(LightCapabilities()))
        assertEquals(200..454, LightTarget.mirekRange(LightCapabilities(mirekMin = 200, mirekMax = 454)))
    }
}
