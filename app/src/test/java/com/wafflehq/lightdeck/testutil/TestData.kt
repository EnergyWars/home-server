package com.wafflehq.lightdeck.testutil

import com.wafflehq.lightdeck.domain.model.BridgeConnection
import com.wafflehq.lightdeck.domain.model.BridgeInfo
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
import com.wafflehq.lightdeck.domain.model.Preset
import com.wafflehq.lightdeck.domain.model.Scene
import com.wafflehq.lightdeck.domain.model.TemperatureReading

val FullCapabilities = LightCapabilities(
    dimmable = true,
    mirekRange = 153..500,
    supportsColor = true,
    effects = listOf(LightEffect.NONE, LightEffect.CANDLE, LightEffect.FIRE),
)

fun light(
    id: String,
    name: String = "Light $id",
    isOn: Boolean = false,
    brightness: Float = 80f,
    color: LightColor? = LightColor.Temperature(370),
    capabilities: LightCapabilities = FullCapabilities,
    effect: LightEffect = LightEffect.NONE,
) = Light(id, name, isOn, brightness, color, capabilities, effect)

fun group(
    id: String,
    name: String,
    lightIds: List<String>,
    isOn: Boolean = false,
    brightness: Float = 80f,
    color: LightColor? = LightColor.Temperature(370),
    kind: GroupKind = GroupKind.ZONE,
) = LightGroup(id, "gl-$id", name, kind, lightIds, isOn, brightness, color)

fun scene(id: String, groupId: String, name: String = "Scene $id", active: Boolean = false) =
    Scene(id, name, groupId, active, LightColor.Temperature(447), 50f)

fun preset(
    id: Long,
    groupId: String,
    name: String = "Preset $id",
    brightness: Int = 50,
    color: LightColor? = LightColor.Temperature(288),
    sortOrder: Int = id.toInt(),
) = Preset(id, name, groupId, brightness, color, sortOrder)

val Ceiling = group("ceiling", "Ceiling", listOf("l1", "l2"), isOn = true, brightness = 60f)
val Desk = group("desk", "Desk lamp", listOf("l3"))

fun sampleSnapshot(): HomeSnapshot = HomeSnapshot(
    homeGroupedLightId = "home",
    groups = listOf(Ceiling, Desk),
    lights = listOf(
        light("l1", "Middle", isOn = true, brightness = 60f),
        light("l2", "Kitchen side", isOn = true, brightness = 60f),
        light("l3", "Desk", brightness = 100f, color = LightColor.Temperature(288)),
    ),
    scenes = listOf(scene("s1", "ceiling", "Relax"), scene("s2", "ceiling", "Read", active = true), scene("s3", "desk", "Concentrate")),
    motionSensors = listOf(MotionSensor("m1", "dev-motion", "Motion sensor", enabled = true, motionDetected = false)),
    temperatures = listOf(TemperatureReading("t1", "dev-motion", "Motion sensor", 20.2)),
    lightLevels = listOf(LightLevelReading("ll1", "dev-motion", "Motion sensor", 3)),
    batteries = listOf(
        DeviceBattery("dev-motion", "Motion sensor", 80, low = false),
        DeviceBattery("dev-button", "Button A", 5, low = true),
    ),
)

val SampleConnection = BridgeConnection(
    host = "192.168.1.50",
    appKey = "secret-key",
    certificatePin = "sha256/pin",
    bridgeId = "a1b2c3fffe000001",
    bridgeName = "Hue Bridge",
)

val SampleBridgeInfo = BridgeInfo("192.168.1.50", "a1b2c3fffe000001", "Hue Bridge", "sha256/pin")
