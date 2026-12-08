package com.wafflehq.homeserver.shared

import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.ValveLimits
import com.wafflehq.homeserver.shared.routine.DelayAction
import com.wafflehq.homeserver.shared.routine.MotionTrigger
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.routine.SunEvent
import com.wafflehq.homeserver.shared.routine.SunTrigger
import com.wafflehq.homeserver.shared.routine.Weekday
import com.wafflehq.homeserver.shared.util.ApiJson
import com.wafflehq.homeserver.shared.util.LightLevels
import com.wafflehq.homeserver.shared.util.TimeOfDay
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedModelsTest {

    @Test
    fun `routine json uses type discriminator and round trips`() {
        val routine = RoutineDto(
            id = "r1",
            name = "Abend",
            triggers = listOf(SunTrigger(SunEvent.SUNSET, 15), MotionTrigger("m")),
            actions = listOf(DelayAction(5)),
        )
        val text = ApiJson.encodeToString(RoutineDto.serializer(), routine)
        assertTrue("\"type\":\"sun\"" in text)
        assertTrue("\"type\":\"delay\"" in text)
        assertEquals(routine, ApiJson.decodeFromString(RoutineDto.serializer(), text))
    }

    @Test
    fun `unknown fields are ignored`() {
        val text = """{"name":"x","extra":1,"triggers":[{"type":"motion","sensorId":"a","more":true}]}"""
        val routine = ApiJson.decodeFromString(RoutineDto.serializer(), text)
        assertEquals(listOf(MotionTrigger("a")), routine.triggers)
        assertTrue(routine.enabled)
    }

    @Test
    fun `weekday helpers`() {
        assertEquals(7, Weekday.ALL.size)
        assertEquals(Weekday.MONDAY, Weekday.fromIsoNumber(1))
        assertEquals(Weekday.SUNDAY, Weekday.fromIsoNumber(7))
    }

    @Test
    fun `light level conversion`() {
        assertEquals(0.0, LightLevels.toLux(0))
        assertEquals(1.0, LightLevels.toLux(1))
        assertEquals(100.0, LightLevels.toLux(20001))
        assertEquals(20001, LightLevels.fromLux(100.0))
        assertEquals(0, LightLevels.fromLux(0.0))
    }

    @Test
    fun `time of day parsing and windows`() {
        assertEquals(LocalTime.of(7, 5), TimeOfDay.parse(" 07:05 "))
        assertNull(TimeOfDay.parse("7:05"))
        assertNull(TimeOfDay.parse("24:00"))
        assertEquals("09:03", TimeOfDay.format(LocalTime.of(9, 3)))
        val t = LocalTime.of(23, 0)
        assertTrue(TimeOfDay.isWithin(t, LocalTime.of(22, 0), LocalTime.of(6, 0)))
        assertTrue(TimeOfDay.isWithin(LocalTime.of(5, 0), LocalTime.of(22, 0), LocalTime.of(6, 0)))
        assertFalse(TimeOfDay.isWithin(LocalTime.of(12, 0), LocalTime.of(22, 0), LocalTime.of(6, 0)))
        assertTrue(TimeOfDay.isWithin(LocalTime.of(12, 0), LocalTime.of(8, 0), LocalTime.of(18, 0)))
        assertFalse(TimeOfDay.isWithin(LocalTime.of(18, 0), LocalTime.of(8, 0), LocalTime.of(18, 0)))
        assertTrue(TimeOfDay.isWithin(LocalTime.of(3, 0), LocalTime.of(8, 0), LocalTime.of(8, 0)))
    }

    @Test
    fun `valve limits`() {
        assertEquals(4.0, ValveLimits.clampTarget(1.0))
        assertEquals(30.0, ValveLimits.clampTarget(35.0))
        assertEquals(-12.5, ValveLimits.clampOffset(-20.0))
        assertEquals(-3.8, ValveLimits.offsetFor(0.0, 24.6, 20.8))
        assertEquals(-1.0, ValveLimits.offsetFor(-2.0, 20.0, 21.0))
        assertTrue(ValveLimits.isOffsetAllowed(12.5))
        assertFalse(ValveLimits.isOffsetAllowed(12.6))
    }

    @Test
    fun `light command emptiness`() {
        assertTrue(LightCommandDto().isEmpty)
        assertTrue(LightCommandDto(transitionMs = 100).isEmpty)
        assertFalse(LightCommandDto(alert = "breathe").isEmpty)
    }

    @Test
    fun `api routes`() {
        assertEquals("/api/v1/lights/a/state", ApiRoutes.lightState("a"))
        assertEquals("/api/v1/groups/a/state", ApiRoutes.groupState("a"))
        assertEquals("/api/v1/scenes/a/recall", ApiRoutes.sceneRecall("a"))
        assertEquals("/api/v1/sensors/motion/a", ApiRoutes.motionSensor("a"))
        assertEquals("/api/v1/lights/a", ApiRoutes.light("a"))
        assertEquals("/api/v1/valves/v", ApiRoutes.valve("v"))
        assertEquals("/api/v1/valves/v/refresh", ApiRoutes.valveRefresh("v"))
        assertEquals("/api/v1/valves/v/target", ApiRoutes.valveTarget("v"))
        assertEquals("/api/v1/valves/v/boost", ApiRoutes.valveBoost("v"))
        assertEquals("/api/v1/valves/v/position", ApiRoutes.valvePosition("v"))
        assertEquals("/api/v1/valves/v/stage", ApiRoutes.valveStage("v"))
        assertEquals("/api/v1/valves/v/lock", ApiRoutes.valveLock("v"))
        assertEquals("/api/v1/valves/v/calibrate", ApiRoutes.valveCalibrate("v"))
        assertEquals("/api/v1/valves/v/offset", ApiRoutes.valveOffset("v"))
        assertEquals("/api/v1/routines/r", ApiRoutes.routine("r"))
        assertEquals("/api/v1/routines/r/run", ApiRoutes.routineRun("r"))
    }
}
