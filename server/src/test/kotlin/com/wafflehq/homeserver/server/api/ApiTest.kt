package com.wafflehq.homeserver.server.api

import com.wafflehq.homeserver.server.ServerComponents
import com.wafflehq.homeserver.server.alexa.AlexaService
import com.wafflehq.homeserver.server.alexa.HomeAlexaBackend
import com.wafflehq.homeserver.server.persistence.AlexaRepository
import com.wafflehq.homeserver.server.events.EventBus
import com.wafflehq.homeserver.server.events.EventRecorder
import com.wafflehq.homeserver.server.events.HomeEvent
import com.wafflehq.homeserver.server.hue.HueApiFactory
import com.wafflehq.homeserver.core.hue.HueDiscoveryClient
import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.homeserver.core.hue.HuePairingClient
import com.wafflehq.homeserver.server.hue.HueService
import com.wafflehq.homeserver.core.testutil.HueTestServer
import com.wafflehq.homeserver.server.history.HistoryService
import com.wafflehq.homeserver.server.persistence.EventRepository
import com.wafflehq.homeserver.server.heating.HeatingLockService
import com.wafflehq.homeserver.server.persistence.HeatingLockRepository
import com.wafflehq.homeserver.server.persistence.SensorHistoryRepository
import com.wafflehq.homeserver.server.persistence.SensorRepository
import com.wafflehq.homeserver.server.sensor.ExternalTemperatureFeeder
import com.wafflehq.homeserver.server.sensor.SensorService
import com.wafflehq.homeserver.core.testutil.SensorAdverts
import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.model.HeatingLockStatusDto
import com.wafflehq.homeserver.shared.model.SensorCandidateDto
import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorHistoryReportDto
import com.wafflehq.homeserver.shared.routine.ContactCondition
import com.wafflehq.homeserver.server.persistence.LightHistoryRepository
import com.wafflehq.homeserver.server.persistence.ValveHistoryRepository
import com.wafflehq.homeserver.server.persistence.RoutineRepository
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.server.persistence.StoredBridge
import com.wafflehq.homeserver.server.persistence.ValveRepository
import com.wafflehq.homeserver.server.routine.ConditionEvaluator
import com.wafflehq.homeserver.server.routine.HomeActionExecutor
import com.wafflehq.homeserver.server.routine.LiveHomeState
import com.wafflehq.homeserver.server.routine.RoutineEngine
import com.wafflehq.homeserver.server.routine.SunSchedule
import com.wafflehq.homeserver.server.startServices
import com.wafflehq.homeserver.server.persistence.VariableRepository
import com.wafflehq.homeserver.server.variables.VariableService
import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.homeserver.shared.routine.TemperatureCondition
import com.wafflehq.homeserver.shared.routine.ValveTargetAction
import com.wafflehq.homeserver.shared.routine.VariableSlots
import com.wafflehq.homeserver.core.testutil.FakeBleRadio
import com.wafflehq.homeserver.core.testutil.FakeHueApi
import com.wafflehq.homeserver.server.testutil.MutableTime
import com.wafflehq.homeserver.server.testutil.migratedDatabase
import com.wafflehq.homeserver.core.valve.ShellyValveClient
import com.wafflehq.homeserver.core.valve.ValveClientTiming
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.server.valve.ValveService
import com.wafflehq.homeserver.shared.ApiRoutes
import com.wafflehq.homeserver.shared.alexa.AlexaStateDto
import com.wafflehq.homeserver.shared.model.BridgeStatusDto
import com.wafflehq.homeserver.shared.model.ErrorCodes
import com.wafflehq.homeserver.shared.model.ErrorDto
import com.wafflehq.homeserver.shared.model.EventDto
import com.wafflehq.homeserver.shared.model.EventPageDto
import com.wafflehq.homeserver.shared.model.HistoryResolution
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightHistoryReportDto
import com.wafflehq.homeserver.shared.model.ValveHistoryReportDto
import com.wafflehq.homeserver.shared.model.ServerStatusDto
import com.wafflehq.homeserver.shared.model.ValveCandidateDto
import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.routine.RoutineIssue
import com.wafflehq.homeserver.shared.routine.RoutineRunDto
import com.wafflehq.homeserver.shared.util.ApiJson
import io.ktor.client.HttpClient
import io.ktor.client.plugins.sse.SSE
import io.ktor.client.plugins.sse.sse
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.OkHttpClient
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val TOKEN = "test-token-0123456789-abcdefgh"
private const val VALVE = "AA:BB:CC:DD:EE:FF"

class ApiTest {
    private val db = migratedDatabase()
    private val time = MutableTime(Instant.parse("2026-12-07T11:00:00Z"))
    private val settings = SettingsRepository(db)
    private val bus = EventBus()
    private val api = FakeHueApi()
    private val radio = FakeBleRadio()
    private val pairingServer = HueTestServer()
    private val discoveryServer = mockwebserver3.MockWebServer().apply { start() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    private val hue = HueService(
        settings, HueApiFactory { _, _ -> api }, HuePairingClient(pairingServer.factory, portOverride = pairingServer.server.port),
        HueDiscoveryClient(OkHttpClient(), discoveryServer.url("/")), bus, time,
    )
    private val valveRepository = ValveRepository(db, time)
    private val sensorRepository = SensorRepository(db, time)
    private val history = HistoryService(
        LightHistoryRepository(db), ValveHistoryRepository(db), valveRepository, settings, time,
        SensorHistoryRepository(db), sensorRepository,
    )
    private val valves = ValveService(
        radio, ShellyValveClient(radio, ValveClientTiming(pollIntervalMs = 1, calibrationSettleMs = 1)), valveRepository, settings, bus, time, history,
        scanDurationMs = 1, batteryScanMs = 1,
    )
    private val routines = RoutineRepository(db, time)
    private val events = EventRepository(db)
    private val sun = SunSchedule(settings)
    private val sensors = SensorService(radio, sensorRepository, bus, time, history, scanDurationMs = 1)
    private val conditions = ConditionEvaluator(LiveHomeState(hue, valves, sensors), sun, time)
    private val heatingLocks = HeatingLockService(HeatingLockRepository(db, time), settings, valves, bus, time, conditions::result)
    private val engine = RoutineEngine(routines, HomeActionExecutor(hue, valves), conditions, sun, bus, time)
    private val components = ServerComponents(
        apiToken = TOKEN,
        version = "test",
        startedAt = time.now(),
        time = time,
        settings = settings,
        routines = routines,
        events = events,
        bus = bus,
        recorder = EventRecorder(bus, events, settings, time),
        hue = hue,
        valves = valves,
        engine = engine,
        sun = sun,
        history = history,
        sensors = sensors,
        heatingLocks = heatingLocks,
        temperatureFeeder = ExternalTemperatureFeeder(valves, sensors, bus, time),
        alexa = AlexaService(AlexaRepository(settings), HomeAlexaBackend(hue, valves), 80),
        variables = VariableService(VariableRepository(settings), routines, heatingLocks, engine),
    )

    @AfterTest
    fun tearDown() {
        scope.cancel()
        pairingServer.close()
        discoveryServer.close()
    }

    private fun withApi(configured: Boolean = true, block: suspend ApplicationTestBuilder.(HttpClient) -> Unit) = testApplication {
        if (configured) settings.saveBridge(StoredBridge("10.0.0.2", "key", null, null, "id", "Bridge"))
        startServices(components, scope)
        application { homeServerModule(components) }
        block(createClient { install(SSE) })
    }

    private suspend fun HttpClient.call(
        method: String,
        path: String,
        body: String? = null,
        token: String? = TOKEN,
    ): HttpResponse {
        val configure: io.ktor.client.request.HttpRequestBuilder.() -> Unit = {
            token?.let { bearerAuth(it) }
            body?.let {
                contentType(ContentType.Application.Json)
                setBody(it)
            }
        }
        return when (method) {
            "GET" -> get(path, configure)
            "POST" -> post(path, configure)
            "PUT" -> put(path, configure)
            "PATCH" -> patch(path, configure)
            else -> delete(path, configure)
        }
    }

    private suspend fun <T> HttpResponse.decode(serializer: KSerializer<T>): T = ApiJson.decodeFromString(serializer, bodyAsText())

    private suspend fun HttpResponse.errorCode(): String = decode(ErrorDto.serializer()).code

    @Test
    fun `alexa configuration is validated stored and reported`() = withApi { client ->
        assertEquals(HttpStatusCode.Unauthorized, client.call("GET", ApiRoutes.ALEXA, token = null).status)
        val initial = client.call("GET", ApiRoutes.ALEXA).decode(AlexaStateDto.serializer())
        assertEquals(false, initial.config.enabled)
        assertEquals(80, initial.port)
        assertEquals(false, initial.listening)

        val device = """{"name":" Lampe ","onActions":[{"type":"LIGHT_ON","targetId":"l1"}]}"""
        val saved = client.call("PUT", ApiRoutes.ALEXA, """{"enabled":true,"bridgeName":"Haus","devices":[$device]}""")
            .decode(AlexaStateDto.serializer())
        assertEquals(listOf(1), saved.config.devices.map { it.id })
        assertEquals("Lampe", saved.config.devices.single().name)
        assertEquals(saved, client.call("GET", ApiRoutes.ALEXA).decode(AlexaStateDto.serializer()))

        val invalid = client.call("PUT", ApiRoutes.ALEXA, """{"enabled":true,"devices":[{"name":"","onActions":[]}]}""")
        assertEquals(HttpStatusCode.UnprocessableEntity, invalid.status)
        assertEquals(ErrorCodes.VALIDATION, invalid.errorCode())
        assertEquals(saved, client.call("GET", ApiRoutes.ALEXA).decode(AlexaStateDto.serializer()))
    }

    @Test
    fun `sensors heating locks and external temperature are managed over the api`() = withApi { client ->
        radio.advertisements = listOf(SensorAdverts.climate(19.5, 45), SensorAdverts.contact(open = false))
        val candidates = client.call("POST", ApiRoutes.SENSOR_SCAN).decode(ListSerializer(SensorCandidateDto.serializer()))
        assertEquals(2, candidates.size)
        val add = { address: String, kind: String -> "{\"address\":\"$address\",\"name\":\"S $kind\",\"kind\":\"$kind\"}" }
        assertEquals(
            HttpStatusCode.Created,
            client.call("POST", ApiRoutes.SENSORS, add(SensorAdverts.CONTACT, "CONTACT")).status,
        )
        client.call("POST", ApiRoutes.SENSORS, add(SensorAdverts.CLIMATE, "CLIMATE"))
        sensors.handle(SensorAdverts.contact(open = true))
        sensors.handle(SensorAdverts.climate(19.5, 45))
        assertEquals(2, client.call("GET", ApiRoutes.SENSORS).decode(ListSerializer(SensorDto.serializer())).size)
        assertEquals(
            "Door",
            client.call("PATCH", ApiRoutes.sensor(SensorAdverts.CONTACT), "{\"name\":\"Door\"}").decode(SensorDto.serializer()).name,
        )
        assertEquals("Door", client.call("GET", ApiRoutes.sensor(SensorAdverts.CONTACT)).decode(SensorDto.serializer()).name)
        assertEquals(ErrorCodes.NOT_FOUND, client.call("GET", ApiRoutes.sensor("C0:00:00:00:00:77")).errorCode())

        client.call("POST", ApiRoutes.VALVES, "{\"address\":\"$VALVE\",\"name\":\"Bath\"}")
        val external = client.call("PUT", ApiRoutes.valveExternalSensor(VALVE), "{\"sensorAddress\":\"${SensorAdverts.CLIMATE}\"}")
        assertEquals(SensorAdverts.CLIMATE, external.decode(ValveDto.serializer()).externalSensor)
        assertEquals(19.5, radio.device.externalTemperature)

        val lock = HeatingLockDto(name = "Window", conditions = listOf(ContactCondition(SensorAdverts.CONTACT, true)))
        val body = ApiJson.encodeToString(HeatingLockDto.serializer(), lock)
        val created = client.call("POST", ApiRoutes.HEATING_LOCKS, body).decode(HeatingLockDto.serializer())
        assertEquals(1, client.call("GET", ApiRoutes.HEATING_LOCKS).decode(ListSerializer(HeatingLockDto.serializer())).size)
        assertEquals(1, client.call("GET", ApiRoutes.HEATING_LOCK_STATUS).decode(HeatingLockStatusDto.serializer()).active.size)
        val rejected = client.call("PUT", ApiRoutes.valveTarget(VALVE), "{\"celsius\":22.0}")
        assertEquals(HttpStatusCode.Conflict, rejected.status)
        val error = rejected.decode(ErrorDto.serializer())
        assertEquals(ErrorCodes.HEATING_LOCKED to listOf("Window"), error.code to error.details)
        assertEquals(
            ErrorCodes.VALIDATION,
            client.call("POST", ApiRoutes.HEATING_LOCKS, "{\"name\":\"\"}").errorCode(),
        )
        client.call("PUT", ApiRoutes.heatingLock(created.id), body)
        assertEquals(HttpStatusCode.NotFound, client.call("PUT", ApiRoutes.heatingLock("x"), body).status)
        assertEquals(HttpStatusCode.NoContent, client.call("DELETE", ApiRoutes.heatingLock(created.id)).status)
        assertEquals(HttpStatusCode.NotFound, client.call("DELETE", ApiRoutes.heatingLock(created.id)).status)

        time.advanceSeconds(60)
        val report = client.call("GET", ApiRoutes.HISTORY_SENSORS).decode(SensorHistoryReportDto.serializer())
        assertEquals(2, report.sensors.size)
        assertEquals(2, client.call("GET", ApiRoutes.STATUS).decode(ServerStatusDto.serializer()).sensorCount)
        assertEquals(HttpStatusCode.NoContent, client.call("DELETE", ApiRoutes.sensor(SensorAdverts.CLIMATE)).status)
        assertEquals(null, client.call("GET", ApiRoutes.valve(VALVE)).decode(ValveDto.serializer()).externalSensor)
        assertEquals(null, radio.device.externalTemperature)
    }

    @Test
    fun `health is public but api needs the token`() = withApi { client ->
        assertEquals(HttpStatusCode.OK, client.call("GET", ApiRoutes.HEALTH, token = null).status)
        assertEquals(HttpStatusCode.Unauthorized, client.call("GET", ApiRoutes.STATUS, token = null).status)
        assertEquals(HttpStatusCode.Unauthorized, client.call("GET", ApiRoutes.STATUS, token = "wrong").status)
        val status = client.call("GET", ApiRoutes.STATUS).decode(ServerStatusDto.serializer())
        assertTrue(status.bridge.connected)
        assertTrue(status.bluetoothAvailable)
        assertFalse(status.locationConfigured)
        assertEquals("test", status.version)
    }

    @Test
    fun `settings are validated and enable sun times`() = withApi { client ->
        assertEquals(HttpStatusCode.UnprocessableEntity, client.call("PUT", ApiRoutes.SETTINGS, """{"latitude":95}""").status)
        assertEquals(
            HttpStatusCode.UnprocessableEntity,
            client.call("PUT", ApiRoutes.SETTINGS, """{"latitude":91,"longitude":200,"valvePollMinutes":0,"eventRetentionDays":0}""").status,
        )
        assertEquals(HttpStatusCode.OK, client.call("PUT", ApiRoutes.SETTINGS, """{"latitude":52.5,"longitude":13.4}""").status)
        assertTrue(client.call("GET", ApiRoutes.SETTINGS).bodyAsText().contains("52.5"))
        val status = client.call("GET", ApiRoutes.STATUS).decode(ServerStatusDto.serializer())
        assertTrue(status.locationConfigured)
        assertTrue(status.sunrise != null && status.sunset != null)
        assertEquals(HttpStatusCode.BadRequest, client.call("PUT", ApiRoutes.SETTINGS, "{nope").status)
    }

    @Test
    fun `hue resources and commands`() = withApi { client ->
        val snapshot = client.call("GET", ApiRoutes.SNAPSHOT).decode(HomeSnapshotDto.serializer())
        assertEquals(2, snapshot.lights.size)
        assertTrue(client.call("GET", ApiRoutes.DEVICES).bodyAsText().contains("dev-motion"))
        assertTrue(client.call("GET", ApiRoutes.LIGHTS).bodyAsText().contains("light-strip"))
        assertTrue(client.call("GET", ApiRoutes.light("light-strip")).bodyAsText().contains("gradient"))
        assertEquals(HttpStatusCode.NotFound, client.call("GET", ApiRoutes.light("nope")).status)
        assertTrue(client.call("GET", ApiRoutes.GROUPS).bodyAsText().contains("gl-living"))
        assertTrue(client.call("GET", ApiRoutes.SCENES).bodyAsText().contains("Lesen"))
        assertTrue(client.call("GET", ApiRoutes.MOTION_SENSORS).bodyAsText().contains("motion-1"))
        assertTrue(client.call("GET", ApiRoutes.motionSensor("motion-1")).bodyAsText().contains("temp-1"))
        assertEquals(HttpStatusCode.NotFound, client.call("GET", ApiRoutes.motionSensor("x")).status)
        assertTrue(client.call("GET", ApiRoutes.BUTTONS).bodyAsText().contains("btn-1"))

        assertEquals(HttpStatusCode.NoContent, client.call("PUT", ApiRoutes.lightState("light-strip"), """{"on":true,"brightness":50}""").status)
        assertEquals(HttpStatusCode.NoContent, client.call("PUT", ApiRoutes.groupState("gl-hall"), """{"on":false}""").status)
        assertEquals(HttpStatusCode.NoContent, client.call("POST", ApiRoutes.sceneRecall("scene-read") + "?brightness=40&transitionMs=100").status)
        assertEquals(HttpStatusCode.NoContent, client.call("PATCH", ApiRoutes.motionSensor("motion-1"), """{"sensitivity":3}""").status)
        assertEquals(4, api.puts.size)
        assertEquals(HttpStatusCode.UnprocessableEntity, client.call("PUT", ApiRoutes.lightState("light-strip"), "{}").status)
        assertEquals(HttpStatusCode.BadRequest, client.call("POST", ApiRoutes.sceneRecall("scene-read") + "?brightness=400").status)
        assertEquals(ErrorCodes.NOT_FOUND, client.call("PUT", ApiRoutes.lightState("nope"), """{"on":true}""").errorCode())
        assertEquals(HttpStatusCode.OK, client.call("POST", ApiRoutes.HUE_REFRESH).status)

        api.putError = HueException.Unreachable()
        assertEquals(ErrorCodes.BRIDGE_UNREACHABLE, client.call("PUT", ApiRoutes.groupState("gl-hall"), """{"on":true}""").errorCode())
    }

    @Test
    fun `bridge pairing endpoints`() = withApi(configured = false) { client ->
        assertEquals(ErrorCodes.BRIDGE_NOT_CONFIGURED, client.call("POST", ApiRoutes.HUE_REFRESH).errorCode())
        discoveryServer.enqueue(mockwebserver3.MockResponse.Builder().body("""[{"id":"A","internalipaddress":"10.0.0.9"}]""").build())
        assertTrue(client.call("POST", ApiRoutes.BRIDGE_DISCOVER).bodyAsText().contains("10.0.0.9"))

        pairingServer.respond(body = """{"name":"Bridge","bridgeid":"ABC"}""")
        pairingServer.respond(body = """[{"error":{"type":101,"description":"link"}}]""")
        assertEquals(ErrorCodes.LINK_BUTTON_NOT_PRESSED, client.call("POST", ApiRoutes.BRIDGE_PAIR, """{"host":"localhost"}""").errorCode())

        pairingServer.respond(body = """{"name":"Bridge","bridgeid":"ABC"}""")
        pairingServer.respond(body = """[{"success":{"username":"u"}}]""")
        assertTrue(client.call("POST", ApiRoutes.BRIDGE_PAIR, """{"host":"localhost"}""").decode(BridgeStatusDto.serializer()).configured)

        pairingServer.respond(body = """{"name":"Bridge","bridgeid":"ABC"}""")
        pairingServer.respond(code = 401)
        assertEquals(ErrorCodes.BRIDGE_UNAUTHORIZED, client.call("POST", ApiRoutes.BRIDGE_APP_KEY, """{"host":"localhost","appKey":"k"}""").errorCode())
        pairingServer.respond(body = """{"name":"Bridge","bridgeid":"ABC"}""")
        pairingServer.respond(body = "{}")
        assertEquals(HttpStatusCode.OK, client.call("POST", ApiRoutes.BRIDGE_APP_KEY, """{"host":"localhost","appKey":"k"}""").status)
        assertTrue(client.call("GET", ApiRoutes.BRIDGE).decode(BridgeStatusDto.serializer()).configured)
        assertFalse(client.call("DELETE", ApiRoutes.BRIDGE).decode(BridgeStatusDto.serializer()).configured)
        assertEquals(HttpStatusCode.BadRequest, client.call("POST", ApiRoutes.BRIDGE_PAIR, """{"host":"bad host"}""").status)
    }

    @Test
    fun `history endpoints report light time and valve opening`() = withApi { client ->
        client.call("POST", ApiRoutes.VALVES, """{"address":"$VALVE","name":"Bad"}""")
        time.advanceSeconds(1800)
        val lights = client.call("GET", ApiRoutes.HISTORY_LIGHTS).decode(LightHistoryReportDto.serializer())
        assertEquals(HistoryResolution.HOUR, lights.resolution)
        assertEquals(setOf("light-strip", "light-bulb"), lights.lights.map { it.lightId }.toSet())
        assertEquals(1_800_000L, lights.lights.first { it.lightId == "light-strip" }.onMillis)
        assertEquals(0L, lights.lights.first { it.lightId == "light-bulb" }.onMillis)
        assertEquals("Wohnzimmer Strip", lights.lights.first().name)

        val now = time.now().toEpochMilli()
        val valves = client.call("GET", "${ApiRoutes.HISTORY_VALVES}?from=${now - 3_600_000}&to=$now&resolution=day")
            .decode(ValveHistoryReportDto.serializer())
        assertEquals(HistoryResolution.DAY, valves.resolution)
        assertEquals("Bad", valves.valves.single().name)
        assertEquals(35.0, valves.valves.single().averagePercent)

        assertEquals(HttpStatusCode.BadRequest, client.call("GET", "${ApiRoutes.HISTORY_LIGHTS}?resolution=week").status)
        assertEquals(HttpStatusCode.BadRequest, client.call("GET", "${ApiRoutes.HISTORY_LIGHTS}?from=10&to=5").status)
        assertEquals(HttpStatusCode.BadRequest, client.call("GET", "${ApiRoutes.HISTORY_VALVES}?from=0&to=${200L * 86_400_000}").status)
        assertEquals(HttpStatusCode.Unauthorized, client.call("GET", ApiRoutes.HISTORY_LIGHTS, token = null).status)
    }

    @Test
    fun `valve endpoints`() = withApi { client ->
        assertEquals(
            listOf<ValveCandidateDto>(),
            client.call("POST", ApiRoutes.VALVE_SCAN).decode(ListSerializer(ValveCandidateDto.serializer())),
        )
        val created = client.call("POST", ApiRoutes.VALVES, """{"address":"$VALVE","name":"Bad"}""")
        assertEquals(HttpStatusCode.Created, created.status)
        assertEquals(20.5, created.decode(ValveDto.serializer()).status?.currentCelsius)
        assertEquals("Bad", client.call("GET", ApiRoutes.valve(VALVE)).decode(ValveDto.serializer()).name)
        assertEquals(1, client.call("GET", ApiRoutes.VALVES).decode(ListSerializer(ValveDto.serializer())).size)
        assertEquals("Bad 2", client.call("PATCH", ApiRoutes.valve(VALVE), """{"name":"Bad 2"}""").decode(ValveDto.serializer()).name)
        assertEquals(HttpStatusCode.OK, client.call("POST", ApiRoutes.valveRefresh(VALVE)).status)
        assertEquals(22.0, client.call("PUT", ApiRoutes.valveTarget(VALVE), """{"celsius":22}""").decode(ValveDto.serializer()).status?.targetCelsius)
        assertEquals(true, client.call("POST", ApiRoutes.valveBoost(VALVE), "{}").decode(ValveDto.serializer()).status?.boostActive)
        assertEquals(false, client.call("DELETE", ApiRoutes.valveBoost(VALVE)).decode(ValveDto.serializer()).status?.boostActive)
        val staged = client.call("PUT", ApiRoutes.valveStage(VALVE), """{"stage":3}""").decode(ValveDto.serializer())
        assertEquals(35, staged.status?.minValvePercent)
        assertEquals(4.0, staged.status?.targetCelsius)
        assertEquals(HttpStatusCode.BadRequest, client.call("PUT", ApiRoutes.valveStage(VALVE), """{"stage":6}""").status)
        assertEquals(40, client.call("PUT", ApiRoutes.valvePosition(VALVE), """{"percent":40}""").decode(ValveDto.serializer()).status?.valvePercent)
        assertEquals(HttpStatusCode.BadRequest, client.call("PUT", ApiRoutes.valvePosition(VALVE), """{"percent":150}""").status)
        assertEquals(HttpStatusCode.OK, client.call("PUT", ApiRoutes.valveLock(VALVE), """{"locked":true}""").status)
        assertEquals(HttpStatusCode.OK, client.call("DELETE", ApiRoutes.valvePosition(VALVE)).status)
        assertEquals(HttpStatusCode.OK, client.call("POST", ApiRoutes.valveCalibrate(VALVE)).status)
        assertEquals(HttpStatusCode.OK, client.call("POST", ApiRoutes.valveClock(VALVE)).status)
        assertEquals(1, radio.device.calibrations)
        assertEquals(HttpStatusCode.NotFound, client.call("POST", ApiRoutes.valveCalibrate("11:22:33:44:55:66")).status)
        assertEquals(0.0, client.call("GET", ApiRoutes.valveOffset(VALVE)).decode(ValveDto.serializer()).temperatureOffset)
        assertEquals(-1.5, client.call("PUT", ApiRoutes.valveOffset(VALVE), """{"offsetCelsius":-1.5}""").decode(ValveDto.serializer()).temperatureOffset)
        assertEquals(HttpStatusCode.BadRequest, client.call("PUT", ApiRoutes.valveOffset(VALVE), """{"offsetCelsius":-30}""").status)
        radio.connectFailures = 2
        assertEquals(ErrorCodes.VALVE_UNREACHABLE, client.call("POST", ApiRoutes.valveRefresh(VALVE)).errorCode())
        radio.device.rejectMethod = "TRV.SetTarget"
        assertEquals(ErrorCodes.VALVE_ERROR, client.call("PUT", ApiRoutes.valveTarget(VALVE), """{"celsius":22}""").errorCode())
        assertEquals(HttpStatusCode.NoContent, client.call("DELETE", ApiRoutes.valve(VALVE)).status)
        assertEquals(HttpStatusCode.NotFound, client.call("GET", ApiRoutes.valve(VALVE)).status)
        radio.available = false
        assertEquals(ErrorCodes.BLUETOOTH_UNAVAILABLE, client.call("POST", ApiRoutes.VALVE_SCAN).errorCode())
    }

    @Test
    fun `variables are stored and copied into routines and heating locks`() = withApi { client ->
        val variables = ListSerializer(VariableDto.serializer())
        assertEquals(HttpStatusCode.Unauthorized, client.call("GET", ApiRoutes.VARIABLES, token = null).status)
        assertEquals(emptyList(), client.call("GET", ApiRoutes.VARIABLES).decode(variables))
        val saved = client.call("PUT", ApiRoutes.VARIABLES, """[{"id":"v1","name":" temp ","value":21}]""").decode(variables)
        assertEquals(listOf(VariableDto("v1", "temp", 21.0)), saved)
        assertEquals(saved, client.call("GET", ApiRoutes.VARIABLES).decode(variables))
        val blank = client.call("PUT", ApiRoutes.VARIABLES, """[{"id":"v1","name":" ","value":1}]""")
        assertEquals(HttpStatusCode.UnprocessableEntity, blank.status)
        assertEquals(listOf("NAME_BLANK"), blank.decode(ErrorDto.serializer()).details)

        val routine = """{"name":"Heizen","triggers":[{"type":"interval","minutes":5}],
            "actions":[{"type":"valve_target","address":"$VALVE","celsius":18,"vars":{"celsius":"v1"}}]}"""
        val created = client.call("POST", ApiRoutes.ROUTINES, routine).decode(RoutineDto.serializer())
        assertEquals(21.0, (created.actions.single() as ValveTargetAction).celsius)
        val unknown = client.call("POST", ApiRoutes.ROUTINES, routine.replace("\"v1\"", "\"gone\""))
        assertEquals(HttpStatusCode.UnprocessableEntity, unknown.status)
        assertTrue(unknown.decode(ErrorDto.serializer()).details.single().contains("UNKNOWN_VARIABLE"))
        val issues = client.call("POST", ApiRoutes.ROUTINE_VALIDATE, routine.replace("\"v1\"", "\"gone\""))
            .decode(ListSerializer(RoutineIssue.serializer()))
        assertEquals(1, issues.size)

        val lock = """{"name":"Kalt","conditions":[{"type":"temperature","source":"VALVE","sourceId":"$VALVE",
            "comparison":"BELOW","celsius":10,"vars":{"celsius":"v1"}}],"delaySeconds":0,"vars":{"delaySeconds":"v1"}}"""
        val createdLock = client.call("POST", ApiRoutes.HEATING_LOCKS, lock).decode(HeatingLockDto.serializer())
        assertEquals(21, createdLock.delaySeconds)
        assertEquals(21.0, (createdLock.conditions.single() as TemperatureCondition).celsius)
        val updatedLock = client.call("PUT", ApiRoutes.heatingLock(createdLock.id), lock).decode(HeatingLockDto.serializer())
        assertEquals(21, updatedLock.delaySeconds)
        assertEquals(
            HttpStatusCode.UnprocessableEntity,
            client.call("PUT", ApiRoutes.heatingLock(createdLock.id), lock.replace("\"v1\"}}]", "\"gone\"}}]")).status,
        )

        val tooWarm = client.call("PUT", ApiRoutes.VARIABLES, """[{"id":"v1","name":"temp","value":45}]""")
        assertEquals(HttpStatusCode.UnprocessableEntity, tooWarm.status)
        assertTrue(tooWarm.decode(ErrorDto.serializer()).details.single().startsWith("routine Heizen"))
        client.call("PUT", ApiRoutes.VARIABLES, """[{"id":"v1","name":"temp","value":22.5}]""")
        val stored = client.call("GET", ApiRoutes.routine(created.id)).decode(RoutineDto.serializer())
        assertEquals(22.5, (stored.actions.single() as ValveTargetAction).celsius)
        assertEquals(22.5, (components.engine.activeRoutines().single().actions.single() as ValveTargetAction).celsius)
        assertEquals(23, components.heatingLocks.all().single().delaySeconds)

        client.call("PUT", ApiRoutes.VARIABLES, "[]")
        val detached = client.call("GET", ApiRoutes.routine(created.id)).decode(RoutineDto.serializer()).actions.single() as ValveTargetAction
        assertEquals(22.5, detached.celsius)
        assertEquals(emptyMap(), detached.vars)
        assertEquals(null, components.heatingLocks.all().single().vars[VariableSlots.DELAY_SECONDS])
    }

    @Test
    fun `routine endpoints`() = withApi { client ->
        val routine = """{"name":"Flur","triggers":[{"type":"motion","sensorId":"motion-1"}],
            "actions":[{"type":"light","targetType":"GROUP","targetId":"gl-hall","command":{"on":true}}]}"""
        val issues = client.call("POST", ApiRoutes.ROUTINE_VALIDATE, """{"name":""}""").decode(ListSerializer(RoutineIssue.serializer()))
        assertEquals(3, issues.size)
        val invalid = client.call("POST", ApiRoutes.ROUTINES, """{"name":""}""")
        assertEquals(HttpStatusCode.UnprocessableEntity, invalid.status)
        assertEquals(3, invalid.decode(ErrorDto.serializer()).details.size)
        val created = client.call("POST", ApiRoutes.ROUTINES, routine).decode(RoutineDto.serializer())
        assertEquals(1, components.engine.activeRoutines().size)
        assertEquals("Flur", client.call("GET", ApiRoutes.routine(created.id)).decode(RoutineDto.serializer()).name)
        assertEquals(1, client.call("GET", ApiRoutes.ROUTINES).decode(ListSerializer(RoutineDto.serializer())).size)
        val updated = client.call("PUT", ApiRoutes.routine(created.id), routine.replace("\"Flur\"", "\"Flur 2\""))
        assertEquals("Flur 2", updated.decode(RoutineDto.serializer()).name)
        assertEquals(HttpStatusCode.NotFound, client.call("PUT", ApiRoutes.routine("x"), routine).status)
        val run = client.call("POST", ApiRoutes.routineRun(created.id))
        assertEquals(HttpStatusCode.Accepted, run.status)
        assertTrue(run.decode(RoutineRunDto.serializer()).started)
        assertEquals(HttpStatusCode.NotFound, client.call("POST", ApiRoutes.routineRun("x")).status)
        assertEquals(HttpStatusCode.NoContent, client.call("DELETE", ApiRoutes.routine(created.id)).status)
        assertEquals(HttpStatusCode.NotFound, client.call("DELETE", ApiRoutes.routine(created.id)).status)
        assertEquals(HttpStatusCode.NotFound, client.call("GET", ApiRoutes.routine(created.id)).status)
        assertEquals(0, components.engine.activeRoutines().size)
    }

    @Test
    fun `events are listed and streamed`() = withApi { client ->
        components.recorder.record(HomeEvent.MotionChanged("motion-1", "Flur", true, time.now()))
        components.recorder.record(HomeEvent.MotionChanged("motion-1", "Flur", false, time.now()))
        val page = client.call("GET", ApiRoutes.EVENTS + "?limit=1&source=hue").decode(EventPageDto.serializer())
        assertEquals(1, page.events.size)
        val next = client.call("GET", ApiRoutes.EVENTS + "?before=${page.nextBefore}").decode(EventPageDto.serializer())
        assertTrue(next.events.isNotEmpty())
        assertEquals(HttpStatusCode.BadRequest, client.call("GET", ApiRoutes.EVENTS + "?source=nope").status)

        var received: EventDto? = null
        client.sse(ApiRoutes.EVENT_STREAM, request = { bearerAuth(TOKEN) }) {
            launch {
                delay(200)
                bus.publish(HomeEvent.ButtonPressed("btn-1", "Dimmer", "short_release", time.now()))
            }
            val event = incoming.first()
            received = ApiJson.decodeFromString(EventDto.serializer(), event.data.orEmpty())
        }
        assertEquals("button", received?.type)
    }

    @Test
    fun `error mapping covers all failure types`() {
        assertEquals(HttpStatusCode.Conflict, errorFor(HueException.NotConfigured()).first)
        assertEquals(ErrorCodes.CERTIFICATE_MISMATCH, errorFor(HueException.CertificateMismatch()).second.code)
        assertEquals(ErrorCodes.BRIDGE_ERROR, errorFor(HueException.Api("x")).second.code)
        assertEquals(ErrorCodes.BRIDGE_ERROR, errorFor(HueException.InvalidResponse()).second.code)
        assertEquals(HttpStatusCode.NotFound, errorFor(ValveException(ValveError.UNKNOWN_VALVE)).first)
        assertEquals(ErrorCodes.VALVE_ERROR, errorFor(ValveException(ValveError.PROTOCOL)).second.code)
        assertEquals(ErrorCodes.VALVE_ERROR, errorFor(ValveException(ValveError.PAIRING_FAILED)).second.code)
        assertEquals(HttpStatusCode.InternalServerError, errorFor(IllegalStateException()).first)
        runBlocking { assertEquals(ErrorCodes.INTERNAL, errorFor(RuntimeException("x")).second.code) }
    }
}
