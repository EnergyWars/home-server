package com.wafflehq.lightdeck.data.hue

import com.wafflehq.homeserver.core.hue.HueSnapshotMapper
import com.wafflehq.homeserver.shared.model.ButtonDto
import com.wafflehq.homeserver.shared.model.DeviceDto
import com.wafflehq.homeserver.shared.model.DeviceKind
import com.wafflehq.homeserver.shared.model.GroupDto
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.MotionSensorDto
import com.wafflehq.lightdeck.domain.model.GroupKind
import com.wafflehq.lightdeck.domain.model.LightColor
import com.wafflehq.lightdeck.domain.model.LightEffect
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import com.wafflehq.homeserver.shared.model.GroupKind as DtoGroupKind

class DomainSnapshotMapperTest {

    private val body = checkNotNull(javaClass.getResource("/hue/lightdeck-resources.json")).readText()
    private val resources = Json.parseToJsonElement(body).jsonObject.getValue("data").jsonArray.map { it.jsonObject }
    private val dto = HueSnapshotMapper().map(resources, null)
    private val snapshot = DomainSnapshotMapper().map(dto)

    @Test
    fun `home grouped light comes from the bridge home`() {
        assertEquals("gl-home", snapshot.homeGroupedLightId)
        assertSame(dto, snapshot.details)
    }

    @Test
    fun `rooms and zones are mapped sorted and groups without grouped light are skipped`() {
        assertEquals(listOf("Arbeitszimmer", "Schreibtischlampe", "Zimmerdecke"), snapshot.groups.map { it.name })

        val room = snapshot.group("room-office")!!
        assertEquals(GroupKind.ROOM, room.kind)
        assertEquals(listOf("light-3"), room.lightIds)
        assertEquals(75.5f, room.brightness)
        assertTrue(room.isOn)
        assertNull(room.color)

        val ceiling = snapshot.group("zone-ceiling")!!
        assertEquals(GroupKind.ZONE, ceiling.kind)
        assertEquals("gl-ceiling", ceiling.groupedLightId)
        assertFalse(ceiling.isOn)
        assertEquals(69.92f, ceiling.brightness, 0.01f)
        assertEquals(LightColor.Temperature(370), ceiling.color)

        assertEquals(75.5f, snapshot.group("zone-desk")!!.brightness)
    }

    @Test
    fun `lights take their names from the device and expose capabilities`() {
        assertEquals(listOf("", "Lampe Bettseite", "Lampe Mitte", "Schreibtischlampe"), snapshot.lights.map { it.name })

        val middle = snapshot.light("light-1")!!
        assertEquals(LightColor.Temperature(370), middle.color)
        assertEquals(153..500, middle.capabilities.mirekRange)
        assertTrue(middle.capabilities.supportsColor)
        assertEquals(listOf(LightEffect.NONE, LightEffect.CANDLE, LightEffect.FIRE), middle.capabilities.effects)
        assertEquals(79.84f, middle.brightness)

        val colored = snapshot.light("light-2")!!
        assertEquals(LightColor.Xy(0.6, 0.3), colored.color)
        assertEquals(153..454, colored.capabilities.mirekRange)

        val desk = snapshot.light("light-3")!!
        assertTrue(desk.isOn)
        assertNull(desk.color)
        assertEquals(LightEffect.CANDLE, desk.effect)
        assertTrue(desk.capabilities.dimmable)
        assertFalse(desk.capabilities.supportsTemperature)

        val plain = snapshot.light("light-4")!!
        assertFalse(plain.capabilities.dimmable)
        assertEquals(100f, plain.brightness)
    }

    @Test
    fun `scenes keep group status and preview`() {
        assertEquals(listOf("Arctic", "Leer", "Relax"), snapshot.scenes.map { it.name })
        val relax = snapshot.scenes.first { it.name == "Relax" }
        assertTrue(relax.isActive)
        assertEquals(LightColor.Temperature(447), relax.previewColor)
        assertEquals(56f, relax.previewBrightness)
        assertEquals("zone-ceiling", relax.groupId)

        val arctic = snapshot.scenes.first { it.name == "Arctic" }
        assertFalse(arctic.isActive)
        assertEquals(LightColor.Xy(0.2, 0.3), arctic.previewColor)

        val empty = snapshot.scenes.first { it.name == "Leer" }
        assertFalse(empty.isActive)
        assertNull(empty.previewColor)
    }

    @Test
    fun `sensors and batteries are mapped from reports`() {
        val motion = snapshot.motionSensors.single()
        assertEquals("Bewegungsmelder", motion.name)
        assertEquals("dev-motion", motion.deviceId)
        assertTrue(motion.enabled)
        assertEquals(true, motion.motionDetected)

        assertEquals(20.19, snapshot.temperatures.single().celsius!!, 0.001)
        assertEquals(100, snapshot.lightLevels.single().lux)

        assertEquals(listOf("Bewegungsmelder", "Button A"), snapshot.batteries.map { it.name })
        assertFalse(snapshot.batteries[0].low)
        assertTrue(snapshot.batteries[1].low)
        assertEquals(8, snapshot.batteries[1].percent)
    }

    @Test
    fun `home falls back to a grouped light owned by the bridge home`() {
        val home = GroupDto(id = "gl", ownerId = "x", name = "Home", kind = DtoGroupKind.HOME, on = true)
        assertEquals("gl", DomainSnapshotMapper().map(HomeSnapshotDto(groups = listOf(home))).homeGroupedLightId)
        assertNull(DomainSnapshotMapper().map(HomeSnapshotDto()).homeGroupedLightId)
    }

    @Test
    fun `group without member lights uses full brightness`() {
        val zone = GroupDto(id = "gl", ownerId = "z", name = "Leer", kind = DtoGroupKind.ZONE, on = false)
        val group = DomainSnapshotMapper().map(HomeSnapshotDto(groups = listOf(zone))).groups.single()
        assertEquals(100f, group.brightness)
        assertTrue(group.lightIds.isEmpty())
    }

    @Test
    fun `button and motion timestamps are mapped to epoch milliseconds`() {
        assertEquals(java.time.Instant.parse("2026-11-08T12:01:00.000Z").toEpochMilli(), snapshot.lastButtonPressAt)
        assertEquals(java.time.Instant.parse("2026-11-08T12:00:45.801Z").toEpochMilli(), snapshot.lastMotionAt)
    }

    @Test
    fun `snapshots without buttons or motion have no activity timestamps`() {
        val empty = DomainSnapshotMapper().map(HomeSnapshotDto())
        assertNull(empty.lastButtonPressAt)
        assertNull(empty.lastMotionAt)
    }

    @Test
    fun `invalid timestamps and missing device ids are tolerated`() {
        val snapshot = DomainSnapshotMapper().map(
            HomeSnapshotDto(
                devices = listOf(DeviceDto(id = "d", name = "Taster", kind = DeviceKind.BUTTON, batteryPercent = 50, batteryState = "normal")),
                buttons = listOf(ButtonDto(id = "b", deviceId = "d", name = "Taster", lastEventAt = "kaputt")),
                motionSensors = listOf(MotionSensorDto(id = "m", deviceId = null, name = " Flur ", enabled = false)),
            ),
        )
        assertNull(snapshot.lastButtonPressAt)
        assertEquals("", snapshot.motionSensors.single().deviceId)
        assertEquals("Flur", snapshot.motionSensors.single().name)
        assertFalse(snapshot.batteries.single().low)
        assertTrue(snapshot.temperatures.isEmpty())
    }
}
