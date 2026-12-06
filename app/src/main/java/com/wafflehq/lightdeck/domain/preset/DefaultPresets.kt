package com.wafflehq.lightdeck.domain.preset

import com.wafflehq.lightdeck.domain.model.LightColor
import com.wafflehq.lightdeck.domain.model.Preset

data class DefaultPresetNames(
    val bright: String,
    val warm: String,
    val dimmed: String,
    val evening: String,
)

object DefaultPresets {
    const val BRIGHT_MIREK = 288
    const val WARM_MIREK = 465
    const val RELAX_MIREK = 370

    fun forGroup(groupId: String, names: DefaultPresetNames): List<Preset> = listOf(
        Preset(Preset.NEW_ID, names.bright, groupId, 100, LightColor.Temperature(BRIGHT_MIREK), 0),
        Preset(Preset.NEW_ID, names.warm, groupId, 100, LightColor.Temperature(WARM_MIREK), 1),
        Preset(Preset.NEW_ID, names.evening, groupId, 80, LightColor.Temperature(RELAX_MIREK), 2),
        Preset(Preset.NEW_ID, names.dimmed, groupId, 10, LightColor.Temperature(RELAX_MIREK), 3),
    )
}
