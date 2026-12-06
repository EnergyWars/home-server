package com.wafflehq.lightdeck.domain.model

import com.wafflehq.homeserver.shared.model.HomeSnapshotDto

data class HomeSnapshot(
    val homeGroupedLightId: String?,
    val groups: List<LightGroup>,
    val lights: List<Light>,
    val scenes: List<Scene>,
    val motionSensors: List<MotionSensor> = emptyList(),
    val temperatures: List<TemperatureReading> = emptyList(),
    val lightLevels: List<LightLevelReading> = emptyList(),
    val batteries: List<DeviceBattery> = emptyList(),
    val lastButtonPressAt: Long? = null,
    val lastMotionAt: Long? = null,
    val details: HomeSnapshotDto = HomeSnapshotDto(),
) {
    val anyOn: Boolean get() = lights.any { it.isOn }

    fun group(id: String): LightGroup? = groups.firstOrNull { it.id == id }

    fun light(id: String): Light? = lights.firstOrNull { it.id == id }

    fun lightsOf(group: LightGroup): List<Light> {
        val byId = lights.associateBy { it.id }
        return group.lightIds.mapNotNull { byId[it] }
    }

    fun scenesOf(groupId: String): List<Scene> = scenes.filter { it.groupId == groupId }

    companion object {
        val Empty = HomeSnapshot(homeGroupedLightId = null, groups = emptyList(), lights = emptyList(), scenes = emptyList())
    }
}
