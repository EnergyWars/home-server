package com.wafflehq.homeserver.server.valve

import com.wafflehq.homeserver.core.testutil.FakeBleRadio
import com.wafflehq.homeserver.core.testutil.FakeValveDevice
import com.wafflehq.homeserver.core.valve.BleAdvertisement
import com.wafflehq.homeserver.core.valve.BleIds
import com.wafflehq.homeserver.core.valve.ShellyValveClient
import com.wafflehq.homeserver.core.valve.ValveClientTiming
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.server.events.EventBus
import com.wafflehq.homeserver.server.events.HomeEvent
import com.wafflehq.homeserver.server.history.ValveSampleSink
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.server.persistence.StoredValve
import com.wafflehq.homeserver.server.persistence.ValveRepository
import com.wafflehq.homeserver.server.testutil.MutableTime
import com.wafflehq.homeserver.server.testutil.migratedDatabase
import com.wafflehq.homeserver.shared.model.ServerSettingsDto
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
private const val ADDRESS = "AA:BB:CC:DD:EE:FF"

@OptIn(ExperimentalCoroutinesApi::class)
class ValveServiceTest {
    private val db = migratedDatabase()
    private val time = MutableTime(Instant.parse("2026-12-05T12:00:00Z"))
    private val settings = SettingsRepository(db)
    private val repository = ValveRepository(db, time)
    private val bus = EventBus()
    private val device = FakeValveDevice()
    private val radio = FakeBleRadio(device)
    private val service = ValveService(radio, ShellyValveClient(radio, ValveClientTiming(pollIntervalMs = 1)), repository, settings, bus, time)

    @Test
    fun `scan lists unknown candidates and add pairs the valve`() = runTest {
        val events = mutableListOf<HomeEvent>()
        backgroundScope.launch { bus.events.collect { events += it } }
        runCurrent()
        radio.advertisements = listOf(
            BleAdvertisement(ADDRESS, "SBTR", -50, emptySet(), mapOf(BleIds.BTHOME_SERVICE_UUID to byteArrayOf(0x40, 0x01, 77))),
            BleAdvertisement("11:22:33:44:55:66", "SBTR 2", -70, emptySet(), emptyMap()),
        )
        assertEquals(2, service.scan().size)
        val added = service.add(ADDRESS.lowercase(), " Bad ")
        assertEquals("Bad", added.name)
        assertEquals(20.5, added.status?.currentCelsius)
        assertEquals(listOf(ADDRESS), radio.paired)
        assertEquals(listOf("11:22:33:44:55:66"), service.scan().map { it.address })
        assertEquals(77, service.get(ADDRESS).batteryPercent)
        runCurrent()
        assertTrue(events.any { it is HomeEvent.ValveStatusChanged })
        assertTrue(events.any { it is HomeEvent.TemperatureChanged && it.source == TemperatureSource.VALVE })
        assertEquals(20.5, service.status(ADDRESS)?.currentCelsius)
        assertTrue(service.bluetoothAvailable)
    }

    @Test
    fun `invalid input is rejected`() = runTest {
        assertFailsWith<IllegalArgumentException> { service.add("nope", "x") }
        assertFailsWith<IllegalArgumentException> { service.add(ADDRESS, " ") }
        repository.upsert(StoredValve(ADDRESS, "Bad"))
        assertFailsWith<IllegalArgumentException> { service.rename(ADDRESS, "x".repeat(61)) }
        assertFailsWith<IllegalArgumentException> { service.setTarget(ADDRESS, Double.NaN) }
        assertFailsWith<IllegalArgumentException> { service.startBoost(ADDRESS, 0) }
        assertFailsWith<IllegalArgumentException> { service.setOffset(ADDRESS, 13.0) }
        assertEquals(ValveError.UNKNOWN_VALVE, assertFailsWith<ValveException> { service.get("11:22:33:44:55:66") }.error)
        assertEquals(ValveError.UNKNOWN_VALVE, assertFailsWith<ValveException> { service.get("bad") }.error)
    }

    @Test
    fun `commands update cached state`() = runTest {
        repository.upsert(StoredValve(ADDRESS, "Bad"))
        assertEquals(22.5, service.setTarget(ADDRESS, 22.5).status?.targetCelsius)
        assertEquals(true, service.startBoost(ADDRESS, 300).status?.boostActive)
        assertEquals(false, service.stopBoost(ADDRESS).status?.boostActive)
        assertEquals(0.0, service.readOffset(ADDRESS).temperatureOffset)
        assertEquals(-2.5, service.setOffset(ADDRESS, -2.5).temperatureOffset)
        assertEquals("2026-12-05T12:00:00Z", service.refresh(ADDRESS).lastUpdated)
        assertEquals("Badezimmer", service.rename(ADDRESS, "Badezimmer").name)
        assertEquals(1, service.list().size)
    }

    @Test
    fun `position lock and thermostat commands update the device`() = runTest {
        repository.upsert(StoredValve(ADDRESS, "Bad"))
        assertEquals(30, service.setPosition(ADDRESS, 30).status?.valvePercent)
        assertEquals(false, radio.device.thermostatEnabled)
        service.setChildLock(ADDRESS, true)
        assertEquals(true, radio.device.childLock)
        service.setChildLock(ADDRESS, false)
        assertEquals(false, radio.device.childLock)
        service.resumeThermostat(ADDRESS)
        assertEquals(true, radio.device.thermostatEnabled)
        assertFailsWith<IllegalArgumentException> { service.setPosition(ADDRESS, 101) }
        assertFailsWith<IllegalArgumentException> { service.setPosition(ADDRESS, -1) }
    }

    @Test
    fun `minimum opening is validated and applied`() = runTest {
        repository.upsert(StoredValve(ADDRESS, "Bad"))
        assertFailsWith<IllegalArgumentException> { service.setMinOpening(ADDRESS, 101) }
        assertEquals(30, service.setMinOpening(ADDRESS, 30).status?.minValvePercent)
        assertEquals(30, device.minPosition)
    }

    @Test
    fun `calibration is started on the valve and refreshes the cached status`() = runTest {
        repository.upsert(StoredValve(ADDRESS, "Bad"))
        device.errors = listOf("not_calibrated")
        val calibrated = service.calibrate(ADDRESS.lowercase())
        assertEquals(1, device.calibrations)
        assertEquals(emptySet(), calibrated.status?.issues)
        assertEquals(ValveError.UNKNOWN_VALVE, assertFailsWith<ValveException> { service.calibrate("11:22:33:44:55:66") }.error)
        device.rejectMethod = "TRV.Calibrate"
        assertFailsWith<ValveException> { service.calibrate(ADDRESS) }
        assertEquals("REJECTED", service.get(ADDRESS).lastError)
    }

    @Test
    fun `failures are remembered as last error`() = runTest {
        repository.upsert(StoredValve(ADDRESS, "Bad"))
        radio.connectFailures = 2
        assertFailsWith<ValveException> { service.refresh(ADDRESS) }
        assertEquals("UNREACHABLE", service.get(ADDRESS).lastError)
        radio.connectFailures = 2
        assertFailsWith<ValveException> { service.readOffset(ADDRESS) }
        radio.connectFailures = 2
        assertFailsWith<ValveException> { service.setOffset(ADDRESS, 1.0) }
        service.refresh(ADDRESS)
        assertNull(service.get(ADDRESS).lastError)
    }

    @Test
    fun `remove forgets valve and bluetooth bond`() = runTest {
        repository.upsert(StoredValve(ADDRESS, "Bad"))
        service.refresh(ADDRESS)
        service.remove(ADDRESS)
        assertEquals(listOf(ADDRESS), radio.removed)
        assertEquals(emptyList(), service.list())
    }

    @Test
    fun `add fails when pairing fails`() = runTest {
        radio.pairError = ValveException(ValveError.PAIRING_FAILED)
        assertFailsWith<ValveException> { service.add(ADDRESS, "Bad") }
        assertEquals(emptyList(), service.list())
    }

    @Test
    fun `poller reads all valves periodically`() = runTest {
        settings.saveServerSettings(ServerSettingsDto(valvePollMinutes = 1))
        repository.upsert(StoredValve(ADDRESS, "Bad"))
        repository.upsert(StoredValve("11:22:33:44:55:66", "Küche"))
        radio.advertisements = listOf(BleAdvertisement(ADDRESS, null, null, emptySet(), mapOf(BleIds.BTHOME_SERVICE_UUID to byteArrayOf(0x40, 0x01, 55))))
        service.start(backgroundScope)
        runCurrent()
        assertEquals(2, device.calls.count { it == "TRV.GetStatus" })
        assertEquals(55, service.get(ADDRESS).batteryPercent)
        radio.connectFailures = 4
        advanceTimeBy(60_001)
        assertEquals(2, device.calls.count { it == "TRV.GetStatus" })
        advanceTimeBy(62_000)
        assertEquals(4, device.calls.count { it == "TRV.GetStatus" })
        service.stop()
    }

    @Test
    fun `poller backs off while nothing changes and speeds up after a command`() = runTest {
        settings.saveServerSettings(ServerSettingsDto(valvePollMinutes = 5))
        repository.upsert(StoredValve(ADDRESS, "Bad"))
        service.start(backgroundScope)
        runCurrent()
        val reads = { device.calls.count { it == "TRV.GetStatus" } }
        assertEquals(1, reads())
        advanceTimeBy(60_001)
        assertEquals(2, reads())
        advanceTimeBy(60_001)
        assertEquals(3, reads())
        advanceTimeBy(2 * 60_000 + 1)
        assertEquals(4, reads())
        advanceTimeBy(3 * 60_000 + 1)
        assertEquals(5, reads())
        advanceTimeBy(4 * 60_000)
        assertEquals(5, reads())
        advanceTimeBy(60_001)
        assertEquals(6, reads())
        service.setPosition(ADDRESS, 40)
        val afterCommand = reads()
        advanceTimeBy(31_000)
        assertTrue(reads() > afterCommand)
        service.stop()
    }

    @Test
    fun `poller does nothing without bluetooth or valves`() = runTest {
        service.pollAll()
        repository.upsert(StoredValve(ADDRESS, "Bad"))
        radio.available = false
        service.pollAll()
        assertEquals(emptyList(), device.calls)
    }

    @Test
    fun `every status read is handed to the history sink`() = runTest {
        val samples = mutableListOf<Pair<String, Double?>>()
        val recording = ValveService(
            radio, ShellyValveClient(radio, ValveClientTiming(pollIntervalMs = 1)), repository, settings, bus, time,
            ValveSampleSink { address, _, status, _ -> samples += address to status.currentCelsius },
        )
        recording.add(ADDRESS, "Bad")
        recording.refresh(ADDRESS)
        assertEquals(listOf<Pair<String, Double?>>(ADDRESS to 20.5, ADDRESS to 20.5), samples)
        ValveSampleSink.None.record(ADDRESS, "Bad", ValveStatusDto(), time.now())
    }
}
