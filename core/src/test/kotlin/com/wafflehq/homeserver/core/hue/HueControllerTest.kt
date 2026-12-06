package com.wafflehq.homeserver.core.hue

import com.wafflehq.homeserver.core.testutil.FakeHueApi
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class HueControllerTest {
    private val api = FakeHueApi()
    private val controller = HueController(api, { api.resources() })

    private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    @Test
    fun `lights use the effect variant the light supports`() = runTest {
        controller.setLight("light-strip", LightCommandDto(effect = "candle"))
        controller.setLight("light-bulb", LightCommandDto(effect = "candle"))

        assertEquals(json("""{"effects_v2":{"action":{"effect":"candle"}}}"""), api.puts[0].third)
        assertEquals(json("""{"effects":{"effect":"candle"}}"""), api.puts[1].third)
    }

    @Test
    fun `groups and scenes are sent to their resources`() = runTest {
        controller.setGroup("gl-living", LightCommandDto(on = true, effect = "fire"))
        controller.recallScene("scene-read", 50.0, 400)

        assertEquals(Triple("grouped_light", "gl-living", json("""{"on":{"on":true}}""")), api.puts[0])
        assertEquals("scene", api.puts[1].first)
        assertEquals(json("""{"recall":{"action":"active","duration":400,"dimming":{"brightness":50.0}}}"""), api.puts[1].third)
    }

    @Test
    fun `motion sensor settings reach every sub sensor`() = runTest {
        controller.updateMotionSensor(
            "motion-1",
            MotionSensorSettingsDto(enabled = false, sensitivity = 2, temperatureEnabled = true, lightLevelEnabled = false),
        )

        assertEquals(listOf("motion", "temperature", "light_level"), api.puts.map { it.first })
        assertEquals(listOf("motion-1", "temp-1", "ll-1"), api.puts.map { it.second })
    }

    @Test
    fun `only sub sensor updates skip the motion resource`() = runTest {
        controller.updateMotionSensor("motion-1", MotionSensorSettingsDto(temperatureEnabled = false))

        assertEquals(listOf("temperature"), api.puts.map { it.first })
    }

    @Test
    fun `unknown resources and invalid sensitivity are rejected`() = runTest {
        assertFailsWith<HueException.NotFound> { controller.setLight("gl-living", LightCommandDto(on = true)) }
        assertFailsWith<HueException.NotFound> { controller.recallScene("missing") }
        assertFailsWith<IllegalArgumentException> {
            controller.updateMotionSensor("motion-1", MotionSensorSettingsDto(sensitivity = 99))
        }
        assertTrue(api.puts.isEmpty())
    }
}
