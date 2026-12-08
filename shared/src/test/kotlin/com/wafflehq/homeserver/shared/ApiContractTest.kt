package com.wafflehq.homeserver.shared

import com.wafflehq.homeserver.shared.model.ValveStageRequest
import com.wafflehq.homeserver.shared.model.AddValveRequest
import com.wafflehq.homeserver.shared.model.BridgeAppKeyRequest
import com.wafflehq.homeserver.shared.model.BridgePairRequest
import com.wafflehq.homeserver.shared.model.BridgeStatusDto
import com.wafflehq.homeserver.shared.model.ButtonDto
import com.wafflehq.homeserver.shared.model.DeviceDto
import com.wafflehq.homeserver.shared.model.DeviceKind
import com.wafflehq.homeserver.shared.model.DiscoveredBridgeDto
import com.wafflehq.homeserver.shared.model.ErrorDto
import com.wafflehq.homeserver.shared.model.EventDto
import com.wafflehq.homeserver.shared.model.EventPageDto
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.homeserver.shared.model.GroupDto
import com.wafflehq.homeserver.shared.model.GroupKind
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCapabilities
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.LightDto
import com.wafflehq.homeserver.shared.model.MotionSensorDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.homeserver.shared.model.PowerUpDto
import com.wafflehq.homeserver.shared.model.RenameValveRequest
import com.wafflehq.homeserver.shared.model.SceneDto
import com.wafflehq.homeserver.shared.model.ServerSettingsDto
import com.wafflehq.homeserver.shared.model.ServerStatusDto
import com.wafflehq.homeserver.shared.model.ValveBoostRequest
import com.wafflehq.homeserver.shared.model.ValveCandidateDto
import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.homeserver.shared.model.ValveIssue
import com.wafflehq.homeserver.shared.model.ValveLockRequest
import com.wafflehq.homeserver.shared.model.ValveOffsetRequest
import com.wafflehq.homeserver.shared.model.ValvePositionRequest
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.shared.model.ValveTargetRequest
import com.wafflehq.homeserver.shared.model.XyColor
import com.wafflehq.homeserver.shared.routine.RoutineRunDto
import com.wafflehq.homeserver.shared.util.ApiJson
import kotlinx.serialization.KSerializer
import kotlin.test.Test
import kotlin.test.assertEquals

class ApiContractTest {

    private fun <T> roundTrip(serializer: KSerializer<T>, value: T) {
        val text = ApiJson.encodeToString(serializer, value)
        assertEquals(value, ApiJson.decodeFromString(serializer, text))
    }

    private val xy = XyColor(0.3, 0.4)

    @Test
    fun `hue models round trip`() {
        val light = LightDto(
            id = "l", deviceId = "d", name = "Lampe", on = true, archetype = "hue_lightstrip", productName = "Hue",
            brightness = 50.0, mirek = 300, xy = xy, gradient = listOf(xy, xy), gradientMode = "interpolated_palette",
            effect = "candle", timedEffect = "sunrise", dynamicsSpeed = 0.5,
            powerUp = PowerUpDto("custom", true, 100.0, 366, xy), reachable = true,
            capabilities = LightCapabilities(
                true, 0.2, true, 153, 500, true, "C", 5, listOf("interpolated_palette"), listOf("candle"),
                listOf("sunrise"), listOf("breathe"), listOf("on_off"), true, true,
            ),
        )
        val snapshot = HomeSnapshotDto(
            devices = listOf(
                DeviceDto("d", "Lampe", DeviceKind.LIGHT, "Hue", "LCX", "Signify", "1.0", "classic", listOf("light"), 80, "normal", true),
            ),
            lights = listOf(light),
            groups = listOf(GroupDto("g", "r", "Wohnzimmer", GroupKind.ROOM, true, 40.0, listOf("l"))),
            scenes = listOf(SceneDto("s", "Lesen", "r", false, 0.6)),
            motionSensors = listOf(
                MotionSensorDto(
                    "m", "d2", "Flur", true, true, true, "2026-01-01T00:00:00Z", 2, 4, "t", 21.5, true, "ll",
                    20001, 100.0, true, 90, "normal", true, "Hue motion sensor",
                ),
            ),
            buttons = listOf(ButtonDto("b", "d3", "Taste", 1, "short_release", "2026-01-01T00:00:00Z")),
            fetchedAt = "2026-01-01T00:00:00Z",
        )
        roundTrip(HomeSnapshotDto.serializer(), snapshot)
        roundTrip(
            LightCommandDto.serializer(),
            LightCommandDto(
                true, 10.0, 5.0, 300, xy, listOf(xy), "fire", "sunset", 60_000, "breathe", "on_off", 1000, 0.3, 400,
                PowerUpDto("safety"),
            ),
        )
        roundTrip(MotionSensorSettingsDto.serializer(), MotionSensorSettingsDto(true, 3, false, true))
        roundTrip(BridgeStatusDto.serializer(), BridgeStatusDto(true, "h", "id", "Bridge", true, true, "err"))
        roundTrip(DiscoveredBridgeDto.serializer(), DiscoveredBridgeDto("id", "h"))
        roundTrip(BridgePairRequest.serializer(), BridgePairRequest("h"))
        roundTrip(BridgeAppKeyRequest.serializer(), BridgeAppKeyRequest("h", "k"))
    }

    @Test
    fun `valve and server models round trip`() {
        val status = ValveStatusDto(20.5, 21.0, 30, true, setOf(ValveIssue.BATTERY_LOW))
        roundTrip(ValveDto.serializer(), ValveDto("AA", "Bad", status, -1.5, 80, "now", "err"))
        roundTrip(ValveCandidateDto.serializer(), ValveCandidateDto("AA", "TRV", -60, true))
        roundTrip(AddValveRequest.serializer(), AddValveRequest("AA", "Bad"))
        roundTrip(RenameValveRequest.serializer(), RenameValveRequest("Bad"))
        roundTrip(ValveTargetRequest.serializer(), ValveTargetRequest(21.5))
        roundTrip(ValveBoostRequest.serializer(), ValveBoostRequest())
        roundTrip(ValvePositionRequest.serializer(), ValvePositionRequest(40))
        roundTrip(ValveStageRequest.serializer(), ValveStageRequest(3))
        roundTrip(ValveLockRequest.serializer(), ValveLockRequest(true))
        roundTrip(ValveOffsetRequest.serializer(), ValveOffsetRequest(-2.0))
        roundTrip(
            EventPageDto.serializer(),
            EventPageDto(listOf(EventDto(1, "now", EventSource.HUE, "motion", "m", "Flur", "true", "msg")), 1),
        )
        roundTrip(
            ServerStatusDto.serializer(),
            ServerStatusDto("1", "a", "b", BridgeStatusDto(false), true, 1, 2, true, "07:00", "17:00"),
        )
        roundTrip(ServerSettingsDto.serializer(), ServerSettingsDto(52.5, 13.4, 10, 14))
        roundTrip(ErrorDto.serializer(), ErrorDto("x", "y", listOf("z")))
        roundTrip(RoutineRunDto.serializer(), RoutineRunDto("r", false, "cooldown"))
    }
}
