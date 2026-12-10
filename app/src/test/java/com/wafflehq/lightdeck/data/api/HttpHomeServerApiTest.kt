package com.wafflehq.lightdeck.data.api

import com.wafflehq.homeserver.shared.model.HistoryResolution
import com.wafflehq.homeserver.shared.model.LightHistoryReportDto
import com.wafflehq.homeserver.shared.model.ValveHistoryReportDto
import com.wafflehq.lightdeck.data.connection.ServerConnection
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.homeserver.shared.util.ApiJson
import com.wafflehq.lightdeck.testutil.ServerTestData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.ListSerializer
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class HttpHomeServerApiTest {
    private val server = MockWebServer()
    private val client = OkHttpClient()
    private lateinit var api: HttpHomeServerApi
    private val token = "t".repeat(32)

    @Before
    fun setUp() {
        server.start()
        api = HttpHomeServerApi({ ServerConnection(server.url("/"), token) }, client, Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun reply(body: String = "{}", code: Int = 200) {
        server.enqueue(MockResponse.Builder().code(code).body(body).build())
    }

    private fun <T> reply(serializer: kotlinx.serialization.KSerializer<T>, value: T) = reply(ApiJson.encodeToString(serializer, value))

    private fun taken(): RecordedRequest = server.takeRequest()

    private fun RecordedRequest.path() = url.encodedPath + (url.encodedQuery?.let { "?$it" } ?: "")

    private fun RecordedRequest.text() = body?.utf8().orEmpty()

    @Test
    fun `status sends bearer token and decodes response`() = runTest {
        reply(com.wafflehq.homeserver.shared.model.ServerStatusDto.serializer(), ServerTestData.status)

        assertEquals(ServerTestData.status, api.status())

        val request = taken()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/status", request.path())
        assertEquals("Bearer $token", request.headers["Authorization"])
    }

    @Test
    fun `settings endpoints`() = runTest {
        val serializer = com.wafflehq.homeserver.shared.model.ServerSettingsDto.serializer()
        reply(serializer, ServerTestData.settings)
        reply(serializer, ServerTestData.settings)

        assertEquals(ServerTestData.settings, api.settings())
        assertEquals(ServerTestData.settings, api.saveSettings(ServerTestData.settings))

        assertEquals("GET", taken().method)
        val put = taken()
        assertEquals("PUT", put.method)
        assertTrue(put.text().contains("52.5"))
    }

    @Test
    fun `bridge endpoints`() = runTest {
        val bridge = com.wafflehq.homeserver.shared.model.BridgeStatusDto.serializer()
        reply(bridge, ServerTestData.status.bridge)
        reply("""[{"id":"b","host":"192.0.2.10"}]""")
        reply(bridge, ServerTestData.status.bridge)
        reply(bridge, ServerTestData.status.bridge)
        reply(bridge, ServerTestData.status.bridge)

        api.bridge()
        assertEquals("192.0.2.10", api.discoverBridges().single().host)
        api.pairBridge("192.0.2.10")
        api.useAppKey("192.0.2.10", "key")
        api.forgetBridge()

        assertEquals("GET /api/v1/hue/bridge", taken().let { "${it.method} ${it.path()}" })
        assertEquals("POST /api/v1/hue/discover", taken().let { "${it.method} ${it.path()}" })
        assertTrue(taken().let { it.path() == "/api/v1/hue/pair" && it.text().contains("192.0.2.10") })
        assertTrue(taken().let { it.path() == "/api/v1/hue/app-key" && it.text().contains("\"appKey\":\"key\"") })
        assertEquals("DELETE /api/v1/hue/bridge", taken().let { "${it.method} ${it.path()}" })
    }

    @Test
    fun `hue control endpoints`() = runTest {
        reply(com.wafflehq.homeserver.shared.model.HomeSnapshotDto.serializer(), ServerTestData.snapshot)
        repeat(5) { reply() }

        assertEquals(ServerTestData.snapshot, api.snapshot())
        api.setLight("light-1", LightCommandDto(on = true))
        api.setGroup("room-1", LightCommandDto(brightness = 50.0))
        api.recallScene("scene-1")
        api.recallScene("scene-1", 40.0)
        api.updateMotionSensor("motion-1", MotionSensorSettingsDto(enabled = false))

        assertEquals("/api/v1/hue/snapshot", taken().path())
        assertEquals("PUT /api/v1/lights/light-1/state", taken().let { "${it.method} ${it.path()}" })
        assertEquals("PUT /api/v1/groups/room-1/state", taken().let { "${it.method} ${it.path()}" })
        assertEquals("POST /api/v1/scenes/scene-1/recall", taken().let { "${it.method} ${it.path()}" })
        assertEquals("/api/v1/scenes/scene-1/recall?brightness=40.0", taken().path())
        val patch = taken()
        assertEquals("PATCH /api/v1/sensors/motion/motion-1", "${patch.method} ${patch.path()}")
        assertTrue(patch.text().contains("\"enabled\":false"))
    }

    @Test
    fun `valve endpoints encode address`() = runTest {
        val valve = com.wafflehq.homeserver.shared.model.ValveDto.serializer()
        reply(ListSerializer(valve), listOf(ServerTestData.valve))
        reply("""[{"address":"AA","name":null,"rssi":null,"likelyValve":true}]""")
        reply(valve, ServerTestData.valve)
        reply(valve, ServerTestData.valve)
        reply()
        repeat(8) { reply(valve, ServerTestData.valve) }
        val address = ServerTestData.VALVE_ADDRESS

        assertEquals(listOf(ServerTestData.valve), api.valves())
        assertEquals("AA", api.scanValves().single().address)
        api.addValve(address, "Bedroom")
        api.renameValve(address, "Office")
        api.removeValve(address)
        api.refreshValve(address)
        api.setValveTarget(address, 21.5)
        api.startBoost(address, 600)
        api.stopBoost(address)
        api.readOffset(address)
        api.setOffset(address, -1.0)
        api.calibrateValve(address)
        api.setValveStage(address, 3)

        val encoded = "AA:BB:CC:DD:EE:01"
        val expected = listOf(
            "GET /api/v1/valves", "POST /api/v1/valves/scan", "POST /api/v1/valves", "PATCH /api/v1/valves/$encoded",
            "DELETE /api/v1/valves/$encoded", "POST /api/v1/valves/$encoded/refresh", "PUT /api/v1/valves/$encoded/target",
            "POST /api/v1/valves/$encoded/boost", "DELETE /api/v1/valves/$encoded/boost", "GET /api/v1/valves/$encoded/offset",
            "PUT /api/v1/valves/$encoded/offset", "POST /api/v1/valves/$encoded/calibrate",
            "PUT /api/v1/valves/$encoded/stage",
        )
        val requests = expected.map { taken() }
        assertEquals(expected, requests.map { "${it.method} ${it.path()}" })
        assertTrue(requests[6].text().contains("21.5"))
        assertTrue(requests[7].text().contains("600"))
        assertTrue(requests[10].text().contains("-1.0"))
        assertTrue(requests[12].text().contains("\"stage\":3"))
    }

    @Test
    fun `alexa endpoints`() = runTest {
        val state = com.wafflehq.homeserver.shared.alexa.AlexaStateDto(
            com.wafflehq.homeserver.shared.alexa.AlexaConfigDto(enabled = true, bridgeName = "Haus"),
            listening = true,
            port = 80,
            bridgeId = "02AABBFFFECCDDEE",
        )
        val serializer = com.wafflehq.homeserver.shared.alexa.AlexaStateDto.serializer()
        reply(serializer, state)
        reply(serializer, state)

        assertEquals(state, api.alexa())
        assertEquals(state, api.saveAlexa(state.config))

        val get = taken()
        assertEquals("GET /api/v1/alexa", "${get.method} ${get.path()}")
        val put = taken()
        assertEquals("PUT /api/v1/alexa", "${put.method} ${put.path()}")
        assertTrue(put.text().contains("\"bridgeName\":\"Haus\""))
    }

    @Test
    fun `variable endpoints`() = runTest {
        val variables = listOf(com.wafflehq.homeserver.shared.model.VariableDto("v1", "temp", 21.5))
        val serializer = ListSerializer(com.wafflehq.homeserver.shared.model.VariableDto.serializer())
        reply(serializer, variables)
        reply(serializer, variables)

        assertEquals(variables, api.variables())
        assertEquals(variables, api.saveVariables(variables))

        val get = taken()
        assertEquals("GET /api/v1/variables", "${get.method} ${get.path()}")
        val put = taken()
        assertEquals("PUT /api/v1/variables", "${put.method} ${put.path()}")
        assertTrue(put.text().contains("\"name\":\"temp\""))
    }

    @Test
    fun `routine endpoints`() = runTest {
        val routine = com.wafflehq.homeserver.shared.routine.RoutineDto.serializer()
        reply(ListSerializer(routine), listOf(ServerTestData.routine))
        reply(routine, ServerTestData.routine)
        reply(routine, ServerTestData.routine)
        reply(routine, ServerTestData.routine)
        reply()
        reply("""[{"code":"NO_TRIGGER","part":"ROUTINE"}]""")
        reply("""{"routineId":"r1","started":true}""")

        assertEquals(listOf(ServerTestData.routine), api.routines())
        api.routine("r1")
        api.createRoutine(ServerTestData.routine.copy(id = ""))
        api.updateRoutine(ServerTestData.routine)
        api.deleteRoutine("r1")
        assertEquals(1, api.validateRoutine(ServerTestData.routine).size)
        assertTrue(api.runRoutine("r1").started)

        val expected = listOf(
            "GET /api/v1/routines", "GET /api/v1/routines/r1", "POST /api/v1/routines", "PUT /api/v1/routines/r1",
            "DELETE /api/v1/routines/r1", "POST /api/v1/routines/validate", "POST /api/v1/routines/r1/run",
        )
        assertEquals(expected, expected.map { taken().let { r -> "${r.method} ${r.path()}" } })
    }

    @Test
    fun `events query parameters`() = runTest {
        reply("""{"events":[],"nextBefore":null}""")
        reply("""{"events":[],"nextBefore":5}""")

        api.events()
        assertEquals(5L, api.events(before = 10, limit = 20, source = EventSource.VALVE).nextBefore)

        assertEquals("/api/v1/events?limit=50", taken().path())
        assertEquals("/api/v1/events?limit=20&before=10&source=valve", taken().path())
    }

    @Test
    fun `history endpoints send range and resolution`() = runTest {
        reply(ApiJson.encodeToString(LightHistoryReportDto.serializer(), ServerTestData.lightHistory))
        reply(ApiJson.encodeToString(ValveHistoryReportDto.serializer(), ServerTestData.valveHistory))

        assertEquals(ServerTestData.lightHistory, api.lightHistory(1, 2, HistoryResolution.HOUR))
        assertEquals(ServerTestData.valveHistory, api.valveHistory(3, 4, HistoryResolution.DAY))

        assertEquals("/api/v1/history/lights?from=1&to=2&resolution=hour", taken().path())
        assertEquals("/api/v1/history/valves?from=3&to=4&resolution=day", taken().path())
    }

    @Test
    fun `error body maps to server exception`() = runTest {
        reply("""{"code":"validation","message":"bad","details":["a"]}""", 400)

        val error = expectError { api.status() }

        assertEquals("validation", error.code)
        assertEquals(listOf("a"), error.details)
    }

    @Test
    fun `unauthorized without body maps to unauthorized`() = runTest {
        reply("", 401)

        assertEquals("unauthorized", expectError { api.status() }.code)
    }

    @Test
    fun `unknown error without body maps to invalid response`() = runTest {
        reply("<html>", 500)

        assertEquals(ServerException.INVALID_RESPONSE, expectError { api.status() }.code)
    }

    @Test
    fun `undecodable success body maps to invalid response`() = runTest {
        reply("not json")
        reply("""{"version":1}""")

        assertEquals(ServerException.INVALID_RESPONSE, expectError { api.status() }.code)
        assertEquals(ServerException.INVALID_RESPONSE, expectError { api.status() }.code)
    }

    @Test
    fun `missing connection maps to not connected`() = runTest {
        val disconnected = HttpHomeServerApi({ null }, client, Dispatchers.Unconfined)

        assertEquals(ServerException.NOT_CONNECTED, expectError { disconnected.status() }.code)
    }

    @Test
    fun `network failure maps to network`() = runTest {
        val url = server.url("/")
        server.close()
        val offline = HttpHomeServerApi({ ServerConnection(url, token) }, client, Dispatchers.Unconfined)

        assertEquals(ServerException.NETWORK, expectError { offline.status() }.code)
    }

    @Test
    fun `probe uses given connection`() = runTest {
        reply(com.wafflehq.homeserver.shared.model.ServerStatusDto.serializer(), ServerTestData.status)

        assertEquals(ServerTestData.status, HttpServerProbe(client).status(ServerConnection(server.url("/"), token)))
        assertEquals("Bearer $token", taken().headers["Authorization"])
    }

    private suspend fun expectError(block: suspend () -> Unit): ServerException {
        try {
            block()
        } catch (error: ServerException) {
            return error
        }
        fail("expected ServerException")
        throw IllegalStateException()
    }
}
