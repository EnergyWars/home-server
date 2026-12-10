package com.wafflehq.lightdeck.domain.routine

import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.homeserver.shared.model.GroupDto
import com.wafflehq.homeserver.shared.model.GroupKind
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.homeserver.shared.model.values
import com.wafflehq.homeserver.shared.routine.TargetType
import com.wafflehq.homeserver.shared.routine.TemperatureSource

data class RefOption(val id: String, val label: UiText)

enum class RefKind { MOTION, HUE_MOTION, LIGHT_LEVEL, TEMPERATURE, VALVE, BUTTON, LIGHT, GROUP, SCENE, CONTACT, HUMIDITY, BRIGHTNESS, ROOM_TEMPERATURE }

class RoutineReferences(
    snapshot: HomeSnapshotDto?,
    valves: List<ValveDto>?,
    sensors: List<SensorDto> = emptyList(),
    val variables: List<VariableDto> = emptyList(),
) {
    private val home = snapshot ?: HomeSnapshotDto()

    val contactSensors = sensors.filter { it.kind == SensorKind.CONTACT }.toOptions()
    val humiditySensors = sensors.filter { it.kind == SensorKind.CLIMATE }.toOptions()
    val brightnessSensors = sensors.toOptions()
    val roomTemperatureSensors = humiditySensors
    val hueMotionSensors = home.motionSensors.map { RefOption(it.id, UiText.Plain(it.name)) }
    val motionSensors = hueMotionSensors + contactSensors
    val lightLevelSensors = home.motionSensors.mapNotNull { sensor -> sensor.lightLevelId?.let { RefOption(it, UiText.Plain(sensor.name)) } } +
        sensors.filter { it.reading.lux != null }.toOptions()
    val temperatureSensors = home.motionSensors.mapNotNull { sensor -> sensor.temperatureId?.let { RefOption(it, UiText.Plain(sensor.name)) } }
    val valves = valves.orEmpty().map { RefOption(it.address, UiText.Plain(it.name)) }
    val buttons = home.buttons.map { button ->
        RefOption(button.id, button.controlId?.let { UiText.Res(R.string.button_label, button.name, it) } ?: UiText.Plain(button.name))
    } + sensors.toOptions()
    private val sensorIds = sensors.map { it.address.uppercase() }.toSet()
    val lights = home.lights.map { RefOption(it.id, UiText.Plain(it.name)) }
    val groups = home.groups.map { RefOption(it.id, groupLabel(it)) }
    val scenes = home.scenes.map { scene ->
        val owner = home.groups.firstOrNull { it.ownerId == scene.groupOwnerId }
        RefOption(scene.id, owner?.let { UiText.Res(R.string.scene_label, scene.name, groupLabel(it)) } ?: UiText.Plain(scene.name))
    }

    val variableValues: Map<String, Double> = variables.values()

    fun variableLabel(id: String): UiText =
        variables.firstOrNull { it.id == id }?.let { UiText.Plain(it.name) } ?: UiText.Res(R.string.variable_unknown)

    fun isBluetoothSensor(id: String): Boolean = id.uppercase() in sensorIds

    fun options(kind: RefKind): List<RefOption> = when (kind) {
        RefKind.CONTACT -> contactSensors
        RefKind.HUMIDITY -> humiditySensors
        RefKind.BRIGHTNESS -> brightnessSensors
        RefKind.ROOM_TEMPERATURE -> roomTemperatureSensors
        RefKind.HUE_MOTION -> hueMotionSensors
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

    fun temperatureSources(source: TemperatureSource): List<RefOption> = options(temperatureKind(source))

    fun temperatureKind(source: TemperatureSource): RefKind = when (source) {
        TemperatureSource.HUE_SENSOR -> RefKind.TEMPERATURE
        TemperatureSource.VALVE -> RefKind.VALVE
        TemperatureSource.BLE_SENSOR -> RefKind.ROOM_TEMPERATURE
    }

    fun label(kind: RefKind, id: String): UiText =
        options(kind).firstOrNull { it.id.equals(id, ignoreCase = true) }?.label ?: UiText.Res(R.string.ref_unknown, id)

    fun exists(kind: RefKind, id: String): Boolean = options(kind).any { it.id.equals(id, ignoreCase = true) }

    private fun List<SensorDto>.toOptions() = map { RefOption(it.address, UiText.Plain(it.name)) }

    companion object {
        fun groupLabel(group: GroupDto): UiText =
            if (group.kind == GroupKind.HOME) UiText.Res(R.string.group_home) else UiText.Plain(group.name)
    }
}
