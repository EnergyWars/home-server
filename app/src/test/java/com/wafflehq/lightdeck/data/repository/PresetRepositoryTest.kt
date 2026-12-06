package com.wafflehq.lightdeck.data.repository

import com.wafflehq.lightdeck.data.db.ColorModes
import com.wafflehq.lightdeck.data.db.PresetEntity
import com.wafflehq.lightdeck.domain.model.LightColor
import com.wafflehq.lightdeck.domain.model.Preset
import com.wafflehq.lightdeck.testutil.FakePresetDao
import com.wafflehq.lightdeck.testutil.preset
import com.wafflehq.lightdeck.testutil.presetRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetRepositoryTest {

    private val dao = FakePresetDao()
    private val repository = presetRepository(dao)

    @Test
    fun `new presets are appended with trimmed name and clamped brightness`() = runTest {
        repository.save(preset(Preset.NEW_ID, "g", name = " A ", brightness = 0))
        repository.save(preset(Preset.NEW_ID, "g", name = "B", brightness = 150))

        val presets = repository.presetsByGroup.first().getValue("g")
        assertEquals(listOf("A", "B"), presets.map { it.name })
        assertEquals(listOf(1, 100), presets.map { it.brightness })
        assertEquals(listOf(0, 1), presets.map { it.sortOrder })
    }

    @Test
    fun `updating keeps position and group`() = runTest {
        val id = repository.save(preset(Preset.NEW_ID, "g", name = "A"))
        repository.save(preset(Preset.NEW_ID, "g", name = "B"))

        repository.save(preset(id, "other", name = "A2", sortOrder = 9, color = LightColor.Xy(0.4, 0.5)))

        val updated = repository.presetsByGroup.first().getValue("g").first()
        assertEquals("A2", updated.name)
        assertEquals(0, updated.sortOrder)
        assertEquals(LightColor.Xy(0.4, 0.5), updated.color)
    }

    @Test
    fun `saving an unknown id inserts a new preset`() = runTest {
        repository.save(preset(77, "g", name = "Lost"))

        assertEquals(listOf("Lost"), repository.presetsByGroup.first().getValue("g").map { it.name })
    }

    @Test
    fun `presets can be deleted and moved`() = runTest {
        val a = repository.save(preset(Preset.NEW_ID, "g", name = "A"))
        repository.save(preset(Preset.NEW_ID, "g", name = "B"))
        val c = repository.save(preset(Preset.NEW_ID, "g", name = "C"))

        repository.move(c, -2)
        assertEquals(listOf("C", "A", "B"), names())
        repository.move(c, -1)
        assertEquals(listOf("C", "A", "B"), names())
        repository.move(a, 5)
        assertEquals(listOf("C", "B", "A"), names())
        repository.move(999, 1)

        repository.delete(a)
        assertEquals(listOf("C", "B"), names())
    }

    @Test
    fun `defaults are seeded once per group`() = runTest {
        repository.ensureDefaults(listOf("g1", "g2"))
        assertEquals(4, repository.presetsByGroup.first().getValue("g1").size)

        repository.presetsByGroup.first().getValue("g1").forEach { repository.delete(it.id) }
        repository.ensureDefaults(listOf("g1", "g2"))
        assertNull(repository.presetsByGroup.first()["g1"])

        repository.ensureDefaults(emptyList())
        repository.ensureDefaults(listOf("g3"))
        assertEquals(listOf("Bright", "Warm", "Evening", "Dimmed"), repository.presetsByGroup.first().getValue("g3").map { it.name })
    }

    @Test
    fun `entities map every color mode`() {
        val temperature = preset(1, "g", color = LightColor.Temperature(300)).toEntity()
        assertEquals(ColorModes.TEMPERATURE, temperature.colorMode)
        assertEquals(LightColor.Temperature(300), temperature.toDomain().color)

        val xy = preset(2, "g", color = LightColor.Xy(0.1, 0.2)).toEntity()
        assertEquals(ColorModes.XY, xy.colorMode)
        assertEquals(LightColor.Xy(0.1, 0.2), xy.toDomain().color)

        val none = preset(3, "g", color = null).toEntity()
        assertEquals(ColorModes.NONE, none.colorMode)
        assertNull(none.toDomain().color)

        val broken = PresetEntity(4, "x", "g", 10, ColorModes.XY, null, 0.1, null, 0)
        assertNull(broken.toDomain().color)
        assertNull(broken.copy(colorMode = ColorModes.TEMPERATURE).toDomain().color)
        assertTrue(broken.copy(colorMode = "unknown").toDomain().color == null)
    }

    private suspend fun names() = repository.presetsByGroup.first().getValue("g").map { it.name }
}
