package com.wafflehq.homeserver.core.hue

import com.wafflehq.homeserver.shared.model.ButtonDto
import com.wafflehq.homeserver.shared.model.DeviceDto
import com.wafflehq.homeserver.shared.model.DeviceKind
import com.wafflehq.homeserver.shared.model.GroupDto
import com.wafflehq.homeserver.shared.model.GroupKind
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCapabilities
import com.wafflehq.homeserver.shared.model.LightDto
import com.wafflehq.homeserver.shared.model.MotionSensorDto
import com.wafflehq.homeserver.shared.model.PowerUpDto
import com.wafflehq.homeserver.shared.model.SceneDto
import com.wafflehq.homeserver.shared.model.XyColor
import com.wafflehq.homeserver.shared.util.LightLevels
import kotlinx.serialization.json.JsonObject

object HueTypes {
    const val DEVICE = "device"
    const val LIGHT = "light"
    const val GROUPED_LIGHT = "grouped_light"
    const val ROOM = "room"
    const val ZONE = "zone"
    const val BRIDGE_HOME = "bridge_home"
    const val SCENE = "scene"
    const val MOTION = "motion"
    const val TEMPERATURE = "temperature"
    const val LIGHT_LEVEL = "light_level"
    const val DEVICE_POWER = "device_power"
    const val BUTTON = "button"
    const val ZIGBEE_CONNECTIVITY = "zigbee_connectivity"
    const val BRIDGE = "bridge"
}

class HueSnapshotMapper {

    fun map(resources: Collection<JsonObject>, fetchedAt: String?): HomeSnapshotDto {
        val index = ResourceIndex(resources)
        return HomeSnapshotDto(
            devices = index.ofType(HueTypes.DEVICE).map { device(it, index) }.sortedBy { it.name.lowercase() },
            lights = index.ofType(HueTypes.LIGHT).mapNotNull { light(it, index) }.sortedBy { it.name.lowercase() },
            groups = index.ofType(HueTypes.GROUPED_LIGHT).mapNotNull { group(it, index) }
                .sortedWith(compareBy({ it.kind }, { it.name.lowercase() })),
            scenes = index.ofType(HueTypes.SCENE).mapNotNull { scene(it) }.sortedBy { it.name.lowercase() },
            motionSensors = index.ofType(HueTypes.MOTION).mapNotNull { motion(it, index) }.sortedBy { it.name.lowercase() },
            buttons = index.ofType(HueTypes.BUTTON).mapNotNull { button(it, index) }
                .sortedWith(compareBy({ it.name.lowercase() }, { it.controlId })),
            fetchedAt = fetchedAt,
        )
    }

    private fun device(resource: JsonObject, index: ResourceIndex): DeviceDto {
        val services = resource.refs("services")
        val serviceTypes = services.map { it.rtype }.distinct()
        val power = index.service(resource, HueTypes.DEVICE_POWER)
        return DeviceDto(
            id = resource.id.orEmpty(),
            name = resource.string("metadata", "name").orEmpty(),
            kind = kindOf(serviceTypes),
            productName = resource.string("product_data", "product_name"),
            modelId = resource.string("product_data", "model_id"),
            manufacturer = resource.string("product_data", "manufacturer_name"),
            softwareVersion = resource.string("product_data", "software_version"),
            archetype = resource.string("metadata", "archetype") ?: resource.string("product_data", "product_archetype"),
            serviceTypes = serviceTypes,
            batteryPercent = power?.int("power_state", "battery_level"),
            batteryState = power?.string("power_state", "battery_state"),
            reachable = reachable(resource, index),
        )
    }

    private fun kindOf(serviceTypes: List<String>): DeviceKind = when {
        HueTypes.BRIDGE in serviceTypes -> DeviceKind.BRIDGE
        HueTypes.LIGHT in serviceTypes -> DeviceKind.LIGHT
        HueTypes.MOTION in serviceTypes -> DeviceKind.MOTION_SENSOR
        HueTypes.BUTTON in serviceTypes -> DeviceKind.BUTTON
        else -> DeviceKind.OTHER
    }

    private fun reachable(device: JsonObject?, index: ResourceIndex): Boolean? {
        val connectivity = device?.refs("services")?.firstOrNull { it.rtype == HueTypes.ZIGBEE_CONNECTIVITY }
            ?.let { index[it.rid] } ?: return null
        return connectivity.string("status") == "connected"
    }

    private fun light(resource: JsonObject, index: ResourceIndex): LightDto? {
        val id = resource.id ?: return null
        val owner = resource.ref("owner")?.let { index[it.rid] }
        val gradient = resource.obj("gradient")
        val effectsV2 = resource.obj("effects_v2")
        val effects = resource.obj("effects")
        val effectValues = effectsV2?.array("action", "effect_values").strings()
            .ifEmpty { effectsV2?.array("status", "effect_values").strings() }
            .ifEmpty { effects?.array("effect_values").strings() }
            .ifEmpty { effects?.array("status_values").strings() }
        val activeEffect = effectsV2?.string("status", "effect") ?: effects?.string("status") ?: effects?.string("effect")
        val timed = resource.obj("timed_effects")
        return LightDto(
            id = id,
            deviceId = resource.ref("owner")?.rid,
            name = resource.string("metadata", "name") ?: owner?.string("metadata", "name").orEmpty(),
            on = resource.bool("on", "on") ?: false,
            archetype = resource.string("metadata", "archetype"),
            productName = owner?.string("product_data", "product_name"),
            brightness = resource.double("dimming", "brightness"),
            mirek = resource.int("color_temperature", "mirek")?.takeIf { resource.bool("color_temperature", "mirek_valid") != false },
            xy = xyOf(resource.obj("color", "xy")),
            gradient = gradient?.array("points").objects().mapNotNull { xyOf(it.obj("color", "xy")) },
            gradientMode = gradient?.string("mode"),
            effect = activeEffect?.takeUnless { it == NO_EFFECT },
            timedEffect = timed?.string("effect")?.takeUnless { it == NO_EFFECT },
            dynamicsSpeed = resource.double("dynamics", "speed"),
            powerUp = powerUp(resource.obj("powerup")),
            reachable = reachable(owner, index),
            capabilities = LightCapabilities(
                dimming = resource.obj("dimming") != null,
                minDimLevel = resource.double("dimming", "min_dim_level"),
                colorTemperature = resource.obj("color_temperature") != null,
                mirekMin = resource.int("color_temperature", "mirek_schema", "mirek_minimum"),
                mirekMax = resource.int("color_temperature", "mirek_schema", "mirek_maximum"),
                color = resource.obj("color") != null,
                gamutType = resource.string("color", "gamut_type"),
                gradientPointsMax = gradient?.int("points_capable"),
                gradientModes = gradient?.array("mode_values").strings(),
                effects = effectValues.filterNot { it == NO_EFFECT },
                timedEffects = timed?.array("status_values").strings().filterNot { it == NO_EFFECT },
                alerts = resource.array("alert", "action_values").strings(),
                signals = resource.array("signaling", "signal_values").strings(),
                dynamics = resource.obj("dynamics") != null,
                powerUp = resource.obj("powerup") != null,
            ),
        )
    }

    private fun powerUp(node: JsonObject?): PowerUpDto? {
        node ?: return null
        val preset = node.string("preset") ?: return null
        val color = node.obj("color")
        return PowerUpDto(
            preset = preset,
            on = node.bool("on", "on", "on"),
            brightness = node.double("dimming", "dimming", "brightness"),
            mirek = color?.int("color_temperature", "mirek"),
            xy = xyOf(color?.obj("color", "xy")),
        )
    }

    private fun xyOf(node: JsonObject?): XyColor? {
        val x = node?.double("x") ?: return null
        val y = node.double("y") ?: return null
        return XyColor(x, y)
    }

    private fun group(resource: JsonObject, index: ResourceIndex): GroupDto? {
        val id = resource.id ?: return null
        val ownerRef = resource.ref("owner") ?: return null
        val owner = index[ownerRef.rid]
        val kind = when (ownerRef.rtype) {
            HueTypes.ROOM -> GroupKind.ROOM
            HueTypes.ZONE -> GroupKind.ZONE
            HueTypes.BRIDGE_HOME -> GroupKind.HOME
            else -> return null
        }
        return GroupDto(
            id = id,
            ownerId = ownerRef.rid,
            name = owner?.string("metadata", "name").orEmpty(),
            kind = kind,
            on = resource.bool("on", "on") ?: false,
            brightness = resource.double("dimming", "brightness"),
            lightIds = lightIdsOf(owner, index),
        )
    }

    private fun lightIdsOf(owner: JsonObject?, index: ResourceIndex): List<String> {
        owner ?: return emptyList()
        if (owner.type == HueTypes.BRIDGE_HOME) return index.ofType(HueTypes.LIGHT).mapNotNull { it.id }
        return owner.refs("children").flatMap { child ->
            when (child.rtype) {
                HueTypes.LIGHT -> listOf(child.rid)
                HueTypes.DEVICE -> index[child.rid]?.refs("services").orEmpty()
                    .filter { it.rtype == HueTypes.LIGHT }.map { it.rid }
                else -> emptyList()
            }
        }.distinct()
    }

    private fun scene(resource: JsonObject): SceneDto? {
        val id = resource.id ?: return null
        val action = resource.array("actions").objects().firstOrNull()?.obj("action")
        return SceneDto(
            id = id,
            name = resource.string("metadata", "name").orEmpty(),
            groupOwnerId = resource.ref("group")?.rid,
            active = resource.string("status", "active").let { it != null && it != "inactive" },
            speed = resource.double("speed"),
            previewMirek = action?.int("color_temperature", "mirek"),
            previewXy = xyOf(action?.obj("color", "xy")),
            previewBrightness = action?.double("dimming", "brightness"),
        )
    }

    private fun motion(resource: JsonObject, index: ResourceIndex): MotionSensorDto? {
        val id = resource.id ?: return null
        val deviceRef = resource.ref("owner")
        val device = deviceRef?.let { index[it.rid] }
        val temperature = index.service(device, HueTypes.TEMPERATURE)
        val lightLevel = index.service(device, HueTypes.LIGHT_LEVEL)
        val power = index.service(device, HueTypes.DEVICE_POWER)
        val motionReport = resource.obj("motion", "motion_report")
        val rawLevel = lightLevel?.int("light", "light_level_report", "light_level") ?: lightLevel?.int("light", "light_level")
        return MotionSensorDto(
            id = id,
            deviceId = deviceRef?.rid,
            name = device?.string("metadata", "name") ?: resource.string("metadata", "name").orEmpty(),
            enabled = resource.bool("enabled") ?: true,
            motion = motionReport?.bool("motion") ?: resource.bool("motion", "motion"),
            motionValid = resource.bool("motion", "motion_valid") ?: true,
            lastMotionChange = motionReport?.string("changed"),
            sensitivity = resource.int("sensitivity", "sensitivity"),
            sensitivityMax = resource.int("sensitivity", "sensitivity_max"),
            temperatureId = temperature?.id,
            temperatureCelsius = temperature?.double("temperature", "temperature_report", "temperature")
                ?: temperature?.double("temperature", "temperature"),
            temperatureEnabled = temperature?.bool("enabled"),
            lightLevelId = lightLevel?.id,
            lightLevel = rawLevel,
            lightLevelLux = rawLevel?.let(LightLevels::toLux),
            lightLevelEnabled = lightLevel?.bool("enabled"),
            batteryPercent = power?.int("power_state", "battery_level"),
            batteryState = power?.string("power_state", "battery_state"),
            reachable = reachable(device, index),
            productName = device?.string("product_data", "product_name"),
        )
    }

    private fun button(resource: JsonObject, index: ResourceIndex): ButtonDto? {
        val id = resource.id ?: return null
        val deviceRef = resource.ref("owner")
        val report = resource.obj("button", "button_report")
        return ButtonDto(
            id = id,
            deviceId = deviceRef?.rid,
            name = deviceRef?.let { index[it.rid] }?.string("metadata", "name").orEmpty(),
            controlId = resource.int("metadata", "control_id"),
            lastEvent = report?.string("event") ?: resource.string("button", "last_event"),
            lastEventAt = report?.string("updated"),
        )
    }

    private class ResourceIndex(resources: Collection<JsonObject>) {
        private val byId = resources.mapNotNull { r -> r.id?.let { it to r } }.toMap()
        private val byType = resources.groupBy { it.type.orEmpty() }
        private val byOwner = resources.groupBy { it.ref("owner")?.rid }

        operator fun get(id: String): JsonObject? = byId[id]

        fun service(device: JsonObject?, type: String): JsonObject? {
            val id = device?.id ?: return null
            return device.refs("services").firstOrNull { it.rtype == type }?.let { byId[it.rid] }
                ?: byOwner[id].orEmpty().firstOrNull { it.type == type }
        }

        fun ofType(type: String): List<JsonObject> = byType[type].orEmpty()
    }

    companion object {
        const val NO_EFFECT = "no_effect"
    }
}
