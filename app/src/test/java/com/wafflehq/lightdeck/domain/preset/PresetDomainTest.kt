package com.wafflehq.lightdeck.domain.preset

import com.wafflehq.lightdeck.domain.model.LightColor
import com.wafflehq.lightdeck.domain.model.Preset
import com.wafflehq.lightdeck.testutil.TestPresetNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetDomainTest {

    @Test
    fun `default presets mirror the existing button configuration`() {
        val presets = DefaultPresets.forGroup("g1", TestPresetNames)

        assertEquals(listOf("Bright", "Warm", "Evening", "Dimmed"), presets.map { it.name })
        assertEquals(listOf(100, 100, 80, 10), presets.map { it.brightness })
        assertEquals(
            listOf(288, 465, 370, 370),
            presets.map { (it.color as LightColor.Temperature).mirek },
        )
        assertEquals(listOf(0, 1, 2, 3), presets.map { it.sortOrder })
        assertTrue(presets.all { it.groupId == "g1" && it.id == Preset.NEW_ID })
    }

    @Test
    fun `names are validated after trimming`() {
        assertEquals(PresetNameError.EMPTY, PresetValidator.validateName("   "))
        assertEquals(PresetNameError.TOO_LONG, PresetValidator.validateName("x".repeat(41)))
        assertNull(PresetValidator.validateName("  Reading  "))
        assertNull(PresetValidator.validateName("x".repeat(40)))
    }

    @Test
    fun `brightness is clamped to one to hundred percent`() {
        assertEquals(1, PresetValidator.clampBrightness(0))
        assertEquals(100, PresetValidator.clampBrightness(140))
        assertEquals(42, PresetValidator.clampBrightness(42))
    }
}
