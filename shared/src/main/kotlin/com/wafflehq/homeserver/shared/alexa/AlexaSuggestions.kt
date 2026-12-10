package com.wafflehq.homeserver.shared.alexa

import com.wafflehq.homeserver.shared.model.GroupKind
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.ValveDto

object AlexaSuggestions {
    fun missing(snapshot: HomeSnapshotDto, valves: List<ValveDto>, existing: List<AlexaDeviceDto>): List<AlexaDeviceDto> {
        val used = existing.flatMap { it.allActions }.map { it.type.family() to it.targetId }.toSet()
        val names = existing.map { it.name.trim().lowercase() }.toMutableSet()
        val created = mutableListOf<AlexaDeviceDto>()

        fun add(family: Family, targetId: String, name: String, build: (String) -> AlexaDeviceDto) {
            if (family to targetId in used) return
            created += build(unique(name, names))
        }

        snapshot.lights.forEach { light ->
            add(Family.LIGHT, light.id, light.name) { name ->
                AlexaDeviceDto(
                    name = name,
                    onActions = listOf(AlexaActionDto(AlexaActionType.LIGHT_ON, light.id)),
                    offActions = listOf(AlexaActionDto(AlexaActionType.LIGHT_OFF, light.id)),
                    brightnessActions = light.id.actionIf(light.capabilities.dimming, AlexaActionType.LIGHT_BRIGHTNESS),
                    colorActions = light.id.actionIf(light.capabilities.color, AlexaActionType.LIGHT_COLOR),
                    colorTemperatureActions =
                        light.id.actionIf(light.capabilities.colorTemperature, AlexaActionType.LIGHT_COLOR_TEMPERATURE),
                )
            }
        }
        val lightsById = snapshot.lights.associateBy { it.id }
        snapshot.groups.filter { it.kind != GroupKind.HOME }.forEach { group ->
            val members = group.lightIds.mapNotNull { lightsById[it] }
            add(Family.GROUP, group.id, group.name) { name ->
                AlexaDeviceDto(
                    name = name,
                    onActions = listOf(AlexaActionDto(AlexaActionType.GROUP_ON, group.id)),
                    offActions = listOf(AlexaActionDto(AlexaActionType.GROUP_OFF, group.id)),
                    brightnessActions = listOf(AlexaActionDto(AlexaActionType.GROUP_BRIGHTNESS, group.id)),
                    colorActions = group.id.actionIf(members.any { it.capabilities.color }, AlexaActionType.GROUP_COLOR),
                    colorTemperatureActions = group.id.actionIf(
                        members.any { it.capabilities.colorTemperature },
                        AlexaActionType.GROUP_COLOR_TEMPERATURE,
                    ),
                )
            }
        }
        valves.forEach { valve ->
            add(Family.VALVE, valve.address, valve.name) { name -> valveDevice(name, valve.address) }
        }
        return created
    }

    fun valveDevice(name: String, address: String): AlexaDeviceDto = AlexaDeviceDto(
        name = name,
        onActions = listOf(AlexaActionDto(AlexaActionType.VALVE_TARGET, address, AlexaLimits.DEFAULT_ON_CELSIUS)),
        offActions = listOf(AlexaActionDto(AlexaActionType.VALVE_TARGET, address, AlexaLimits.DEFAULT_OFF_CELSIUS)),
        brightnessActions = listOf(AlexaActionDto(AlexaActionType.VALVE_MIN_OPENING, address)),
    )

    private fun String.actionIf(condition: Boolean, type: AlexaActionType): List<AlexaActionDto> =
        if (condition) listOf(AlexaActionDto(type, this)) else emptyList()

    private fun unique(name: String, taken: MutableSet<String>): String {
        val base = name.trim().take(AlexaLimits.MAX_NAME_LENGTH)
        var candidate = base
        var counter = 2
        while (!taken.add(candidate.lowercase())) {
            val suffix = " $counter"
            candidate = base.take(AlexaLimits.MAX_NAME_LENGTH - suffix.length) + suffix
            counter++
        }
        return candidate
    }

    private enum class Family { LIGHT, GROUP, SCENE, VALVE }

    private fun AlexaActionType.family(): Family = when (this) {
        AlexaActionType.LIGHT_ON, AlexaActionType.LIGHT_OFF, AlexaActionType.LIGHT_BRIGHTNESS,
        AlexaActionType.LIGHT_COLOR, AlexaActionType.LIGHT_COLOR_TEMPERATURE,
        -> Family.LIGHT
        AlexaActionType.GROUP_ON, AlexaActionType.GROUP_OFF, AlexaActionType.GROUP_BRIGHTNESS,
        AlexaActionType.GROUP_COLOR, AlexaActionType.GROUP_COLOR_TEMPERATURE,
        -> Family.GROUP
        AlexaActionType.SCENE_RECALL -> Family.SCENE
        AlexaActionType.VALVE_TARGET, AlexaActionType.VALVE_MIN_OPENING -> Family.VALVE
    }
}
