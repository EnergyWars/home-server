package com.wafflehq.lightdeck.testutil

import com.wafflehq.homeserver.shared.model.Brightness
import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.model.SensorCandidateDto
import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorHistoryDto
import com.wafflehq.homeserver.shared.model.SensorHistoryReportDto
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.homeserver.shared.model.SensorReadingDto
import com.wafflehq.homeserver.shared.routine.ContactCondition
import com.wafflehq.homeserver.shared.model.BridgeStatusDto
import com.wafflehq.homeserver.shared.model.ButtonDto
import com.wafflehq.homeserver.shared.model.EventDto
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.homeserver.shared.model.GroupDto
import com.wafflehq.homeserver.shared.model.GroupKind
import com.wafflehq.homeserver.shared.model.HistoryResolution
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightHistoryDto
import com.wafflehq.homeserver.shared.model.LightHistoryReportDto
import com.wafflehq.homeserver.shared.model.LightCapabilities
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.LightDto
import com.wafflehq.homeserver.shared.model.MotionSensorDto
import com.wafflehq.homeserver.shared.model.PowerUpDto
import com.wafflehq.homeserver.shared.model.SceneDto
import com.wafflehq.homeserver.shared.model.ServerSettingsDto
import com.wafflehq.homeserver.shared.model.ServerStatusDto
import com.wafflehq.homeserver.shared.model.ValveCandidateDto
import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.homeserver.shared.model.ValveHistoryDto
import com.wafflehq.homeserver.shared.model.ValveHistoryReportDto
import com.wafflehq.homeserver.shared.model.ValveIssue
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.shared.model.XyColor
import com.wafflehq.homeserver.shared.routine.Comparison
import com.wafflehq.homeserver.shared.routine.LightAction
import com.wafflehq.homeserver.shared.routine.LightLevelCondition
import com.wafflehq.homeserver.shared.routine.MotionTrigger
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.routine.TargetType

object ServerTestData {
    const val VALVE_ADDRESS = "AA:BB:CC:DD:EE:01"

    val fullCapabilities = LightCapabilities(
        dimming = true, minDimLevel = 0.5, colorTemperature = true, mirekMin = 153, mirekMax = 500, color = true,
        gamutType = "C", gradientPointsMax = 5, gradientModes = listOf("interpolated_palette"),
        effects = listOf("no_effect", "candle", "fire", "prism"), timedEffects = listOf("no_effect", "sunrise", "sunset"),
        alerts = listOf("breathe"), signals = listOf("no_signal", "on_off", "on_off_color", "alternating"),
        dynamics = true, powerUp = true,
    )

    val gradientLight = LightDto(
        id = "light-1", deviceId = "device-1", name = "Volora", on = true, archetype = "hue_lightstrip_tv",
        productName = "Hue gradient", brightness = 60.0, mirek = 300, xy = XyColor(0.4, 0.4),
        gradient = listOf(XyColor(0.6, 0.3), XyColor(0.2, 0.2)), effect = "no_effect", dynamicsSpeed = 0.5,
        powerUp = PowerUpDto(preset = "last_on_state"), reachable = true, capabilities = fullCapabilities,
    )

    val plainLight = LightDto(id = "light-2", deviceId = "device-2", name = "Hallway", on = false, reachable = false)

    val room = GroupDto("room-1", "room-owner-1", "Living room", GroupKind.ROOM, on = true, brightness = 60.0, lightIds = listOf("light-1"))
    val zone = GroupDto("zone-1", "zone-owner-1", "Downstairs", GroupKind.ZONE, on = false, lightIds = listOf("light-1", "light-2"))
    val home = GroupDto("home-1", "home-owner-1", "Home", GroupKind.HOME, on = true, lightIds = listOf("light-1", "light-2"))

    val scene = SceneDto("scene-1", "Relax", groupOwnerId = "room-owner-1", active = true)

    val motionSensor = MotionSensorDto(
        id = "motion-1", deviceId = "device-3", name = "Hall sensor", enabled = true, motion = true,
        lastMotionChange = "2026-12-05T10:15:30Z", sensitivity = 2, sensitivityMax = 4,
        temperatureId = "temp-1", temperatureCelsius = 21.5, temperatureEnabled = true,
        lightLevelId = "level-1", lightLevel = 20000, lightLevelLux = 99.0, lightLevelEnabled = true,
        batteryPercent = 80, reachable = true, productName = "Hue motion sensor",
    )

    val button = ButtonDto("button-1", "device-4", "Dimmer", controlId = 1, lastEvent = "short_release", lastEventAt = "2026-12-05T09:00:00Z")

    val snapshot = HomeSnapshotDto(
        lights = listOf(gradientLight, plainLight),
        groups = listOf(room, zone, home),
        scenes = listOf(scene),
        motionSensors = listOf(motionSensor),
        buttons = listOf(button),
        fetchedAt = "2026-12-05T10:16:00Z",
    )

    val valve = ValveDto(
        address = VALVE_ADDRESS, name = "Bedroom",
        status = ValveStatusDto(currentCelsius = 20.5, targetCelsius = 21.0, valvePercent = 40, issues = setOf(ValveIssue.BATTERY_LOW)),
        temperatureOffset = -0.5, batteryPercent = 15, lastUpdated = "2026-12-05T10:00:00Z",
    )

    const val CONTACT_ADDRESS = "C0:00:00:00:00:01"
    const val CLIMATE_ADDRESS = "C0:00:00:00:00:02"

    val contactSensor = SensorDto(
        address = CONTACT_ADDRESS, name = "Window", kind = SensorKind.CONTACT,
        reading = SensorReadingDto(contactOpen = true, motion = false, brightness = Brightness.BRIGHT, batteryPercent = 90),
        lastSeen = "2026-12-05T10:15:00Z", contactChangedAt = "2026-12-05T10:00:00Z", stale = false,
    )

    val climateSensor = SensorDto(
        address = CLIMATE_ADDRESS, name = "Living climate", kind = SensorKind.CLIMATE,
        reading = SensorReadingDto(temperature = 21.4, humidity = 55, lux = 12.0, batteryPercent = 5, batteryLow = true),
        stale = true,
    )

    val sensorCandidate = SensorCandidateDto("C0:00:00:00:00:03", SensorKind.CONTACT, rssi = -50, reading = SensorReadingDto())

    val heatingLock = HeatingLockDto(
        id = "lock-1", name = "Window open", conditions = listOf(ContactCondition(CONTACT_ADDRESS, true)),
    )

    val candidate = ValveCandidateDto("AA:BB:CC:DD:EE:02", "SBTR-EU", -60, likelyValve = true)

    val status = ServerStatusDto(
        version = "1.0.0", startedAt = "2026-12-05T08:00:00Z", now = "2026-12-05T10:16:00Z",
        bridge = BridgeStatusDto(configured = true, host = "192.0.2.10", bridgeId = "bridge", name = "Hue Bridge", connected = true, eventStreamConnected = true),
        bluetoothAvailable = true, valveCount = 1, routineCount = 1, locationConfigured = true,
        sunrise = "2026-12-05T07:05:00Z", sunset = "2026-12-05T15:20:00Z",
    )

    val unpairedStatus = status.copy(bridge = BridgeStatusDto(configured = false), bluetoothAvailable = false)

    val settings = ServerSettingsDto(latitude = 52.5, longitude = 13.4, valvePollMinutes = 15, eventRetentionDays = 30)

    val routine = RoutineDto(
        id = "r1", name = "Hall light",
        triggers = listOf(MotionTrigger("motion-1")),
        conditions = listOf(LightLevelCondition("level-1", Comparison.BELOW, 50.0)),
        actions = listOf(LightAction(TargetType.GROUP, "room-1", LightCommandDto(on = true, brightness = 80.0))),
        cooldownSeconds = 30, lastRunAt = "2026-12-05T10:15:31Z", lastResult = "ok",
    )

    val events = listOf(
        EventDto(1, "2026-12-05T10:15:30Z", EventSource.HUE, "motion", "motion-1", "Hall sensor", "true"),
        EventDto(2, "2026-12-05T10:15:31Z", EventSource.ROUTINE, "routine_run", "r1", "Hall light", message = "ok"),
        EventDto(3, "2026-12-05T10:16:00Z", EventSource.SYSTEM, "custom_type"),
    )

    private const val HOUR_MILLIS = 3_600_000L

    val lightHistory = LightHistoryReportDto(
        from = 0,
        to = 3 * HOUR_MILLIS,
        resolution = HistoryResolution.HOUR,
        bucketStarts = listOf(0, HOUR_MILLIS, 2 * HOUR_MILLIS),
        lights = listOf(
            LightHistoryDto("l1", "Desk lamp", 90 * 60_000L, 2, listOf(HOUR_MILLIS, 30 * 60_000L, 0)),
            LightHistoryDto("l2", "Hall light", 0, 0, listOf(0, 0, 0)),
        ),
    )

    val sensorHistory = SensorHistoryReportDto(
        from = 0,
        to = 3 * HOUR_MILLIS,
        resolution = HistoryResolution.HOUR,
        bucketStarts = listOf(0, HOUR_MILLIS, 2 * HOUR_MILLIS),
        sensors = listOf(
            SensorHistoryDto(CONTACT_ADDRESS, "Window", SensorKind.CONTACT, listOf(null, null, null), listOf(null, null, null), listOf(60_000L, 0, 120_000L), 3),
            SensorHistoryDto(CLIMATE_ADDRESS, "Living climate", SensorKind.CLIMATE, listOf(20.0, null, 22.0), listOf(null, null, null), listOf(0, 0, 0), 0),
        ),
    )

    val valveHistory = ValveHistoryReportDto(
        from = 0,
        to = 3 * HOUR_MILLIS,
        resolution = HistoryResolution.HOUR,
        bucketStarts = listOf(0, HOUR_MILLIS, 2 * HOUR_MILLIS),
        valves = listOf(
            ValveHistoryDto("AA:BB:CC:DD:EE:FF", "Bathroom", 42.5, 80, 12, listOf(20.0, null, 65.0)),
            ValveHistoryDto("11:22:33:44:55:66", "Office", null, null, 0, listOf(null, null, null)),
        ),
    )
}
