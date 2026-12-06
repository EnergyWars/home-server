package com.wafflehq.lightdeck.data.connection

import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.homeserver.core.testutil.FakeHueApi
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.shared.model.ErrorCodes
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.homeserver.shared.model.XyColor
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.data.hue.DirectHueGateway
import com.wafflehq.lightdeck.data.hue.GatewayHueBridgeApi
import com.wafflehq.lightdeck.data.hue.HueGateway
import com.wafflehq.lightdeck.data.hue.ServerHueGateway
import com.wafflehq.lightdeck.data.hue.toDto
import com.wafflehq.lightdeck.domain.model.ControlTarget
import com.wafflehq.lightdeck.domain.model.LightColor
import com.wafflehq.lightdeck.domain.model.LightCommand
import com.wafflehq.lightdeck.domain.model.LightEffect
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.SampleConnection
import com.wafflehq.lightdeck.testutil.TestServerConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class HueRoutingTest {

    private class RecordingGateway(val name: String) : HueGateway {
        val calls = mutableListOf<String>()
        var failure: Exception? = null

        private fun record(call: String) {
            calls += call
            failure?.let { throw it }
        }

        override suspend fun snapshot(): HomeSnapshotDto = HomeSnapshotDto(fetchedAt = name).also { record("snapshot") }
        override suspend fun setLight(id: String, command: LightCommandDto) = record("light $id")
        override suspend fun setGroup(id: String, command: LightCommandDto) = record("group $id")
        override suspend fun recallScene(id: String, brightness: Double?) = record("scene $id $brightness")
        override suspend fun updateMotionSensor(id: String, settings: MotionSensorSettingsDto) = record("motion $id ${settings.enabled}")
    }

    private var now = 0L
    private val state = RouteState(clock = { now }, serverRetryMillis = 1_000)
    private val server = RecordingGateway("server")
    private val direct = RecordingGateway("direct")
    private val gateway = RoutedHueGateway(mapOf(ControlRoute.SERVER to server, ControlRoute.DIRECT to direct), state)

    @Test
    fun `the server is preferred and its success is remembered`() = runTest {
        assertEquals("server", gateway.snapshot().fetchedAt)
        assertEquals(ControlRoute.SERVER, state.route.value)
        assertTrue(direct.calls.isEmpty())
    }

    @Test
    fun `network errors fall back to direct and back off the server`() = runTest {
        server.failure = ServerException(ServerException.NETWORK)
        gateway.setLight("l1", LightCommandDto(on = true))
        assertEquals(listOf("light l1"), direct.calls)
        assertEquals(ControlRoute.DIRECT, state.route.value)

        gateway.setGroup("g1", LightCommandDto(on = false))
        assertEquals(listOf("light l1"), server.calls)
        assertEquals(listOf("light l1", "group g1"), direct.calls)

        now = 1_001
        server.failure = null
        gateway.recallScene("s1", 50.0)
        assertEquals(listOf("light l1", "scene s1 50.0"), server.calls)
        assertEquals(ControlRoute.SERVER, state.route.value)
    }

    @Test
    fun `when direct fails during back off the server is tried again`() = runTest {
        server.failure = ServerException(ErrorCodes.BRIDGE_UNREACHABLE)
        gateway.updateMotionSensor("m1", MotionSensorSettingsDto(enabled = false))
        direct.failure = HueException.Unreachable()
        server.failure = null
        gateway.snapshot()
        assertEquals(listOf("motion m1 false", "snapshot"), server.calls)
    }

    @Test
    fun `validation errors are not retried on another route`() = runTest {
        server.failure = ServerException(ErrorCodes.VALIDATION)
        assertThrows(ServerException::class.java) { kotlinx.coroutines.runBlocking { gateway.snapshot() } }
        assertTrue(direct.calls.isEmpty())
    }

    @Test
    fun `the last route rethrows its error`() = runTest {
        server.failure = ServerException(ServerException.NETWORK)
        direct.failure = HueException.Unreachable()
        val error = runCatching { gateway.snapshot() }.exceptionOrNull()
        assertTrue(error is HueException.Unreachable)
    }

    @Test
    fun `cancellation is never swallowed`() = runTest {
        server.failure = CancellationException("stop")
        assertTrue(runCatching { gateway.snapshot() }.exceptionOrNull() is CancellationException)
        assertTrue(direct.calls.isEmpty())
    }

    @Test
    fun `route order respects the configured routes`() {
        assertEquals(listOf(ControlRoute.SERVER), state.order(server = true, direct = false))
        assertEquals(listOf(ControlRoute.DIRECT), state.order(server = false, direct = true))
        assertEquals(emptyList<ControlRoute>(), state.order(server = false, direct = false))
        state.skipped(ControlRoute.SERVER)
        assertEquals(listOf(ControlRoute.DIRECT, ControlRoute.SERVER), state.order(server = true, direct = true))
        state.reset()
        assertNull(state.route.value)
        assertEquals(listOf(ControlRoute.SERVER, ControlRoute.DIRECT), state.order(server = true, direct = true))
        assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking { state.call(emptyMap<ControlRoute, HueGateway>()) { it.snapshot() } }
        }
    }

    @Test
    fun `fallback is allowed only for connection problems`() {
        assertTrue(ServerException(ServerException.NETWORK).allowsFallback())
        assertFalse(ServerException(ErrorCodes.NOT_FOUND).allowsFallback())
        assertFalse(ServerException(ErrorCodes.BAD_REQUEST).allowsFallback())
        assertTrue(HueException.CertificateMismatch().allowsFallback())
        assertTrue(HueException.Unauthorized().allowsFallback())
        assertTrue(HueException.NotConfigured().allowsFallback())
        assertFalse(HueException.Api("x").allowsFallback())
        assertTrue(ValveException(ValveError.UNREACHABLE).allowsFallback())
        assertFalse(ValveException(ValveError.REJECTED).allowsFallback())
        assertFalse(ValveException(ValveError.PROTOCOL).allowsFallback())
        assertFalse(IllegalStateException().allowsFallback())
    }

    @Test
    fun `connection modes parse with automatic as default`() {
        assertEquals(ConnectionMode.SERVER, ConnectionMode.fromName("SERVER"))
        assertEquals(ConnectionMode.AUTO, ConnectionMode.fromName(null))
        assertEquals(ConnectionMode.AUTO, ConnectionMode.fromName("bogus"))
    }

    @Test
    fun `routing builds apis from mode server and bridge`() = runTest {
        val modes = MutableStateFlow(ConnectionMode.AUTO)
        val servers = MutableStateFlow(TestServerConnection.takeIf { false })
        val bridges = MutableStateFlow(SampleConnection.takeIf { false })
        val built = mutableListOf<String>()
        val routing = HueRouting(
            modes, servers, bridges,
            serverGateway = { built += "server"; server },
            directGateway = { built += "direct ${it.host}"; direct },
            state = state,
        )
        assertNull(routing.current())

        servers.value = TestServerConnection
        bridges.value = SampleConnection
        assertNotNull(routing.current())
        assertEquals(listOf("server", "direct ${SampleConnection.host}"), built)

        built.clear()
        modes.value = ConnectionMode.SERVER
        routing.current()!!.fetchSnapshot()
        assertEquals(listOf("server"), built)

        built.clear()
        modes.value = ConnectionMode.DIRECT
        routing.current()!!.fetchSnapshot()
        assertEquals(listOf("direct ${SampleConnection.host}"), built)
        assertEquals(listOf("snapshot"), direct.calls)

        bridges.value = null
        assertNull(routing.apis.first())
    }

    @Test
    fun `domain commands are translated to gateway calls`() = runTest {
        val api = GatewayHueBridgeApi(server)
        api.control(ControlTarget.Group("g1"), LightCommand(on = true))
        api.control(ControlTarget.SingleLight("l1"), LightCommand(brightness = 40f))
        api.recallScene("s1")
        api.setMotionEnabled("m1", true)
        assertEquals("server", api.fetchSnapshot().details.fetchedAt)
        assertEquals(listOf("group g1", "light l1", "scene s1 null", "motion m1 true", "snapshot"), server.calls)
    }

    @Test
    fun `light commands map colors brightness and effects`() {
        assertEquals(
            LightCommandDto(on = true, brightness = 100.0, mirek = 300, effect = "candle"),
            LightCommand(on = true, brightness = 150f, color = LightColor.Temperature(300), effect = LightEffect.CANDLE).toDto(),
        )
        assertEquals(LightCommandDto(xy = XyColor(0.3, 0.4)), LightCommand(color = LightColor.Xy(0.3, 0.4)).toDto())
    }

    @Test
    fun `server gateway forwards every call to the api`() = runTest {
        val api = FakeHomeServerApi()
        val gateway = ServerHueGateway(api)
        gateway.snapshot()
        gateway.setLight("l1", LightCommandDto(on = true))
        gateway.setGroup("g1", LightCommandDto(on = false))
        gateway.recallScene("s1", null)
        gateway.updateMotionSensor("m1", MotionSensorSettingsDto(enabled = true))
        assertEquals(listOf("snapshot", "setLight(l1)", "setGroup(g1)", "recallScene(s1)", "updateMotionSensor(m1)"), api.calls)
    }

    @Test
    fun `direct gateway maps bridge resources and sends commands`() = runTest {
        val bridge = FakeHueApi()
        val gateway = DirectHueGateway(bridge, clock = { Instant.parse("2026-12-05T10:00:00Z") })

        gateway.setLight("light-bulb", LightCommandDto(on = true))
        val snapshot = gateway.snapshot()
        gateway.setGroup("gl-living", LightCommandDto(on = false))
        gateway.recallScene("scene-read", 30.0)
        gateway.updateMotionSensor("motion-1", MotionSensorSettingsDto(enabled = false))

        assertEquals("2026-12-05T10:00:00Z", snapshot.fetchedAt)
        assertTrue(snapshot.lights.isNotEmpty())
        assertEquals(listOf("light-bulb", "gl-living", "scene-read", "motion-1"), bridge.puts.map { it.second })
        assertEquals(2, bridge.fetchCount)
    }

    @Test
    fun `direct gateway can be created from a stored bridge connection`() {
        assertNotNull(DirectHueGateway.create(SampleConnection, com.wafflehq.homeserver.core.hue.HueHttpClientFactory()))
    }
}
