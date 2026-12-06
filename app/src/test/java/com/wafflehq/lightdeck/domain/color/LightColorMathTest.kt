package com.wafflehq.lightdeck.domain.color

import com.wafflehq.lightdeck.domain.model.LightColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LightColorMathTest {

    @Test
    fun `warm white is red heavy and cool white is nearly neutral`() {
        val warm = LightColorMath.kelvinToRgb(2200)
        assertEquals(1f, warm.red, 0.001f)
        assertTrue(warm.blue < warm.green)

        val cool = LightColorMath.kelvinToRgb(6500)
        assertTrue(cool.red > 0.95f && cool.green > 0.9f && cool.blue > 0.9f)

        val veryCool = LightColorMath.kelvinToRgb(10_000)
        assertEquals(1f, veryCool.blue, 0.001f)
        assertTrue(veryCool.red < 1f)
    }

    @Test
    fun `very low temperatures have no blue`() {
        assertEquals(0f, LightColorMath.kelvinToRgb(1500).blue, 0.001f)
    }

    @Test
    fun `rgb to xy and back keeps the dominant channel`() {
        val red = LightColorMath.rgbToXy(RgbColor(1f, 0f, 0f))
        val back = LightColorMath.xyToRgb(red.x, red.y)
        assertTrue(back.red > back.green && back.red > back.blue)

        val blue = LightColorMath.rgbToXy(RgbColor(0f, 0f, 1f))
        val blueBack = LightColorMath.xyToRgb(blue.x, blue.y)
        assertTrue(blueBack.blue > blueBack.red && blueBack.blue > blueBack.green)
    }

    @Test
    fun `black maps to the white point and invalid y maps to white`() {
        assertEquals(LightColor.Xy(0.3227, 0.329), LightColorMath.rgbToXy(RgbColor(0f, 0f, 0f)))
        assertEquals(RgbColor(1f, 1f, 1f), LightColorMath.xyToRgb(0.3, 0.0))
    }

    @Test
    fun `xy values are rounded to four digits`() {
        val xy = LightColorMath.rgbToXy(RgbColor(0.3f, 0.6f, 0.2f))
        assertEquals(xy.x, Math.round(xy.x * 10_000) / 10_000.0, 0.0)
        assertEquals(xy.y, Math.round(xy.y * 10_000) / 10_000.0, 0.0)
    }

    @Test
    fun `hue wheel covers all sectors`() {
        assertEquals(RgbColor(1f, 0f, 0f), LightColorMath.hueToRgb(0f))
        assertEquals(RgbColor(1f, 1f, 0f), LightColorMath.hueToRgb(60f))
        assertEquals(RgbColor(0f, 1f, 0f), LightColorMath.hueToRgb(120f))
        assertEquals(RgbColor(0f, 1f, 1f), LightColorMath.hueToRgb(180f))
        assertEquals(RgbColor(0f, 0f, 1f), LightColorMath.hueToRgb(240f))
        assertEquals(RgbColor(1f, 0f, 1f), LightColorMath.hueToRgb(300f))
        assertEquals(LightColorMath.hueToRgb(30f), LightColorMath.hueToRgb(390f))
        assertEquals(LightColorMath.hueToRgb(330f), LightColorMath.hueToRgb(-30f))
        assertEquals(RgbColor(1f, 1f, 1f), LightColorMath.hueToRgb(200f, saturation = 0f))
    }

    @Test
    fun `preview handles every color kind`() {
        assertEquals(LightColorMath.kelvinToRgb(2702), LightColorMath.previewOf(LightColor.Temperature(370)))
        assertEquals(LightColorMath.xyToRgb(0.5, 0.4), LightColorMath.previewOf(LightColor.Xy(0.5, 0.4)))
        assertEquals(
            LightColorMath.previewOf(LightColor.Temperature(LightColorMath.DEFAULT_MIREK)),
            LightColorMath.previewOf(null),
        )
    }

    @Test
    fun `saturated xy values are normalized into range`() {
        val rgb = LightColorMath.xyToRgb(0.6915, 0.3083)
        listOf(rgb.red, rgb.green, rgb.blue).forEach { assertTrue(it in 0f..1f) }
    }
}
