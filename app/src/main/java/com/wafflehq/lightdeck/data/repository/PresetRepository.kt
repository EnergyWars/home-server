package com.wafflehq.lightdeck.data.repository

import com.wafflehq.lightdeck.data.db.ColorModes
import com.wafflehq.lightdeck.data.db.PresetDao
import com.wafflehq.lightdeck.data.db.PresetEntity
import com.wafflehq.lightdeck.data.db.SeededGroupEntity
import com.wafflehq.lightdeck.domain.model.LightColor
import com.wafflehq.lightdeck.domain.model.Preset
import com.wafflehq.lightdeck.domain.preset.DefaultPresetNames
import com.wafflehq.lightdeck.domain.preset.DefaultPresets
import com.wafflehq.lightdeck.domain.preset.PresetValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class PresetRepository(
    private val dao: PresetDao,
    private val defaultNames: () -> DefaultPresetNames,
) {
    val presetsByGroup: Flow<Map<String, List<Preset>>> = dao.observeAll().map { entities ->
        entities.map { it.toDomain() }.groupBy { it.groupId }
    }

    suspend fun save(preset: Preset): Long {
        val entity = preset.copy(
            name = preset.name.trim(),
            brightness = PresetValidator.clampBrightness(preset.brightness),
        ).toEntity()
        return if (preset.id == Preset.NEW_ID) {
            dao.insertAtEnd(entity)
        } else {
            val existing = dao.byId(preset.id) ?: return dao.insertAtEnd(entity.copy(id = 0))
            dao.update(entity.copy(sortOrder = existing.sortOrder, groupId = existing.groupId))
            preset.id
        }
    }

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun move(id: Long, offset: Int) {
        val preset = dao.byId(id) ?: return
        val ordered = dao.forGroup(preset.groupId).toMutableList()
        val from = ordered.indexOfFirst { it.id == id }
        val to = (from + offset).coerceIn(0, ordered.lastIndex)
        if (from == to) return
        ordered.add(to, ordered.removeAt(from))
        val changed = ordered.mapIndexedNotNull { index, entity ->
            if (entity.sortOrder != index) entity.copy(sortOrder = index) else null
        }
        dao.updateAll(changed)
    }

    suspend fun ensureDefaults(groupIds: Collection<String>) {
        if (groupIds.isEmpty()) return
        val missing = groupIds.toSet() - dao.seededGroupIds().toSet()
        if (missing.isEmpty()) return
        val names = defaultNames()
        val presets = missing.flatMap { groupId -> DefaultPresets.forGroup(groupId, names) }.map { it.toEntity() }
        dao.seed(presets, missing.map(::SeededGroupEntity))
    }
}

internal fun PresetEntity.toDomain(): Preset = Preset(
    id = id,
    name = name,
    groupId = groupId,
    brightness = brightness,
    color = when (colorMode) {
        ColorModes.TEMPERATURE -> mirek?.let { LightColor.Temperature(it) }
        ColorModes.XY -> if (colorX != null && colorY != null) LightColor.Xy(colorX, colorY) else null
        else -> null
    },
    sortOrder = sortOrder,
)

internal fun Preset.toEntity(): PresetEntity = PresetEntity(
    id = id,
    name = name,
    groupId = groupId,
    brightness = brightness,
    colorMode = when (color) {
        is LightColor.Temperature -> ColorModes.TEMPERATURE
        is LightColor.Xy -> ColorModes.XY
        null -> ColorModes.NONE
    },
    mirek = (color as? LightColor.Temperature)?.mirek,
    colorX = (color as? LightColor.Xy)?.x,
    colorY = (color as? LightColor.Xy)?.y,
    sortOrder = sortOrder,
)
