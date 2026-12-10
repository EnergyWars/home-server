package com.wafflehq.homeserver.core.valve

import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.homeserver.shared.model.HeatingMode
import com.wafflehq.homeserver.core.testutil.FakeBleRadio
import com.wafflehq.homeserver.core.testutil.FakeGattLink
import com.wafflehq.homeserver.core.testutil.FakeValveDevice
import com.wafflehq.homeserver.core.valve.BleAdvertisement
import com.wafflehq.homeserver.core.valve.BleIds
import com.wafflehq.homeserver.core.valve.BthomeBatteryParser
import com.wafflehq.homeserver.core.valve.ShellyRpcChannel
import com.wafflehq.homeserver.core.valve.ShellyValveClient
import com.wafflehq.homeserver.core.valve.UnavailableBleRadio
import com.wafflehq.homeserver.core.valve.ValveCandidates
import com.wafflehq.homeserver.core.valve.ValveClientTiming
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.shared.model.ValveCandidateDto
import com.wafflehq.homeserver.shared.model.ValveIssue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject

private const val ADDRESS = "AA:BB:CC:DD:EE:FF"

class ShellyRpcTest {
    private val device = FakeValveDevice(errors = listOf("not_mounted", "battery_low", "not_calibrated", "ext_temp_missing", "x"))

    @Test
    fun `rpc round trip with chunking`() = runTest {
        val link = FakeGattLink(device, maxChunkSize = 7)
        val result = ShellyRpcChannel(link, 1).call("TRV.GetStatus", JsonObject(emptyMap()))
        assertEquals("20.5", result?.get("current_C").toString())
    }

    @Test
    fun `foreign frames are skipped`() = runTest {
        val link = FakeGattLink(device).apply { extraFrameBefore = """{"id":999,"result":{}}""" }
        assertTrue(ShellyRpcChannel(link, 1).call("TRV.GetStatus", JsonObject(emptyMap())) != null)
    }

    @Test
    fun `errors are mapped`() = runTest {
        device.rejectMethod = "TRV.SetTarget"
        val rejected = assertFailsWith<ValveException> { ShellyRpcChannel(FakeGattLink(device), 1).call("TRV.SetTarget", JsonObject(emptyMap())) }
        assertEquals(ValveError.REJECTED, rejected.error)
        device.rejectMethod = null
        device.garbageResponse = true
        assertEquals(ValveError.PROTOCOL, assertFailsWith<ValveException> { ShellyRpcChannel(FakeGattLink(device), 1).call("x", JsonObject(emptyMap())) }.error)
        device.garbageResponse = false
        device.silent = true
        assertEquals(ValveError.UNREACHABLE, assertFailsWith<ValveException> { ShellyRpcChannel(FakeGattLink(device), 1).call("x", JsonObject(emptyMap())) }.error)
    }

    @Test
    fun `client reads and controls the valve`() = runTest {
        val radio = FakeBleRadio(device)
        val client = ShellyValveClient(radio, ValveClientTiming(pollIntervalMs = 1))
        val status = client.readStatus(ADDRESS)
        assertEquals(20.5, status.currentCelsius)
        assertEquals(35, status.valvePercent)
        assertEquals(
            setOf(ValveIssue.NOT_MOUNTED, ValveIssue.BATTERY_LOW, ValveIssue.NOT_CALIBRATED, ValveIssue.EXTERNAL_TEMPERATURE_MISSING),
            status.issues,
        )
        assertEquals(30.0, client.setTarget(ADDRESS, 45.0).targetCelsius)
        assertTrue(client.startBoost(ADDRESS, 600).boostActive)
        assertTrue(!client.stopBoost(ADDRESS).boostActive)
        assertEquals(0.0, client.readCalibration(ADDRESS).offsetCelsius)
        assertEquals(-12.5, client.setOffset(ADDRESS, -20.0).offsetCelsius)
        assertTrue(radio.lastLink!!.closed)
    }

    @Test
    fun `client sets the clock of the valve`() = runTest {
        val client = ShellyValveClient(FakeBleRadio(device), ValveClientTiming(pollIntervalMs = 1))

        client.setClock(ADDRESS, ClockTime(1_800_000_000, 3_600))

        assertEquals(1_800_000_000L to 3_600, device.clock)
    }

    @Test
    fun `client switches between position and thermostat mode`() = runTest {
        val radio = FakeBleRadio(device)
        val client = ShellyValveClient(radio, ValveClientTiming(pollIntervalMs = 1))
        assertEquals(0, client.setPosition(ADDRESS, -10).valvePercent)
        assertTrue(!device.thermostatEnabled)
        assertEquals(100, client.setPosition(ADDRESS, 250).valvePercent)
        assertEquals(40, client.setPosition(ADDRESS, 40).valvePercent)
        client.resumeThermostat(ADDRESS)
        assertTrue(device.thermostatEnabled)
    }

    @Test
    fun `client toggles the child lock`() = runTest {
        val client = ShellyValveClient(FakeBleRadio(device), ValveClientTiming(pollIntervalMs = 1))
        client.setChildLock(ADDRESS, true)
        assertTrue(device.childLock)
        client.setChildLock(ADDRESS, false)
        assertTrue(!device.childLock)
    }

    @Test
    fun `client starts a valve calibration and returns the new status`() = runTest {
        val client = ShellyValveClient(FakeBleRadio(device), ValveClientTiming(pollIntervalMs = 1))
        val status = client.calibrate(ADDRESS)
        assertTrue(testScheduler.currentTime >= ValveClientTiming().calibrationSettleMs)
        assertEquals(1, device.calibrations)
        assertEquals(listOf("TRV.Calibrate", "TRV.GetStatus", "TRV.GetConfig"), device.calls.takeLast(3))
        assertTrue(ValveIssue.NOT_CALIBRATED !in status.issues)
    }

    @Test
    fun `rejected calibration is reported`() = runTest {
        device.rejectMethod = "TRV.Calibrate"
        val client = ShellyValveClient(FakeBleRadio(device), ValveClientTiming(pollIntervalMs = 1))
        assertEquals(ValveError.REJECTED, assertFailsWith<ValveException> { client.calibrate(ADDRESS) }.error)
    }

    @Test
    fun `a heating stage sets the minimum opening and the lowest target`() = runTest {
        val client = ShellyValveClient(FakeBleRadio(device), ValveClientTiming(pollIntervalMs = 1))
        device.thermostatEnabled = false

        val status = client.setStage(ADDRESS, HeatingStage.THREE)

        assertEquals(35, device.minPosition)
        assertEquals(4.0, device.target)
        assertTrue(device.thermostatEnabled)
        assertEquals(HeatingMode.STAGE, status.mode)
        assertEquals(HeatingStage.THREE, status.stage)
    }

    @Test
    fun `stage zero closes the valve`() = runTest {
        val client = ShellyValveClient(FakeBleRadio(device), ValveClientTiming(pollIntervalMs = 1))
        client.setStage(ADDRESS, HeatingStage.TWO)

        val status = client.setStage(ADDRESS, HeatingStage.ZERO)

        assertEquals(0, device.minPosition)
        assertEquals(4.0, device.target)
        assertEquals(HeatingStage.ZERO, status.stage)
    }

    @Test
    fun `minimum opening is set without changing the target`() = runTest {
        val client = ShellyValveClient(FakeBleRadio(device), ValveClientTiming(pollIntervalMs = 1))
        device.thermostatEnabled = false
        device.target = 21.0

        val status = client.setMinOpening(ADDRESS, 40)

        assertEquals(40, device.minPosition)
        assertEquals(21.0, device.target)
        assertTrue(device.thermostatEnabled)
        assertEquals(40, status.minValvePercent)
        assertEquals(100, client.setMinOpening(ADDRESS, 150).minValvePercent)
        assertEquals(0, client.setMinOpening(ADDRESS, -5).minValvePercent)
    }

    @Test
    fun `setting a temperature or a position leaves the stage mode`() = runTest {
        val client = ShellyValveClient(FakeBleRadio(device), ValveClientTiming(pollIntervalMs = 1))
        client.setStage(ADDRESS, HeatingStage.FIVE)

        val temperature = client.setTarget(ADDRESS, 22.0)
        assertEquals(0, device.minPosition)
        assertEquals(HeatingMode.TEMPERATURE, temperature.mode)

        client.setStage(ADDRESS, HeatingStage.ONE)
        val manual = client.setPosition(ADDRESS, 40)
        assertEquals(0, device.minPosition)
        assertEquals(HeatingMode.MANUAL, manual.mode)
    }

    @Test
    fun `client retries once when unreachable`() = runTest {
        val radio = FakeBleRadio(device).apply { connectFailures = 1 }
        ShellyValveClient(radio, ValveClientTiming(pollIntervalMs = 1)).readStatus(ADDRESS)
        assertEquals(2, radio.connects)
        radio.connectFailures = 2
        assertFailsWith<ValveException> { ShellyValveClient(radio, ValveClientTiming(pollIntervalMs = 1)).readStatus(ADDRESS) }
    }

    @Test
    fun `client repeats a command when the link breaks`() = runTest {
        val radio = FakeBleRadio(device)
        val client = ShellyValveClient(radio, ValveClientTiming(pollIntervalMs = 1))
        device.dropMethod = "TRV.GetStatus"
        device.drops = 1
        assertEquals(24.0, client.setTarget(ADDRESS, 24.0).targetCelsius)
        assertEquals(2, radio.connects)
        assertEquals(
            listOf("TRV.SetConfig", "TRV.SetTarget", "TRV.SetConfig", "TRV.SetTarget", "TRV.GetStatus", "TRV.GetConfig"),
            device.calls,
        )

        device.drops = 2
        assertEquals(ValveError.UNREACHABLE, assertFailsWith<ValveException> { client.readStatus(ADDRESS) }.error)
        assertEquals(4, radio.connects)
        assertTrue(radio.lastLink!!.closed)
    }

    @Test
    fun `calibration is not repeated once the motor may have started`() = runTest {
        val radio = FakeBleRadio(device)
        val client = ShellyValveClient(radio, ValveClientTiming(pollIntervalMs = 1))
        device.dropMethod = "TRV.Calibrate"
        device.drops = 1
        assertFailsWith<ValveException> { client.calibrate(ADDRESS) }
        assertEquals(0, device.calibrations)
        assertEquals(1, radio.connects)

        radio.connectFailures = 1
        client.calibrate(ADDRESS)
        assertEquals(1, device.calibrations)
    }

    @Test
    fun `the status after a calibration is read over a new connection`() = runTest {
        val radio = FakeBleRadio(device)
        val client = ShellyValveClient(radio, ValveClientTiming(pollIntervalMs = 1))
        device.dropMethod = "TRV.GetStatus"
        device.drops = 1

        client.calibrate(ADDRESS)

        assertEquals(1, device.calibrations)
        assertEquals(3, radio.connects)
        assertTrue(radio.lastLink!!.closed)
    }

    @Test
    fun `client times out and reports protocol problems`() = runTest {
        device.silent = true
        val timeout = assertFailsWith<ValveException> {
            ShellyValveClient(FakeBleRadio(device), ValveClientTiming(sessionTimeoutMs = 50, pollIntervalMs = 10)).readStatus(ADDRESS)
        }
        assertEquals(ValveError.UNREACHABLE, timeout.error)
        val bluetoothOff = assertFailsWith<ValveException> {
            ShellyValveClient(UnavailableBleRadio("off")).readStatus(ADDRESS)
        }
        assertEquals(ValveError.BLUETOOTH_UNAVAILABLE, bluetoothOff.error)
    }
}

class AdvertisementsTest {

    @Test
    fun `bthome battery is parsed`() {
        assertEquals(87, BthomeBatteryParser.batteryPercent(byteArrayOf(0x40, 0x00, 0x05, 0x01, 87)))
        assertEquals(50, BthomeBatteryParser.batteryPercent(byteArrayOf(0x40, 0x54, 0x01, 0x09, 0x01, 50)))
        assertNull(BthomeBatteryParser.batteryPercent(byteArrayOf()))
        assertNull(BthomeBatteryParser.batteryPercent(byteArrayOf(0x41, 0x01, 50)))
        assertNull(BthomeBatteryParser.batteryPercent(byteArrayOf(0x20, 0x01, 50)))
        assertNull(BthomeBatteryParser.batteryPercent(byteArrayOf(0x40, 0x7F, 1)))
        assertNull(BthomeBatteryParser.batteryPercent(byteArrayOf(0x40, 0x01, 120)))
        assertNull(BthomeBatteryParser.batteryPercent(byteArrayOf(0x40, 0x00, 0x01)))
        val ad = BleAdvertisement(ADDRESS, null, null, emptySet(), mapOf(BleIds.BTHOME_SERVICE_UUID.uppercase() to byteArrayOf(0x40, 0x01, 40)))
        assertEquals(40, BthomeBatteryParser.batteryPercent(ad))
        assertNull(BthomeBatteryParser.batteryPercent(BleAdvertisement(ADDRESS, null, null, emptySet(), emptyMap())))
    }

    @Test
    fun `candidates are merged and sorted`() {
        val candidates = ValveCandidates.from(
            listOf(
                BleAdvertisement("aa:aa:aa:aa:aa:01", null, -80, setOf(BleIds.SHELLY_MANUFACTURER_ID), emptyMap()),
                BleAdvertisement("AA:AA:AA:AA:AA:02", "SBTR-EU", -70, emptySet(), emptyMap()),
                BleAdvertisement("AA:AA:AA:AA:AA:02", null, -60, emptySet(), emptyMap()),
                BleAdvertisement("AA:AA:AA:AA:AA:03", "Phone", -40, emptySet(), emptyMap()),
                BleAdvertisement("AA:AA:AA:AA:AA:04", "My TRV", null, emptySet(), emptyMap()),
            ),
        )
        assertEquals(
            listOf(
                ValveCandidateDto("AA:AA:AA:AA:AA:02", "SBTR-EU", -60, true),
                ValveCandidateDto("AA:AA:AA:AA:AA:04", "My TRV", null, true),
                ValveCandidateDto("AA:AA:AA:AA:AA:01", null, -80, false),
            ),
            candidates,
        )
        assertEquals(ADDRESS, ValveCandidates.normalizeAddress(" aa:bb:cc:dd:ee:ff "))
        assertNull(ValveCandidates.normalizeAddress("AA:BB"))
    }

    @Test
    fun `unavailable radio`() = runTest {
        val radio = UnavailableBleRadio("off")
        assertTrue(!radio.available)
        assertFailsWith<ValveException> { radio.scan(1) }
        assertFailsWith<ValveException> { radio.pair(ADDRESS) }
        radio.remove(ADDRESS)
        radio.close()
    }
}
