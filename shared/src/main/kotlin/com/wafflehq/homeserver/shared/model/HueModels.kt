package com.wafflehq.homeserver.shared.model

import kotlinx.serialization.Serializable

@Serializable
data class XyColor(val x: Double, val y: Double)

@Serializable
enum class DeviceKind { LIGHT, MOTION_SENSOR, BUTTON, BRIDGE, OTHER }

@Serializable
data class DeviceDto(
    val id: String,
    val name: String,
    val kind: DeviceKind,
    val productName: String? = null,
    val modelId: String? = null,
    val manufacturer: String? = null,
    val softwareVersion: String? = null,
    val archetype: String? = null,
    val serviceTypes: List<String> = emptyList(),
    val batteryPercent: Int? = null,
    val batteryState: String? = null,
    val reachable: Boolean? = null,
)

@Serializable
data class LightCapabilities(
    val dimming: Boolean = false,
    val minDimLevel: Double? = null,
    val colorTemperature: Boolean = false,
    val mirekMin: Int? = null,
    val mirekMax: Int? = null,
    val color: Boolean = false,
    val gamutType: String? = null,
    val gradientPointsMax: Int? = null,
    val gradientModes: List<String> = emptyList(),
    val effects: List<String> = emptyList(),
    val timedEffects: List<String> = emptyList(),
    val alerts: List<String> = emptyList(),
    val signals: List<String> = emptyList(),
    val dynamics: Boolean = false,
    val powerUp: Boolean = false,
)

@Serializable
data class PowerUpDto(
    val preset: String,
    val on: Boolean? = null,
    val brightness: Double? = null,
    val mirek: Int? = null,
    val xy: XyColor? = null,
)

@Serializable
data class LightDto(
    val id: String,
    val deviceId: String?,
    val name: String,
    val on: Boolean,
    val archetype: String? = null,
    val productName: String? = null,
    val brightness: Double? = null,
    val mirek: Int? = null,
    val xy: XyColor? = null,
    val gradient: List<XyColor> = emptyList(),
    val gradientMode: String? = null,
    val effect: String? = null,
    val timedEffect: String? = null,
    val dynamicsSpeed: Double? = null,
    val powerUp: PowerUpDto? = null,
    val reachable: Boolean? = null,
    val capabilities: LightCapabilities = LightCapabilities(),
)

@Serializable
enum class GroupKind { ROOM, ZONE, HOME }

@Serializable
data class GroupDto(
    val id: String,
    val ownerId: String,
    val name: String,
    val kind: GroupKind,
    val on: Boolean,
    val brightness: Double? = null,
    val lightIds: List<String> = emptyList(),
)

@Serializable
data class SceneDto(
    val id: String,
    val name: String,
    val groupOwnerId: String?,
    val active: Boolean,
    val speed: Double? = null,
    val previewMirek: Int? = null,
    val previewXy: XyColor? = null,
    val previewBrightness: Double? = null,
)

@Serializable
data class MotionSensorDto(
    val id: String,
    val deviceId: String?,
    val name: String,
    val enabled: Boolean,
    val motion: Boolean? = null,
    val motionValid: Boolean = true,
    val lastMotionChange: String? = null,
    val sensitivity: Int? = null,
    val sensitivityMax: Int? = null,
    val temperatureId: String? = null,
    val temperatureCelsius: Double? = null,
    val temperatureEnabled: Boolean? = null,
    val lightLevelId: String? = null,
    val lightLevel: Int? = null,
    val lightLevelLux: Double? = null,
    val lightLevelEnabled: Boolean? = null,
    val batteryPercent: Int? = null,
    val batteryState: String? = null,
    val reachable: Boolean? = null,
    val productName: String? = null,
)

@Serializable
data class ButtonDto(
    val id: String,
    val deviceId: String?,
    val name: String,
    val controlId: Int? = null,
    val lastEvent: String? = null,
    val lastEventAt: String? = null,
)

@Serializable
data class HomeSnapshotDto(
    val devices: List<DeviceDto> = emptyList(),
    val lights: List<LightDto> = emptyList(),
    val groups: List<GroupDto> = emptyList(),
    val scenes: List<SceneDto> = emptyList(),
    val motionSensors: List<MotionSensorDto> = emptyList(),
    val buttons: List<ButtonDto> = emptyList(),
    val fetchedAt: String? = null,
)

@Serializable
data class LightCommandDto(
    val on: Boolean? = null,
    val brightness: Double? = null,
    val brightnessDelta: Double? = null,
    val mirek: Int? = null,
    val xy: XyColor? = null,
    val gradient: List<XyColor>? = null,
    val effect: String? = null,
    val timedEffect: String? = null,
    val timedEffectDurationMs: Long? = null,
    val alert: String? = null,
    val signal: String? = null,
    val signalDurationMs: Long? = null,
    val dynamicsSpeed: Double? = null,
    val transitionMs: Long? = null,
    val powerUp: PowerUpDto? = null,
) {
    val isEmpty: Boolean
        get() = listOf(
            on, brightness, brightnessDelta, mirek, xy, gradient, effect, timedEffect, alert, signal, dynamicsSpeed, powerUp,
        ).all { it == null }
}

@Serializable
data class MotionSensorSettingsDto(
    val enabled: Boolean? = null,
    val sensitivity: Int? = null,
    val temperatureEnabled: Boolean? = null,
    val lightLevelEnabled: Boolean? = null,
)

@Serializable
data class BridgeStatusDto(
    val configured: Boolean,
    val host: String? = null,
    val bridgeId: String? = null,
    val name: String? = null,
    val connected: Boolean = false,
    val eventStreamConnected: Boolean = false,
    val lastError: String? = null,
)

@Serializable
data class DiscoveredBridgeDto(val id: String, val host: String)

@Serializable
data class BridgePairRequest(val host: String)

@Serializable
data class BridgeAppKeyRequest(val host: String, val appKey: String)
