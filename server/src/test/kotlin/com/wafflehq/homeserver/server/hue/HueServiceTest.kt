package com.wafflehq.homeserver.server.hue

import com.wafflehq.homeserver.core.hue.HueDiscoveryClient
import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.homeserver.core.hue.HuePairingClient
import com.wafflehq.homeserver.core.hue.HueStreamEvent
import com.wafflehq.homeserver.server.events.EventBus
import com.wafflehq.homeserver.server.events.HomeEvent
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.server.persistence.StoredBridge
import com.wafflehq.homeserver.core.testutil.FakeHueApi
import com.wafflehq.homeserver.core.testutil.HueTestServer
import com.wafflehq.homeserver.server.testutil.MutableTime
import com.wafflehq.homeserver.core.testutil.hueUpdate
import com.wafflehq.homeserver.server.testutil.migratedDatabase
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class HueServiceTest {
    private val settings = SettingsRepository(migratedDatabase())
    private val bus = EventBus()
    private val time = MutableTime(Instant.parse("2026-12-05T12:00:00Z"))
    private val api = FakeHueApi()
    private val server = HueTestServer()
    private val discoveryServer = mockwebserver3.MockWebServer().apply { start() }
    private var factoryCalls = 0
    private var observedPin: ((String) -> Unit)? = null

    private fun service(timing: HueTiming = HueTiming(1_000, 4_000, 100_000)) = HueService(
        settings = settings,
        apiFactory = HueApiFactory { _, onPin ->
            factoryCalls++
            observedPin = onPin
            api
        },
        pairing = HuePairingClient(server.factory, portOverride = server.server.port),
        discovery = HueDiscoveryClient(OkHttpClient(), discoveryServer.url("/discover")),
        bus = bus,
        time = time,
        timing = timing,
    )

    private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    private suspend fun configure() = settings.saveBridge(StoredBridge("10.0.0.2", "key", null, null, "id", "Bridge"))

    private fun TestScope.collectEvents(): MutableList<HomeEvent> {
        val events = mutableListOf<HomeEvent>()
        backgroundScope.launch { bus.events.collect { events += it } }
        runCurrent()
        return events
    }

    @Test
    fun `unconfigured service reports status and rejects commands`() = runTest {
        val hue = service()
        hue.start(backgroundScope)
        assertFalse(hue.status().configured)
        assertEquals(0, factoryCalls)
        assertFailsWith<HueException.NotConfigured> { hue.setLight("x", LightCommandDto(on = true)) }
        assertFailsWith<HueException.NotConfigured> { hue.refresh() }
        assertEquals(emptyList(), hue.snapshot().lights)
        server.close()
    }

    @Test
    fun `connects loads resources and applies stream updates`() = runTest {
        configure()
        val events = collectEvents()
        val hue = service()
        hue.start(backgroundScope)
        runCurrent()
        assertTrue(hue.status().connected)
        assertEquals(2, hue.snapshot().lights.size)
        api.stream.send(HueStreamEvent.Connected)
        runCurrent()
        assertTrue(hue.status().eventStreamConnected)

        api.stream.send(hueUpdate(json("""{"id":"motion-1","type":"motion","motion":{"motion":true,"motion_report":{"motion":true,"changed":"x"}}}""")))
        runCurrent()
        assertEquals(true, hue.snapshot().motionSensors.single().motion)
        assertEquals(2, hue.snapshot().motionSensors.single().sensitivity)
        assertTrue(events.any { it is HomeEvent.BridgeConnectionChanged && it.connected })
        assertTrue(events.any { it is HomeEvent.MotionChanged && it.motion && it.name == "Bewegungsmelder Flur" })

        api.stream.send(HueStreamEvent.Changes("add", listOf(json("""{"id":"scene-new","type":"scene","metadata":{"name":"Neu"}}"""))))
        api.stream.send(HueStreamEvent.Changes("delete", listOf(json("""{"id":"scene-relax","type":"scene"}"""))))
        api.stream.send(HueStreamEvent.Changes("update", listOf(json("""{"type":"light"}"""), json("""{"id":"new-res","type":"light","on":{"on":true}}"""))))
        runCurrent()
        assertEquals(setOf("Lesen", "Neu"), hue.snapshot().scenes.map { it.name }.toSet())
        assertEquals(3, hue.snapshot().lights.size)
        server.close()
    }

    @Test
    fun `stream loss reconnects with backoff and periodic refresh runs`() = runTest {
        configure()
        val events = collectEvents()
        val hue = service(HueTiming(1_000, 2_000, 500))
        hue.start(backgroundScope)
        runCurrent()
        assertEquals(1, api.fetchCount)
        advanceTimeBy(600)
        assertEquals(2, api.fetchCount)
        api.resourceError = HueException.Unreachable()
        api.stream.close()
        runCurrent()
        assertFalse(hue.status().connected)
        assertEquals("Bridge unreachable", hue.status().lastError)
        assertTrue(events.any { it is HomeEvent.BridgeConnectionChanged && !it.connected })
        advanceTimeBy(1_100)
        advanceTimeBy(2_100)
        assertTrue(api.fetchCount >= 4)
        hue.stop()
        assertFalse(hue.status().eventStreamConnected)
        server.close()
    }

    @Test
    fun `failing event stream marks disconnected`() = runTest {
        configure()
        api.streamFails = true
        val hue = service()
        hue.start(backgroundScope)
        runCurrent()
        assertFalse(hue.status().connected)
        hue.stop()
        server.close()
    }

    @Test
    fun `commands are encoded per resource`() = runTest {
        configure()
        val hue = service()
        hue.start(backgroundScope)
        runCurrent()
        hue.setLight("light-strip", LightCommandDto(effect = "fire"))
        hue.setLight("light-bulb", LightCommandDto(effect = "candle"))
        hue.setGroup("gl-hall", LightCommandDto(on = true))
        hue.recallScene("scene-read", 50.0, 100)
        assertEquals(
            listOf("light/light-strip", "light/light-bulb", "grouped_light/gl-hall", "scene/scene-read"),
            api.puts.map { "${it.first}/${it.second}" },
        )
        assertTrue("effects_v2" in api.puts[0].third)
        assertTrue("effects" in api.puts[1].third)
        assertFailsWith<HueException.NotFound> { hue.setLight("gl-hall", LightCommandDto(on = true)) }
        assertFailsWith<HueException.NotFound> { hue.setGroup("nope", LightCommandDto(on = true)) }
        assertFailsWith<HueException.NotFound> { hue.recallScene("nope") }
        assertEquals(2, hue.refresh().lights.size)
        server.close()
    }

    @Test
    fun `motion sensor settings touch all services`() = runTest {
        configure()
        val hue = service()
        hue.start(backgroundScope)
        runCurrent()
        hue.updateMotionSensor(
            "motion-1",
            MotionSensorSettingsDto(enabled = false, sensitivity = 3, temperatureEnabled = false, lightLevelEnabled = true),
        )
        assertEquals(listOf("motion", "temperature", "light_level"), api.puts.map { it.first })
        api.puts.clear()
        hue.updateMotionSensor("motion-1", MotionSensorSettingsDto())
        assertEquals(emptyList(), api.puts)
        assertFailsWith<IllegalArgumentException> { hue.updateMotionSensor("motion-1", MotionSensorSettingsDto(sensitivity = 9)) }
        assertFailsWith<HueException.NotFound> { hue.updateMotionSensor("temp-1", MotionSensorSettingsDto(enabled = true)) }
        server.close()
    }

    @Test
    fun `pin observed on first connect is persisted once`() = runTest {
        configure()
        val hue = service()
        hue.start(backgroundScope)
        runCurrent()
        observedPin?.invoke("sha256/abc")
        runCurrent()
        assertEquals("sha256/abc", settings.bridge()?.pin)
        observedPin?.invoke("sha256/other")
        runCurrent()
        assertEquals("sha256/abc", settings.bridge()?.pin)
        server.close()
    }

    @Test
    fun `pairing stores credentials and restarts`() = runTest {
        val hue = service()
        hue.start(backgroundScope)
        server.respond(body = """{"name":"Bridge","bridgeid":"ABC"}""")
        server.respond(body = """[{"success":{"username":"user","clientkey":"ck"}}]""")
        val status = hue.pair("localhost")
        assertTrue(status.configured)
        assertEquals("abc", status.bridgeId)
        assertEquals("user", settings.bridge()?.appKey)
        assertEquals(1, factoryCalls)

        server.respond(body = """{"name":"Bridge","bridgeid":"ABC"}""")
        server.respond(body = "{}")
        hue.useAppKey("localhost", " key2 ")
        assertEquals("key2", settings.bridge()?.appKey)

        assertFailsWith<IllegalArgumentException> { hue.pair("bad host!") }
        assertFailsWith<IllegalArgumentException> { hue.useAppKey("bad host!", "k") }
        assertFailsWith<IllegalArgumentException> { hue.useAppKey("localhost", " ") }

        hue.forget()
        assertNull(settings.bridge())
        assertFalse(hue.status().configured)
        server.close()
    }

    @Test
    fun `discovery delegates to client`() = runTest {
        val hue = service()
        discoveryServer.enqueue(mockwebserver3.MockResponse.Builder().body("""[{"id":"A","internalipaddress":"10.0.0.9"}]""").build())
        assertEquals("10.0.0.9", hue.discover().single().host)
        discoveryServer.close()
        server.close()
    }
}
