package com.wafflehq.homeserver.core.hue

import com.wafflehq.homeserver.core.hue.EncodeTarget
import com.wafflehq.homeserver.core.hue.HueCommandEncoder
import com.wafflehq.homeserver.core.hue.HueSnapshotMapper
import com.wafflehq.homeserver.core.hue.JsonMerge
import com.wafflehq.homeserver.core.hue.array
import com.wafflehq.homeserver.core.hue.asObject
import com.wafflehq.homeserver.core.hue.bool
import com.wafflehq.homeserver.core.hue.id
import com.wafflehq.homeserver.core.hue.int
import com.wafflehq.homeserver.core.hue.long
import com.wafflehq.homeserver.core.hue.ref
import com.wafflehq.homeserver.core.hue.refs
import com.wafflehq.homeserver.core.hue.string
import com.wafflehq.homeserver.core.hue.strings
import com.wafflehq.homeserver.core.hue.type
import com.wafflehq.homeserver.core.testutil.Fixtures
import com.wafflehq.homeserver.shared.model.DeviceKind
import com.wafflehq.homeserver.shared.model.GroupKind
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.homeserver.shared.model.PowerUpDto
import com.wafflehq.homeserver.shared.model.XyColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

class HueSnapshotMapperTest {
    private val snapshot = HueSnapshotMapper().map(Fixtures.hueResources(), "2026-12-05T10:00:00Z")

    @Test
    fun `devices are classified with battery and reachability`() {
        val byId = snapshot.devices.associateBy { it.id }
        assertEquals(DeviceKind.BRIDGE, byId.getValue("dev-bridge").kind)
        assertEquals(DeviceKind.LIGHT, byId.getValue("dev-strip").kind)
        assertEquals(true, byId.getValue("dev-strip").reachable)
        assertEquals(false, byId.getValue("dev-bulb").reachable)
        assertEquals(DeviceKind.MOTION_SENSOR, byId.getValue("dev-motion").kind)
        assertEquals(87, byId.getValue("dev-motion").batteryPercent)
        assertEquals(DeviceKind.BUTTON, byId.getValue("dev-dimmer").kind)
        assertEquals("low", byId.getValue("dev-dimmer").batteryState)
        assertEquals(DeviceKind.OTHER, byId.getValue("dev-plug").kind)
        assertNull(byId.getValue("dev-plug").reachable)
        assertEquals("Hue gradient lightstrip", byId.getValue("dev-strip").productName)
        assertEquals("2026-12-05T10:00:00Z", snapshot.fetchedAt)
    }

    @Test
    fun `gradient light exposes all capabilities`() {
        val strip = snapshot.lights.first { it.id == "light-strip" }
        assertTrue(strip.on)
        assertEquals(62.5, strip.brightness)
        assertNull(strip.mirek)
        assertEquals(XyColor(0.4573, 0.41), strip.xy)
        assertEquals(listOf(XyColor(0.2, 0.3), XyColor(0.5, 0.4)), strip.gradient)
        assertEquals("interpolated_palette", strip.gradientMode)
        assertEquals("candle", strip.effect)
        assertNull(strip.timedEffect)
        assertEquals(0.4, strip.dynamicsSpeed)
        assertEquals(PowerUpDto("custom", true, 80.0, 366, null), strip.powerUp)
        assertEquals(true, strip.reachable)
        assertEquals("Hue gradient lightstrip", strip.productName)
        val caps = strip.capabilities
        assertTrue(caps.dimming && caps.color && caps.colorTemperature && caps.dynamics && caps.powerUp)
        assertEquals(0.2, caps.minDimLevel)
        assertEquals(153, caps.mirekMin)
        assertEquals(500, caps.mirekMax)
        assertEquals("C", caps.gamutType)
        assertEquals(5, caps.gradientPointsMax)
        assertEquals(listOf("interpolated_palette", "random_pixelated"), caps.gradientModes)
        assertEquals(listOf("candle", "fire", "sparkle", "prism"), caps.effects)
        assertEquals(listOf("sunrise", "sunset"), caps.timedEffects)
        assertEquals(listOf("breathe"), caps.alerts)
        assertEquals(listOf("no_signal", "on_off", "alternating"), caps.signals)
    }

    @Test
    fun `white ambiance light uses legacy effects`() {
        val bulb = snapshot.lights.first { it.id == "light-bulb" }
        assertFalse(bulb.on)
        assertEquals(366, bulb.mirek)
        assertNull(bulb.effect)
        assertEquals(listOf("candle"), bulb.capabilities.effects)
        assertFalse(bulb.capabilities.color)
        assertEquals(false, bulb.reachable)
    }

    @Test
    fun `groups resolve rooms zones and home`() {
        assertEquals(listOf("gl-living", "gl-hall", "gl-home"), snapshot.groups.map { it.id })
        val living = snapshot.groups.first { it.id == "gl-living" }
        assertEquals(GroupKind.ROOM, living.kind)
        assertEquals("Wohnzimmer", living.name)
        assertEquals(listOf("light-strip"), living.lightIds)
        val hall = snapshot.groups.first { it.id == "gl-hall" }
        assertEquals(GroupKind.ZONE, hall.kind)
        assertEquals(listOf("light-bulb"), hall.lightIds)
        assertNull(hall.brightness)
        val home = snapshot.groups.first { it.id == "gl-home" }
        assertEquals(GroupKind.HOME, home.kind)
        assertEquals("", home.name)
        assertEquals(setOf("light-strip", "light-bulb"), home.lightIds.toSet())
    }

    @Test
    fun `scenes report active state`() {
        assertEquals(listOf("Entspannen", "Lesen"), snapshot.scenes.map { it.name })
        assertTrue(snapshot.scenes.first { it.id == "scene-read" }.active)
        assertFalse(snapshot.scenes.first { it.id == "scene-relax" }.active)
        assertEquals("room-living", snapshot.scenes.first().groupOwnerId)
        val read = snapshot.scenes.first { it.id == "scene-read" }
        assertEquals(366, read.previewMirek)
        assertEquals(40.0, read.previewBrightness)
        assertEquals(XyColor(0.5, 0.4), snapshot.scenes.first { it.id == "scene-relax" }.previewXy)
    }

    @Test
    fun `invalid mirek is dropped`() {
        val light = json(
            """{"id":"l","type":"light","on":{"on":true},"color_temperature":{"mirek":300,"mirek_valid":false}}""",
        )
        assertNull(HueSnapshotMapper().map(listOf(light), null).lights.single().mirek)
    }

    @Test
    fun `sub sensors are found by owner when the device lists no services`() {
        val resources = listOf(
            json("""{"id":"dev","type":"device","metadata":{"name":"Flur"}}"""),
            json("""{"id":"m","type":"motion","owner":{"rid":"dev","rtype":"device"},"enabled":true,"motion":{"motion":false}}"""),
            json("""{"id":"t","type":"temperature","owner":{"rid":"dev","rtype":"device"},"temperature":{"temperature":19.5}}"""),
            json("""{"id":"p","type":"device_power","owner":{"rid":"dev","rtype":"device"},"power_state":{"battery_level":42}}"""),
        )
        val snapshot = HueSnapshotMapper().map(resources, null)
        val sensor = snapshot.motionSensors.single()
        assertEquals("t", sensor.temperatureId)
        assertEquals(19.5, sensor.temperatureCelsius)
        assertEquals(42, sensor.batteryPercent)
        assertEquals(42, snapshot.devices.single().batteryPercent)
    }

    @Test
    fun `motion sensor combines all services`() {
        val sensor = snapshot.motionSensors.single()
        assertEquals("motion-1", sensor.id)
        assertEquals("Bewegungsmelder Flur", sensor.name)
        assertTrue(sensor.enabled)
        assertEquals(false, sensor.motion)
        assertEquals("2026-12-05T10:00:00.000Z", sensor.lastMotionChange)
        assertEquals(2, sensor.sensitivity)
        assertEquals(4, sensor.sensitivityMax)
        assertEquals("temp-1", sensor.temperatureId)
        assertEquals(21.37, sensor.temperatureCelsius)
        assertEquals(true, sensor.temperatureEnabled)
        assertEquals("ll-1", sensor.lightLevelId)
        assertEquals(20001, sensor.lightLevel)
        assertEquals(100.0, sensor.lightLevelLux)
        assertEquals(false, sensor.lightLevelEnabled)
        assertEquals(87, sensor.batteryPercent)
        assertEquals(true, sensor.reachable)
        assertEquals("Hue motion sensor", sensor.productName)
    }

    @Test
    fun `buttons carry last event`() {
        assertEquals(listOf(1, 4), snapshot.buttons.map { it.controlId })
        val first = snapshot.buttons.first()
        assertEquals("Dimmer", first.name)
        assertEquals("short_release", first.lastEvent)
        assertEquals("2026-12-05T09:00:00.000Z", first.lastEventAt)
        assertNull(snapshot.buttons.last().lastEvent)
    }

    @Test
    fun `incomplete resources are skipped or defaulted`() {
        val minimal = HueSnapshotMapper().map(
            listOf(
                json("""{"type":"light"}"""),
                json("""{"id":"l","type":"light","owner":{"rid":"missing","rtype":"device"}}"""),
                json("""{"id":"g","type":"grouped_light"}"""),
                json("""{"type":"scene"}"""),
                json("""{"type":"motion"}"""),
                json("""{"id":"m","type":"motion","motion":{"motion":true}}"""),
                json("""{"type":"button"}"""),
                json("""{"id":"d","type":"device"}"""),
                json("""{"id":"p","type":"light","powerup":{"configured":true},"color":{"xy":{"x":0.1}}}"""),
            ),
            null,
        )
        assertEquals(listOf("", ""), minimal.lights.map { it.name })
        assertNull(minimal.lights.first { it.id == "p" }.powerUp)
        assertNull(minimal.lights.first { it.id == "p" }.xy)
        assertEquals(emptyList(), minimal.groups)
        assertEquals(emptyList(), minimal.scenes)
        assertEquals(true, minimal.motionSensors.single().motion)
        assertEquals(emptyList(), minimal.buttons)
        assertEquals(DeviceKind.OTHER, minimal.devices.single().kind)
    }

    @Test
    fun `json helpers merge nested objects`() {
        val merged = JsonMerge.merge(json("""{"a":{"b":1,"c":2},"d":1}"""), json("""{"a":{"b":3},"e":4}"""))
        assertEquals(json("""{"a":{"b":3,"c":2},"d":1,"e":4}"""), merged)
        assertEquals(3, json("""{"x":3.7}""").int("x"))
        assertEquals(5L, json("""{"x":5}""").long("x"))
        assertNull(json("""{"x":"s"}""").bool("x"))
        assertNull(json("""{"x":1}""").string("x"))
        assertEquals(emptyList(), json("""{}""").refs("services"))
        assertEquals(listOf("a"), json("""{"x":["a",1]}""").array("x").strings())
        assertNull(json("""{"o":{"x":1}}""").ref("o"))
        assertNull(json("""{"o":1}""")["o"].asObject())
    }
}

class HueCommandEncoderTest {

    @Test
    fun `light command encodes every field`() {
        val command = LightCommandDto(
            on = true, brightness = 120.0, brightnessDelta = -10.0, mirek = 300, xy = XyColor(1.4, -0.1),
            gradient = listOf(XyColor(0.1, 0.2)), effect = "fire", timedEffect = "sunrise", timedEffectDurationMs = 60_000,
            alert = "breathe", signal = "on_off", signalDurationMs = 2_000, dynamicsSpeed = 3.0, transitionMs = 400,
            powerUp = PowerUpDto("custom", null, 150.0, null, XyColor(0.3, 0.3)),
        )
        val expected = json(
            """{"on":{"on":true},"dimming":{"brightness":100.0},"dimming_delta":{"action":"down","brightness_delta":10.0},
               "color_temperature":{"mirek":300},"color":{"xy":{"x":1.0,"y":0.0}},"alert":{"action":"breathe"},
               "signaling":{"signal":"on_off","duration":2000},"dynamics":{"duration":400,"speed":1.0},
               "gradient":{"points":[{"color":{"xy":{"x":0.1,"y":0.2}}}]},"effects_v2":{"action":{"effect":"fire"}},
               "timed_effects":{"effect":"sunrise","duration":60000},
               "powerup":{"preset":"custom","on":{"mode":"on","on":{"on":true}},"dimming":{"mode":"dimming","dimming":{"brightness":100.0}},
               "color":{"mode":"color","color":{"xy":{"x":0.3,"y":0.3}}}}}""",
        )
        assertEquals(expected, HueCommandEncoder.encode(command, EncodeTarget.LIGHT))
    }

    @Test
    fun `group command drops light only fields`() {
        val command = LightCommandDto(on = false, brightnessDelta = 20.0, gradient = listOf(XyColor(0.1, 0.1)), effect = "candle", signal = "on_off")
        assertEquals(
            json("""{"on":{"on":false},"dimming_delta":{"action":"up","brightness_delta":20.0},"signaling":{"signal":"on_off"}}"""),
            HueCommandEncoder.encode(command, EncodeTarget.GROUP),
        )
    }

    @Test
    fun `legacy effects and power up presets`() {
        assertEquals(
            json("""{"effects":{"effect":"candle"},"timed_effects":{"effect":"sunset"},"powerup":{"preset":"safety"}}"""),
            HueCommandEncoder.encode(
                LightCommandDto(effect = "candle", timedEffect = "sunset", powerUp = PowerUpDto("safety")),
                EncodeTarget.LIGHT,
                effectsV2 = false,
            ),
        )
        assertEquals(
            json("""{"powerup":{"preset":"custom","on":{"mode":"on","on":{"on":false}},"color":{"mode":"color_temperature","color_temperature":{"mirek":250}}}}"""),
            HueCommandEncoder.encode(LightCommandDto(powerUp = PowerUpDto("custom", false, mirek = 250)), EncodeTarget.LIGHT),
        )
        assertEquals(
            json("""{"powerup":{"preset":"custom","on":{"mode":"on","on":{"on":true}}}}"""),
            HueCommandEncoder.encode(LightCommandDto(powerUp = PowerUpDto("custom")), EncodeTarget.LIGHT),
        )
        assertEquals(json("""{"dynamics":{"speed":0.5}}"""), HueCommandEncoder.encode(LightCommandDto(dynamicsSpeed = 0.5), EncodeTarget.LIGHT))
        assertEquals(json("""{}"""), HueCommandEncoder.encode(LightCommandDto(brightnessDelta = 0.0), EncodeTarget.LIGHT))
    }

    @Test
    fun `other encoders`() {
        assertEquals(json("""{"recall":{"action":"active"}}"""), HueCommandEncoder.sceneRecall(null, null))
        assertEquals(
            json("""{"recall":{"action":"active","duration":500,"dimming":{"brightness":40.0}}}"""),
            HueCommandEncoder.sceneRecall(40.0, 500),
        )
        assertEquals(
            json("""{"enabled":true,"sensitivity":{"sensitivity":3}}"""),
            HueCommandEncoder.motionSettings(MotionSensorSettingsDto(enabled = true, sensitivity = 3)),
        )
        assertEquals(json("""{"enabled":false}"""), HueCommandEncoder.enabled(false))
    }
}
