package com.wafflehq.lightdeck.data.api

import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.model.HeatingLockStatusDto
import com.wafflehq.homeserver.shared.model.HistoryResolution
import com.wafflehq.homeserver.shared.model.SensorCandidateDto
import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorHistoryReportDto
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.homeserver.shared.util.ApiJson
import com.wafflehq.lightdeck.data.connection.ServerConnection
import com.wafflehq.lightdeck.testutil.ServerTestData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HttpHomeServerSensorApiTest {
    private val server = MockWebServer()
    private lateinit var api: HttpHomeServerApi

    @Before
    fun setUp() {
        server.start()
        api = HttpHomeServerApi({ ServerConnection(server.url("/"), "t".repeat(32)) }, OkHttpClient(), Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun reply(body: String = "{}") {
        server.enqueue(MockResponse.Builder().code(200).body(body).build())
    }

    private fun <T> reply(serializer: KSerializer<T>, value: T) = reply(ApiJson.encodeToString(serializer, value))

    private fun request(): Pair<String, String> = server.takeRequest().let {
        "${it.method} ${it.url.encodedPath}" to it.body?.utf8().orEmpty()
    }

    private fun path(): String = request().first.replace("%3A", ":")

    @Test
    fun `sensor endpoints`() = runTest {
        val sensor = ServerTestData.contactSensor
        reply(ListSerializer(SensorDto.serializer()), listOf(sensor))
        reply(ListSerializer(SensorCandidateDto.serializer()), listOf(ServerTestData.sensorCandidate))
        reply(SensorDto.serializer(), sensor)
        reply(SensorDto.serializer(), sensor)
        reply()
        reply(ValveDto.serializer(), ServerTestData.valve)

        assertEquals(listOf(sensor), api.sensors())
        assertEquals(listOf(ServerTestData.sensorCandidate), api.scanSensors())
        api.addSensor(sensor.address, "Window", SensorKind.CONTACT)
        api.renameSensor(sensor.address, "Door")
        api.removeSensor(sensor.address)
        api.setExternalSensor(ServerTestData.VALVE_ADDRESS, null)

        assertEquals("GET /api/v1/ble-sensors", path())
        assertTrue(path().startsWith("POST /api/v1/ble-sensors/"))
        val added = request()
        assertEquals("POST /api/v1/ble-sensors", added.first)
        assertTrue(added.second.contains("CONTACT"))
        assertEquals("PATCH /api/v1/ble-sensors/${sensor.address}", path())
        assertEquals("DELETE /api/v1/ble-sensors/${sensor.address}", path())
        assertTrue(path().startsWith("PUT "))
    }

    @Test
    fun `heating lock and sensor history endpoints`() = runTest {
        val lock = ServerTestData.heatingLock
        reply(ListSerializer(HeatingLockDto.serializer()), listOf(lock))
        reply(HeatingLockStatusDto.serializer(), HeatingLockStatusDto(listOf(lock)))
        reply(HeatingLockDto.serializer(), lock)
        reply(HeatingLockDto.serializer(), lock)
        reply()
        reply(SensorHistoryReportDto.serializer(), ServerTestData.sensorHistory)

        assertEquals(listOf(lock), api.heatingLocks())
        assertEquals(listOf(lock), api.heatingLockStatus().active)
        api.createHeatingLock(lock)
        api.updateHeatingLock(lock)
        api.deleteHeatingLock(lock.id)
        assertEquals(ServerTestData.sensorHistory, api.sensorHistory(0, 10, HistoryResolution.HOUR))

        assertEquals("GET /api/v1/heating-locks", path())
        assertEquals("GET /api/v1/heating-lock-status", path())
        assertEquals("POST /api/v1/heating-locks", path())
        assertEquals("PUT /api/v1/heating-locks/lock-1", path())
        assertEquals("DELETE /api/v1/heating-locks/lock-1", path())
        assertTrue(path().startsWith("GET /api/v1/"))
    }
}
