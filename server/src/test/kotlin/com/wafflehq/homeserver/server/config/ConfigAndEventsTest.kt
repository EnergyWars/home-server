package com.wafflehq.homeserver.server.config

import com.wafflehq.homeserver.server.SystemTimeSource
import com.wafflehq.homeserver.server.buildComponents
import com.wafflehq.homeserver.server.events.EventBus
import com.wafflehq.homeserver.server.events.EventRecorder
import com.wafflehq.homeserver.server.events.HomeEvent
import com.wafflehq.homeserver.server.persistence.EventRepository
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.core.testutil.FakeBleRadio
import com.wafflehq.homeserver.server.testutil.MutableTime
import com.wafflehq.homeserver.server.testutil.migratedDatabase
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.homeserver.shared.model.ServerSettingsDto
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.shared.routine.TargetType
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerConfigTest {

    @Test
    fun `defaults are used for missing values`() {
        val config = ServerConfig.fromEnvironment(emptyMap())
        assertEquals("0.0.0.0", config.host)
        assertEquals(8080, config.port)
        assertEquals("data", config.dataDir.toString())
        assertNull(config.apiToken)
        assertTrue(config.bluetoothEnabled)
        assertNull(config.bluetoothAdapter)
        assertEquals(20, config.bleChunkSize)
        assertEquals(80, config.alexaPort)
        assertEquals("jdbc:sqlite:data/home-server.db", config.databaseUrl)
    }

    @Test
    fun `environment overrides values`() {
        val config = ServerConfig.fromEnvironment(
            mapOf(
                "HOME_SERVER_HOST" to "127.0.0.1",
                "HOME_SERVER_PORT" to "9000",
                "HOME_SERVER_DATA_DIR" to "/var/lib/hs",
                "HOME_SERVER_API_TOKEN" to "x".repeat(30),
                "HOME_SERVER_BLUETOOTH" to "FALSE",
                "HOME_SERVER_BT_ADAPTER" to "hci1",
                "HOME_SERVER_BLE_CHUNK" to "100",
                "HOME_SERVER_ALEXA_PORT" to "0",
            ),
        )
        assertEquals("127.0.0.1", config.host)
        assertEquals(9000, config.port)
        assertEquals("/var/lib/hs", config.dataDir.toString())
        assertFalse(config.bluetoothEnabled)
        assertEquals("hci1", config.bluetoothAdapter)
        assertEquals(100, config.bleChunkSize)
        assertEquals(0, config.alexaPort)
        assertEquals(80, ServerConfig.fromEnvironment(mapOf("HOME_SERVER_ALEXA_PORT" to "70000")).alexaPort)
        assertEquals(8080, ServerConfig.fromEnvironment(mapOf("HOME_SERVER_PORT" to "70000")).port)
        assertEquals(20, ServerConfig.fromEnvironment(mapOf("HOME_SERVER_BLE_CHUNK" to "5")).bleChunkSize)
        assertFailsWith<IllegalArgumentException> { ServerConfig.fromEnvironment(mapOf("HOME_SERVER_API_TOKEN" to "short")) }
    }

    @Test
    fun `token is generated once with restricted permissions`() {
        val dir = Files.createTempDirectory("hs-token").resolve("nested")
        val first = ApiTokenStore.load(dir, null)
        assertTrue(first.generated)
        assertTrue(first.value.length >= 40)
        assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(dir.resolve(ApiTokenStore.FILE_NAME)))
        val second = ApiTokenStore.load(dir, null)
        assertFalse(second.generated)
        assertEquals(first.value, second.value)
        Files.writeString(dir.resolve(ApiTokenStore.FILE_NAME), "short")
        assertTrue(ApiTokenStore.load(dir, null).generated)
        assertEquals(ApiToken("configured", false), ApiTokenStore.load(dir, "configured"))
        assertTrue(ApiTokenStore.matches("abc", "abc"))
        assertFalse(ApiTokenStore.matches("abc", "abd"))
        assertFalse(ApiTokenStore.matches("abc", null))
    }

    @Test
    fun `components can be built`() {
        val components = buildComponents(migratedDatabase(), FakeBleRadio(), "token")
        assertEquals("token", components.apiToken)
        assertFalse(components.hue.status().configured)
        assertEquals(ZoneId.systemDefault(), SystemTimeSource().zone)
        assertTrue(SystemTimeSource().now().isAfter(Instant.parse("2020-01-01T00:00:00Z")))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class EventRecorderTest {
    private val db = migratedDatabase()
    private val time = MutableTime(Instant.parse("2026-12-05T12:00:00Z"))
    private val bus = EventBus()
    private val repository = EventRepository(db)
    private val settings = SettingsRepository(db)
    private val recorder = EventRecorder(bus, repository, settings, time)

    @Test
    fun `all home events are mapped`() {
        val at = time.now()
        val status = ValveStatusDto(20.0, 21.0, 40, true)
        val mapped = listOf(
            HomeEvent.MotionChanged("m", "Flur", true, at),
            HomeEvent.LightLevelChanged("l", "Flur", 5.0, at),
            HomeEvent.TemperatureChanged(TemperatureSource.HUE_SENSOR, "t", "Flur", 20.0, at),
            HomeEvent.TemperatureChanged(TemperatureSource.VALVE, "v", "Bad", 20.0, at),
            HomeEvent.ButtonPressed("b", "Dimmer", "repeat", at),
            HomeEvent.LightStateChanged(TargetType.LIGHT, "l", "Lampe", true, at),
            HomeEvent.LightStateChanged(TargetType.GROUP, "g", "Raum", false, at),
            HomeEvent.ValveStatusChanged("v", "Bad", status, at),
            HomeEvent.ValveStatusChanged("v", "Bad", ValveStatusDto(), at),
            HomeEvent.BridgeConnectionChanged(false, "down", at),
            HomeEvent.RoutineFinished("r", "R", true, null, at),
            HomeEvent.RoutineFinished("r", "R", false, "err", at),
        ).map { EventRecorder.toNewEvent(it) }
        assertEquals(
            listOf("motion", "light_level", "temperature", "temperature", "button", "light_state", "group_state",
                "valve_status", "valve_status", "bridge_connection", "routine_run", "routine_failed"),
            mapped.map { it.type },
        )
        assertEquals(EventSource.VALVE, mapped[3].source)
        assertEquals("current=20.0;position=40;boost=true", mapped[7].message)
        assertEquals("boost=false", mapped[8].message)
        assertEquals(EventSource.SYSTEM, mapped[9].source)
        assertEquals("err", mapped[11].message)
    }

    @Test
    fun `bus events are persisted and old ones pruned`() = runTest {
        settings.saveServerSettings(ServerSettingsDto(eventRetentionDays = 1))
        repository.append(time.now().minusSeconds(3 * 86_400), com.wafflehq.homeserver.server.persistence.NewEvent(EventSource.HUE, "old"))
        val streamed = mutableListOf<String>()
        backgroundScope.launch { recorder.events.collect { streamed += it.type } }
        recorder.start(backgroundScope)
        runCurrent()
        assertEquals(listOf(), repository.page(null, 10, null).map { it.type })
        bus.publish(HomeEvent.ButtonPressed("b", "Dimmer", "short_release", time.now()))
        runCurrent()
        assertEquals(listOf("button"), repository.page(null, 10, null).map { it.type })
        assertEquals(listOf("button"), streamed)
        advanceTimeBy(6 * 60 * 60 * 1000L + 1)
        assertEquals(0, recorder.prune())
        assertTrue(bus.tryPublish(HomeEvent.ButtonPressed("b", "Dimmer", "repeat", time.now())))
        runCurrent()
        assertEquals("repeat", repository.page(null, 1, null).first().value)
    }
}
