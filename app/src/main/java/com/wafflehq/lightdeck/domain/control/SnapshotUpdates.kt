package com.wafflehq.lightdeck.domain.control

import com.wafflehq.lightdeck.domain.model.ControlTarget
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.domain.model.Light
import com.wafflehq.lightdeck.domain.model.LightCommand
import com.wafflehq.lightdeck.domain.model.LightGroup

fun HomeSnapshot.applying(target: ControlTarget, command: LightCommand): HomeSnapshot {
    val targetGroup = (target as? ControlTarget.Group)?.let { t -> groups.firstOrNull { it.groupedLightId == t.resourceId } }
    val affected: Set<String> = when (target) {
        is ControlTarget.SingleLight -> setOf(target.resourceId)
        is ControlTarget.Group -> when {
            target.resourceId == homeGroupedLightId -> lights.map { it.id }.toSet()
            targetGroup != null -> targetGroup.lightIds.toSet()
            else -> emptySet()
        }
    }
    if (affected.isEmpty()) return this
    val updatedLights = lights.map { light -> if (light.id in affected) light.applying(command) else light }
    val lightsById = updatedLights.associateBy { it.id }
    val updatedGroups = groups.map { group ->
        when {
            group == targetGroup || target.resourceId == homeGroupedLightId && target is ControlTarget.Group ->
                group.applying(command)
            group.lightIds.any { it in affected } ->
                group.copy(isOn = group.lightIds.any { lightsById[it]?.isOn == true })
            else -> group
        }
    }
    return copy(lights = updatedLights, groups = updatedGroups)
}

fun HomeSnapshot.withActiveScene(sceneId: String): HomeSnapshot {
    val scene = scenes.firstOrNull { it.id == sceneId } ?: return this
    return copy(
        scenes = scenes.map { if (it.groupId == scene.groupId) it.copy(isActive = it.id == sceneId) else it },
    )
}

fun HomeSnapshot.withMotionEnabled(motionId: String, enabled: Boolean): HomeSnapshot =
    copy(motionSensors = motionSensors.map { if (it.id == motionId) it.copy(enabled = enabled) else it })

private fun Light.applying(command: LightCommand): Light = copy(
    isOn = command.on ?: isOn,
    brightness = command.brightness ?: brightness,
    color = command.color ?: color,
    effect = command.effect ?: effect,
)

private fun LightGroup.applying(command: LightCommand): LightGroup = copy(
    isOn = command.on ?: isOn,
    brightness = command.brightness ?: brightness,
    color = command.color ?: color,
)
