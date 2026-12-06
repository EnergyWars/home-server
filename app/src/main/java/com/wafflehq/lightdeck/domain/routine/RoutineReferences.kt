package com.wafflehq.lightdeck.domain.routine

import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.homeserver.shared.model.GroupDto
import com.wafflehq.homeserver.shared.model.GroupKind
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.homeserver.shared.routine.TargetType
import com.wafflehq.homeserver.shared.routine.TemperatureSource

data class RefOption(val id: String, val label: UiText)

enum class RefKind { MOTION, LIGHT_LEVEL, TEMPERATURE, VALVE, BUTTON, LIGHT, GROUP, SCENE }

class RoutineReferences(snapshot: HomeSnapshotDto?, valves: List<ValveDto>?) {
    private val home = snapshot ?: HomeSnapshotDto()

    val motionSensors = home.motionSensors.map { RefOption(it.id, UiText.Plain(it.name)) }
    val lightLevelSensors = home.motionSensors.mapNotNull { sensor -> sensor.lightLevelId?.let { RefOption(it, UiText.Plain(sensor.name)) } }
    val temperatureSensors = home.motionSensors.mapNotNull { sensor -> sensor.temperatureId?.let { RefOption(it, UiText.Plain(sensor.name)) } }
    val valves = valves.orEmpty().map { RefOption(it.address, UiText.Plain(it.name)) }
    val buttons = home.buttons.map { button ->
        RefOption(button.id, button.controlId?.let { UiText.Res(R.string.button_label, button.name, it) } ?: UiText.Plain(button.name))
    }
    val lights = home.lights.map { RefOption(it.id, UiText.Plain(it.name)) }
    val groups = home.groups.map { RefOption(it.id, groupLabel(it)) }
    val scenes = home.scenes.map { scene ->
        val owner = home.groups.firstOrNull { it.ownerId == scene.groupOwnerId }
        RefOption(scene.id, owner?.let { UiText.Res(R.string.scene_label, scene.name, groupLabel(it)) } ?: UiText.Plain(scene.name))
    }

    fun options(kind: RefKind): List<RefOption> = when (kind) {
        RefKind.MOTION -> motionSensors
        RefKind.LIGHT_LEVEL -> lightLevelSensors
        RefKind.TEMPERATURE -> temperatureSensors
        RefKind.VALVE -> valves
        RefKind.BUTTON -> buttons
        RefKind.LIGHT -> lights
        RefKind.GROUP -> groups
        RefKind.SCENE -> scenes
    }

    fun targets(type: TargetType): List<RefOption> = if (type == TargetType.LIGHT) lights else groups

    fun temperatureSources(source: TemperatureSource): List<RefOption> =
        if (source == TemperatureSource.VALVE) valves else temperatureSensors

    fun label(kind: RefKind, id: String): UiText =
        options(kind).firstOrNull { it.id.equals(id, ignoreCase = true) }?.label ?: UiText.Res(R.string.ref_unknown, id)

    fun exists(kind: RefKind, id: String): Boolean = options(kind).any { it.id.equals(id, ignoreCase = true) }

    companion object {
        fun groupLabel(group: GroupDto): UiText =
            if (group.kind == GroupKind.HOME) UiText.Res(R.string.group_home) else UiText.Plain(group.name)
    }
}
