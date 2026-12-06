package com.wafflehq.lightdeck.domain.light

import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.homeserver.shared.model.GroupDto
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCapabilities
import com.wafflehq.homeserver.shared.model.LightDto
import com.wafflehq.homeserver.shared.model.XyColor
import com.wafflehq.homeserver.shared.routine.TargetType

data class LightTarget(
    val type: TargetType,
    val id: String,
    val name: UiText,
    val on: Boolean,
    val brightness: Double?,
    val mirek: Int?,
    val xy: XyColor?,
    val effect: String?,
    val powerUpPreset: String?,
    val reachable: Boolean,
    val capabilities: LightCapabilities,
) {
    val preview: RgbColor get() = LightColorMath.previewOf(xy, mirek)

    companion object {
        private const val DEFAULT_MIREK_MIN = 153
        private const val DEFAULT_MIREK_MAX = 500

        fun of(light: LightDto) = LightTarget(
            type = TargetType.LIGHT,
            id = light.id,
            name = UiText.Plain(light.name),
            on = light.on,
            brightness = light.brightness,
            mirek = light.mirek,
            xy = light.xy,
            effect = light.effect,
            powerUpPreset = light.powerUp?.preset,
            reachable = light.reachable != false,
            capabilities = light.capabilities,
        )

        fun of(group: GroupDto, snapshot: HomeSnapshotDto): LightTarget {
            val members = snapshot.lights.filter { it.id in group.lightIds }
            val capabilities = LightCapabilities(
                dimming = members.isEmpty() || members.any { it.capabilities.dimming },
                colorTemperature = members.any { it.capabilities.colorTemperature },
                mirekMin = members.mapNotNull { it.capabilities.mirekMin }.minOrNull(),
                mirekMax = members.mapNotNull { it.capabilities.mirekMax }.maxOrNull(),
                color = members.any { it.capabilities.color },
                alerts = members.flatMap { it.capabilities.alerts }.distinct(),
                signals = members.flatMap { it.capabilities.signals }.distinct(),
            )
            val lit = members.filter { it.on }
            return LightTarget(
                type = TargetType.GROUP,
                id = group.id,
                name = RoutineReferences.groupLabel(group),
                on = group.on,
                brightness = group.brightness,
                mirek = lit.firstNotNullOfOrNull { it.mirek },
                xy = lit.firstNotNullOfOrNull { it.xy },
                effect = null,
                powerUpPreset = null,
                reachable = true,
                capabilities = capabilities,
            )
        }

        fun mirekRange(capabilities: LightCapabilities): IntRange =
            (capabilities.mirekMin ?: DEFAULT_MIREK_MIN)..(capabilities.mirekMax ?: DEFAULT_MIREK_MAX)
    }
}
