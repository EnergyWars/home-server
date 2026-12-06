package com.wafflehq.lightdeck.data.hue

import com.wafflehq.homeserver.shared.model.GroupDto
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightDto
import com.wafflehq.homeserver.shared.model.SceneDto
import com.wafflehq.lightdeck.domain.model.DeviceBattery
import com.wafflehq.lightdeck.domain.model.GroupKind
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.domain.model.Light
import com.wafflehq.lightdeck.domain.model.LightCapabilities
import com.wafflehq.lightdeck.domain.model.LightColor
import com.wafflehq.lightdeck.domain.model.LightEffect
import com.wafflehq.lightdeck.domain.model.LightGroup
import com.wafflehq.lightdeck.domain.model.LightLevelReading
import com.wafflehq.lightdeck.domain.model.MotionSensor
import com.wafflehq.lightdeck.domain.model.Scene
import com.wafflehq.lightdeck.domain.model.TemperatureReading
import java.text.Collator
import java.time.Instant
import kotlin.math.roundToInt
import com.wafflehq.homeserver.shared.model.GroupKind as DtoGroupKind

class DomainSnapshotMapper(private val collator: Collator = Collator.getInstance()) {

    fun map(dto: HomeSnapshotDto): HomeSnapshot {
        val deviceNames = dto.devices.associate { it.id to it.name.trim() }
        val lights = dto.lights.map { light(it, deviceNames) }.sortedWith(compareBy(collator) { it.name })
        val lightsById = lights.associateBy { it.id }
        return HomeSnapshot(
            homeGroupedLightId = dto.groups.firstOrNull { it.kind == DtoGroupKind.HOME }?.id,
            groups = dto.groups.filter { it.kind != DtoGroupKind.HOME }.map { group(it, lightsById) }
                .sortedWith(compareBy(collator) { it.name }),
            lights = lights,
            scenes = dto.scenes.mapNotNull(::scene).sortedWith(compareBy(collator) { it.name }),
            motionSensors = dto.motionSensors.map { sensor ->
                MotionSensor(sensor.id, sensor.deviceId.orEmpty(), sensor.name.trim(), sensor.enabled, sensor.motion)
            }.sortedWith(compareBy(collator) { it.name }),
            temperatures = dto.motionSensors.mapNotNull { sensor ->
                sensor.temperatureId?.let { TemperatureReading(it, sensor.deviceId.orEmpty(), sensor.name.trim(), sensor.temperatureCelsius) }
            }.sortedWith(compareBy(collator) { it.name }),
            lightLevels = dto.motionSensors.mapNotNull { sensor ->
                sensor.lightLevelId?.let {
                    LightLevelReading(it, sensor.deviceId.orEmpty(), sensor.name.trim(), sensor.lightLevelLux?.roundToInt())
                }
            }.sortedWith(compareBy(collator) { it.name }),
            batteries = dto.devices.mapNotNull { device ->
                device.batteryPercent?.let { percent ->
                    DeviceBattery(device.id, device.name.trim(), percent, device.batteryState in LOW_BATTERY_STATES)
                }
            }.sortedWith(compareBy(collator) { it.name }),
            lastButtonPressAt = dto.buttons.mapNotNull { parseInstant(it.lastEventAt) }.maxOrNull(),
            lastMotionAt = dto.motionSensors.mapNotNull { parseInstant(it.lastMotionChange) }.maxOrNull(),
            details = dto,
        )
    }

    private fun light(dto: LightDto, deviceNames: Map<String, String>): Light {
        val capabilities = dto.capabilities
        val effects = capabilities.effects.mapNotNull(LightEffect::fromApi)
        return Light(
            id = dto.id,
            name = dto.deviceId?.let(deviceNames::get).orEmpty(),
            isOn = dto.on,
            brightness = dto.brightness?.toFloat() ?: FULL_BRIGHTNESS,
            color = colorOf(dto.mirek, dto.xy?.x, dto.xy?.y),
            capabilities = LightCapabilities(
                dimmable = capabilities.dimming,
                mirekRange = capabilities.mirekMin?.let { min -> capabilities.mirekMax?.let { max -> min..max } },
                supportsColor = capabilities.color,
                effects = if (effects.isEmpty()) emptyList() else (listOf(LightEffect.NONE) + effects).distinct(),
            ),
            effect = LightEffect.fromApi(dto.effect) ?: LightEffect.NONE,
        )
    }

    private fun group(dto: GroupDto, lights: Map<String, Light>): LightGroup {
        val members = dto.lightIds.mapNotNull { lights[it] }
        val lit = members.filter { it.isOn }
        val brightness = when {
            lit.isNotEmpty() -> lit.map { it.brightness }.average().toFloat()
            members.isNotEmpty() -> members.map { it.brightness }.average().toFloat()
            else -> FULL_BRIGHTNESS
        }
        return LightGroup(
            id = dto.ownerId,
            groupedLightId = dto.id,
            name = dto.name.trim(),
            kind = if (dto.kind == DtoGroupKind.ROOM) GroupKind.ROOM else GroupKind.ZONE,
            lightIds = dto.lightIds,
            isOn = dto.on,
            brightness = brightness,
            color = lit.ifEmpty { members }.firstNotNullOfOrNull { it.color },
        )
    }

    private fun scene(dto: SceneDto): Scene? {
        val groupId = dto.groupOwnerId ?: return null
        return Scene(
            id = dto.id,
            name = dto.name.trim(),
            groupId = groupId,
            isActive = dto.active,
            previewColor = colorOf(dto.previewMirek, dto.previewXy?.x, dto.previewXy?.y),
            previewBrightness = dto.previewBrightness?.toFloat(),
        )
    }

    private fun colorOf(mirek: Int?, x: Double?, y: Double?): LightColor? = when {
        mirek != null -> LightColor.Temperature(mirek)
        x != null && y != null -> LightColor.Xy(x, y)
        else -> null
    }

    private fun parseInstant(value: String?): Long? =
        value?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

    private companion object {
        const val FULL_BRIGHTNESS = 100f
        val LOW_BATTERY_STATES = setOf("low", "critical")
    }
}
