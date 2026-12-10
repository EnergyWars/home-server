package com.wafflehq.homeserver.shared

import com.wafflehq.homeserver.shared.alexa.AlexaColors
import com.wafflehq.homeserver.shared.alexa.HueSaturation
import com.wafflehq.homeserver.shared.model.XyColor
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AlexaColorsTest {
    private fun assertClose(expected: Double, actual: Double, tolerance: Double = 0.002) =
        assertTrue(abs(expected - actual) <= tolerance, "expected $expected but was $actual")

    @Test
    fun `primary colors map to their wide gamut corners`() {
        val red = AlexaColors.xyOf(HueSaturation(0, 254))
        assertClose(0.7006, red.x)
        assertClose(0.2993, red.y)
        val green = AlexaColors.xyOf(HueSaturation(21845, 254))
        assertClose(0.1724, green.x)
        assertClose(0.7468, green.y)
        val blue = AlexaColors.xyOf(HueSaturation(43690, 254))
        assertClose(0.1355, blue.x)
        assertClose(0.0399, blue.y)
    }

    @Test
    fun `every hue sector converts and round trips`() {
        listOf(0, 5000, 12000, 21845, 30000, 38000, 43690, 50000, 60000, 65535).forEach { hue ->
            val back = AlexaColors.hueSaturationOf(AlexaColors.xyOf(HueSaturation(hue, 254)))
            val distance = minOf(abs(back.hue - hue), 65535 - abs(back.hue - hue))
            assertTrue(distance <= 400, "hue $hue came back as ${back.hue}")
            assertTrue(back.saturation >= 245, "saturation for $hue was ${back.saturation}")
        }
    }

    @Test
    fun `unsaturated colors are white and inputs are clamped`() {
        val white = AlexaColors.xyOf(HueSaturation(12345, 0))
        assertClose(0.3227, white.x, 0.01)
        assertClose(0.329, white.y, 0.01)
        assertEquals(AlexaColors.xyOf(HueSaturation(0, 254)), AlexaColors.xyOf(HueSaturation(-5, 999)))
        assertTrue(AlexaColors.hueSaturationOf(white).saturation <= 10)
    }

    @Test
    fun `degenerate xy values give no color`() {
        assertEquals(HueSaturation(0, 0), AlexaColors.hueSaturationOf(XyColor(0.3, 0.0)))
        assertEquals(HueSaturation(0, 0), AlexaColors.hueSaturationOf(XyColor(Double.NaN, 0.3)))
    }
}
