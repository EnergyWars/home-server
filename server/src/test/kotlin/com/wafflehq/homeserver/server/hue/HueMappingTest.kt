package com.wafflehq.homeserver.server.hue

import com.wafflehq.homeserver.core.hue.HueSnapshotMapper
import com.wafflehq.homeserver.core.hue.id
import com.wafflehq.homeserver.core.hue.type
import com.wafflehq.homeserver.core.testutil.Fixtures
import com.wafflehq.homeserver.server.events.HomeEvent
import com.wafflehq.homeserver.shared.routine.TargetType
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

class HueEventTranslatorTest {
    private val snapshot = HueSnapshotMapper().map(Fixtures.hueResources(), null)
    private val at = Instant.parse("2026-12-05T12:00:00Z")

    private fun translate(text: String) = HueEventTranslator.translate(json(text), snapshot, at)

    @Test
    fun `sensor updates become events`() {
        assertEquals(
            HomeEvent.MotionChanged("motion-1", "Bewegungsmelder Flur", true, at),
            translate("""{"id":"motion-1","type":"motion","motion":{"motion":true,"motion_report":{"motion":true}}}"""),
        )
        assertEquals(
            HomeEvent.MotionChanged("motion-1", "Bewegungsmelder Flur", false, at),
            translate("""{"id":"motion-1","type":"motion","motion":{"motion":false}}"""),
        )
        assertEquals(
            HomeEvent.LightLevelChanged("ll-1", "Bewegungsmelder Flur", 1.0, at),
            translate("""{"id":"ll-1","type":"light_level","light":{"light_level_report":{"light_level":1}}}"""),
        )
        assertEquals(
            HomeEvent.LightLevelChanged("ll-1", "Bewegungsmelder Flur", 100.0, at),
            translate("""{"id":"ll-1","type":"light_level","light":{"light_level":20001}}"""),
        )
        assertEquals(
            HomeEvent.TemperatureChanged(TemperatureSource.HUE_SENSOR, "temp-1", "Bewegungsmelder Flur", 19.5, at),
            translate("""{"id":"temp-1","type":"temperature","temperature":{"temperature_report":{"temperature":19.5}}}"""),
        )
        assertEquals(
            HomeEvent.TemperatureChanged(TemperatureSource.HUE_SENSOR, "temp-1", "Bewegungsmelder Flur", 18.0, at),
            translate("""{"id":"temp-1","type":"temperature","temperature":{"temperature":18.0}}"""),
        )
        assertEquals(
            HomeEvent.ButtonPressed("btn-1", "Dimmer", "long_press", at),
            translate("""{"id":"btn-1","type":"button","button":{"button_report":{"event":"long_press"}}}"""),
        )
        assertEquals(
            HomeEvent.ButtonPressed("btn-2", "Dimmer", "repeat", at),
            translate("""{"id":"btn-2","type":"button","button":{"last_event":"repeat"}}"""),
        )
    }

    @Test
    fun `light updates become state changes`() {
        assertEquals(
            HomeEvent.LightStateChanged(TargetType.LIGHT, "light-bulb", "Flurlampe", true, at),
            translate("""{"id":"light-bulb","type":"light","on":{"on":true}}"""),
        )
        assertEquals(
            HomeEvent.LightStateChanged(TargetType.GROUP, "gl-hall", "Flur", false, at),
            translate("""{"id":"gl-hall","type":"grouped_light","on":{"on":false}}"""),
        )
    }

    @Test
    fun `irrelevant updates are ignored`() {
        assertNull(translate("""{"type":"light","on":{"on":true}}"""))
        assertNull(translate("""{"id":"light-bulb","type":"light","dimming":{"brightness":3}}"""))
        assertNull(translate("""{"id":"gl-hall","type":"grouped_light"}"""))
        assertNull(translate("""{"id":"motion-1","type":"motion","enabled":false}"""))
        assertNull(translate("""{"id":"ll-1","type":"light_level","enabled":false}"""))
        assertNull(translate("""{"id":"temp-1","type":"temperature","enabled":false}"""))
        assertNull(translate("""{"id":"btn-1","type":"button","button":{}}"""))
        assertNull(translate("""{"id":"x","type":"device_power"}"""))
        assertEquals("", (translate("""{"id":"unknown","type":"motion","motion":{"motion":true}}""") as HomeEvent.MotionChanged).name)
    }
}
