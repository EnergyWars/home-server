package com.wafflehq.lightdeck.ui.heating

import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.homeserver.shared.model.HeatingMode
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.lightdeck.data.connection.ConnectionMode
import com.wafflehq.lightdeck.data.trv.TrvScanMode
import com.wafflehq.lightdeck.data.trv.TrvSettingsRepository
import com.wafflehq.lightdeck.domain.trv.TrvCandidate
import com.wafflehq.lightdeck.domain.trv.TrvDevice
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.FakeTrvRadio
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.RecordingTrvListener
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lightdeck.testutil.TRV_ADDRESS
import com.wafflehq.lightdeck.testutil.TestServerConnection
import com.wafflehq.lightdeck.testutil.ThermostatHarness
import com.wafflehq.lightdeck.testutil.trvAdvertisement
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HeatingViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val radio = FakeTrvRadio()
    private val settings = TrvSettingsRepository(FakePreferencesDataStore())
    private val candidate = TrvCandidate(TRV_ADDRESS, "SBTR-001AEU", -60, true)

    private val listener = RecordingTrvListener()

    private val harness by lazy { ThermostatHarness(radio, listener, settings) }

    private fun viewModel() = HeatingViewModel(radio, harness.client, settings, harness.directory, harness.api, harness.locks)

    @Test
    fun `pairing and removing keep listeners informed`() = runTest {
        val viewModel = viewModel()
        viewModel.pair(candidate)
        advanceUntilIdle()
        viewModel.remove()
        advanceUntilIdle()

        assertEquals(listOf("status:21.0", "changed", "removed"), listener.events)
    }

    private suspend fun TestScope.pairedViewModel(): HeatingViewModel {
        settings.save(TrvDevice(TRV_ADDRESS, "Bath"))
        val viewModel = viewModel()
        viewModel.refresh()
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun `without a saved device the pairing state is shown`() = runTest {
        val state = viewModel().also { advanceUntilIdle() }.uiState.value

        assertFalse(state.loading)
        assertNull(state.device)
        assertNull(state.shownTarget)
    }

    @Test
    fun `search collects candidates and ends by itself`() = runTest {
        val viewModel = viewModel()
        viewModel.startSearch()
        runCurrent()
        radio.advertisements.emit(trvAdvertisement())
        runCurrent()

        assertTrue(viewModel.uiState.value.searching)
        assertEquals(listOf(candidate), viewModel.uiState.value.candidates)
        assertEquals(listOf(TrvScanMode.DISCOVERY), radio.scanModes)

        advanceTimeBy(HeatingViewModel.SEARCH_DURATION_MS + 1)
        runCurrent()
        assertFalse(viewModel.uiState.value.searching)
        assertTrue(viewModel.uiState.value.searched)
    }

    @Test
    fun `server search keeps an unknown signal strength unknown`() = runTest {
        val api = FakeHomeServerApi().apply { candidates = listOf(ServerTestData.candidate.copy(rssi = null)) }
        val server = ThermostatHarness(radio, listener, settings, api, ConnectionMode.AUTO, TestServerConnection)
        val viewModel = HeatingViewModel(radio, server.client, settings, server.directory, api, server.locks)
        advanceUntilIdle()

        viewModel.startSearch()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.candidates.single().rssi)
    }

    @Test
    fun `search can be stopped`() = runTest {
        val viewModel = viewModel()
        viewModel.startSearch()
        viewModel.stopSearch()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.searching)
        assertFalse(viewModel.uiState.value.searched)
    }

    @Test
    fun `search errors are shown`() = runTest {
        radio.scanError = ValveException(ValveError.BLUETOOTH_OFF)
        val viewModel = viewModel()
        viewModel.startSearch()
        advanceUntilIdle()

        assertEquals(TrvFailure(ValveError.BLUETOOTH_OFF), viewModel.uiState.value.failure)
        assertFalse(viewModel.uiState.value.searching)
        assertFalse(viewModel.uiState.value.searched)
    }

    @Test
    fun `pairing bonds verifies and saves the device`() = runTest {
        val viewModel = viewModel()
        viewModel.pair(candidate)
        advanceUntilIdle()

        assertEquals(listOf(TRV_ADDRESS), radio.bonded)
        assertEquals(TrvDevice(TRV_ADDRESS, "SBTR-001AEU"), settings.device.first())
        assertEquals(21.0, viewModel.uiState.value.shownTarget)
        assertNull(viewModel.uiState.value.pairingAddress)
    }

    @Test
    fun `unnamed devices are saved with their address`() = runTest {
        viewModel().pair(candidate.copy(name = null))
        advanceUntilIdle()

        assertEquals(TrvDevice(TRV_ADDRESS, TRV_ADDRESS), settings.device.first())
    }

    @Test
    fun `failed pairing or verification saves nothing`() = runTest {
        radio.bondError = ValveException(ValveError.PAIRING_FAILED)
        val viewModel = viewModel()
        viewModel.pair(candidate)
        advanceUntilIdle()
        assertEquals(ValveError.PAIRING_FAILED, viewModel.uiState.value.failure?.error)

        radio.bondError = null
        radio.connectError = ValveException(ValveError.UNREACHABLE, "gatt")
        viewModel.pair(candidate)
        advanceUntilIdle()

        assertEquals(TrvFailure(ValveError.UNREACHABLE, "gatt"), viewModel.uiState.value.failure)
        assertNull(viewModel.uiState.value.pairingAddress)
        assertNull(settings.device.first())
    }

    @Test
    fun `watching reads the status and the advertised battery`() = runTest {
        settings.save(TrvDevice(TRV_ADDRESS, "Bath"))
        val viewModel = viewModel()
        val job = launch { viewModel.watch() }
        advanceUntilIdle()
        radio.advertisements.emit(trvAdvertisement(bthome = byteArrayOf(0x40, 0x01, 77)))
        radio.advertisements.emit(trvAdvertisement(address = "other", bthome = byteArrayOf(0x40, 0x01, 3)))
        radio.advertisements.emit(trvAdvertisement())
        runCurrent()

        assertEquals(77, viewModel.uiState.value.batteryPercent)
        assertEquals(listOf(TrvScanMode.MONITORING), radio.scanModes)
        assertEquals(19.5, viewModel.uiState.value.status?.currentCelsius)
        job.cancel()
    }

    @Test
    fun `watching reports scan errors`() = runTest {
        settings.save(TrvDevice(TRV_ADDRESS, "Bath"))
        radio.scanError = ValveException(ValveError.PERMISSION_MISSING)
        val viewModel = viewModel()
        val job = launch { viewModel.watch() }
        advanceUntilIdle()

        assertEquals(ValveError.PERMISSION_MISSING, viewModel.uiState.value.shownFailure?.error)
        viewModel.toggleBoost()
        advanceUntilIdle()
        assertEquals(ValveError.PERMISSION_MISSING, viewModel.uiState.value.shownFailure?.error)
        job.cancel()
    }

    @Test
    fun `refreshing restarts a failed battery scan`() = runTest {
        settings.save(TrvDevice(TRV_ADDRESS, "Bath"))
        radio.scanError = ValveException(ValveError.BLUETOOTH_OFF)
        val viewModel = viewModel()
        val job = launch { viewModel.watch() }
        advanceUntilIdle()

        radio.scanError = null
        viewModel.refresh()
        advanceUntilIdle()
        radio.advertisements.emit(trvAdvertisement(bthome = byteArrayOf(0x40, 0x01, 66)))
        runCurrent()

        assertEquals(66, viewModel.uiState.value.batteryPercent)
        assertNull(viewModel.uiState.value.shownFailure)
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(2, radio.scanStarts)
        job.cancel()
    }

    @Test
    fun `leaving the page stops a running search`() = runTest {
        val viewModel = viewModel()
        val job = launch { viewModel.watch() }
        viewModel.startSearch()
        runCurrent()

        job.cancel()
        runCurrent()

        assertFalse(viewModel.uiState.value.searching)
    }

    @Test
    fun `pairing while watching reads the status only once`() = runTest {
        val viewModel = viewModel()
        val job = launch { viewModel.watch() }
        runCurrent()

        viewModel.pair(candidate)
        advanceUntilIdle()

        assertEquals(1, radio.links.size)
        job.cancel()
    }

    @Test
    fun `errors of a removed device are not shown`() = runTest {
        val viewModel = pairedViewModel()
        radio.connectError = ValveException(ValveError.UNREACHABLE)

        viewModel.refresh()
        viewModel.remove()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.failure)
    }

    @Test
    fun `a stage hides the temperature and plus returns to the previous one`() = runTest {
        val viewModel = pairedViewModel()

        viewModel.selectStage(HeatingStage.FOUR)
        assertEquals(HeatingMode.STAGE, viewModel.uiState.value.mode)
        assertEquals(HeatingStage.FOUR, viewModel.uiState.value.shownStage)
        advanceUntilIdle()
        assertEquals(50, radio.thermostat.minPosition)
        assertEquals(4.0, radio.thermostat.target, 0.0)
        assertNull(viewModel.uiState.value.pendingStage)

        viewModel.warmer()
        assertEquals(HeatingMode.TEMPERATURE, viewModel.uiState.value.mode)
        assertNull(viewModel.uiState.value.shownStage)
        assertEquals(21.0, viewModel.uiState.value.shownTarget)
        advanceUntilIdle()
        assertEquals(0, radio.thermostat.minPosition)
        assertEquals(21.0, radio.thermostat.target, 0.0)
    }

    @Test
    fun `the valve position is read again after a stage until it arrived`() = runTest {
        val viewModel = pairedViewModel()
        radio.thermostat.methods.clear()

        viewModel.selectStage(HeatingStage.FOUR)
        advanceTimeBy(1_000)
        runCurrent()
        radio.thermostat.valve = 50
        advanceUntilIdle()

        assertEquals(50, viewModel.uiState.value.status?.valvePercent)
        assertEquals(2, radio.thermostat.methods.count { it == "TRV.GetStatus" })
    }

    @Test
    fun `leaving a stage reads the valve again until it moved`() = runTest {
        val viewModel = pairedViewModel()
        viewModel.selectStage(HeatingStage.FOUR)
        advanceUntilIdle()
        radio.thermostat.methods.clear()

        viewModel.colder()
        assertEquals(4.0, viewModel.uiState.value.pendingTarget)
        advanceTimeBy(HeatingViewModel.TARGET_DEBOUNCE_MS + 500)
        runCurrent()
        assertEquals(0, radio.thermostat.minPosition)
        assertEquals(4.0, radio.thermostat.target, 0.0)
        radio.thermostat.valve = 10
        advanceUntilIdle()

        assertEquals(10, viewModel.uiState.value.status?.valvePercent)
        assertEquals(2, radio.thermostat.methods.count { it == "TRV.GetStatus" })
    }

    @Test
    fun `following the valve gives up after a few reads`() = runTest {
        val viewModel = pairedViewModel()
        radio.thermostat.methods.clear()

        viewModel.selectStage(HeatingStage.FIVE)
        advanceUntilIdle()

        val reads = radio.thermostat.methods.count { it == "TRV.GetStatus" }
        assertEquals(1 + HeatingViewModel.VALVE_FOLLOW_UP_DELAYS_MS.size, reads)
    }

    @Test
    fun `a failed stage change is not followed up`() = runTest {
        val viewModel = pairedViewModel()
        radio.connectError = ValveException(ValveError.UNREACHABLE)
        radio.connectAttempts = 0

        viewModel.selectStage(HeatingStage.TWO)
        advanceUntilIdle()

        assertEquals(2, radio.connectAttempts)
    }

    @Test
    fun `choosing a stage cancels a waiting temperature change`() = runTest {
        val viewModel = pairedViewModel()

        viewModel.warmer()
        viewModel.selectStage(HeatingStage.ONE)
        advanceUntilIdle()

        assertEquals(4.0, radio.thermostat.target, 0.0)
        assertEquals(15, radio.thermostat.minPosition)
        assertNull(viewModel.uiState.value.pendingTarget)
    }

    @Test
    fun `without a thermostat no stage can be chosen`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.selectStage(HeatingStage.TWO)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.mode)
        assertEquals(0, radio.connectAttempts)
    }

    @Test
    fun `the last battery level is shown right away`() = runTest {
        settings.rememberBattery(TRV_ADDRESS, 55)
        settings.save(TrvDevice(TRV_ADDRESS, "Bath"))

        val viewModel = viewModel()
        advanceUntilIdle()

        assertEquals(55, viewModel.uiState.value.batteryPercent)
    }

    @Test
    fun `quick temperature taps are sent once`() = runTest {
        val viewModel = pairedViewModel()
        radio.thermostat.methods.clear()

        viewModel.warmer()
        viewModel.warmer()
        viewModel.warmer()
        viewModel.colder()
        assertEquals(22.0, viewModel.uiState.value.shownTarget)
        advanceUntilIdle()

        assertEquals(
            listOf("TRV.SetConfig", "TRV.SetTarget", "TRV.GetStatus", "TRV.GetConfig"),
            radio.thermostat.methods,
        )
        assertEquals(22.0, radio.thermostat.target, 0.0)
        assertNull(viewModel.uiState.value.pendingTarget)
        assertFalse(viewModel.uiState.value.busy)
    }

    @Test
    fun `a failed temperature change returns to the last known value`() = runTest {
        val viewModel = pairedViewModel()
        radio.connectError = ValveException(ValveError.UNREACHABLE)

        viewModel.warmer()
        advanceUntilIdle()

        assertEquals(21.0, viewModel.uiState.value.shownTarget)
        assertEquals(ValveError.UNREACHABLE, viewModel.uiState.value.failure?.error)
    }

    @Test
    fun `boost toggles with the current state`() = runTest {
        val viewModel = pairedViewModel()

        viewModel.toggleBoost()
        advanceUntilIdle()
        assertEquals(true, viewModel.uiState.value.status?.boostActive)

        viewModel.toggleBoost()
        advanceUntilIdle()
        assertEquals(false, viewModel.uiState.value.status?.boostActive)
    }

    @Test
    fun `actions without device or status do nothing`() = runTest {
        val viewModel = viewModel()
        viewModel.refresh()
        viewModel.warmer()
        viewModel.toggleBoost()
        advanceUntilIdle()

        assertTrue(radio.links.isEmpty())
    }

    @Test
    fun `removing the device resets the state`() = runTest {
        val viewModel = pairedViewModel()

        viewModel.remove()
        advanceUntilIdle()

        assertNull(settings.device.first())
        assertNull(viewModel.uiState.value.device)
        assertNull(viewModel.uiState.value.status)
    }

    @Test
    fun `denied permissions are shown`() = runTest {
        val viewModel = viewModel()
        viewModel.permissionDenied()

        assertEquals(ValveError.PERMISSION_MISSING, viewModel.uiState.value.failure?.error)
    }

    @Test
    fun `loading the calibration shows the stored offset`() = runTest {
        radio.thermostat.offset = -2.0
        val viewModel = pairedViewModel()

        viewModel.loadCalibration()
        advanceUntilIdle()

        assertEquals(-2.0, viewModel.uiState.value.temperatureOffset!!, 0.0)
        assertEquals(17.5, viewModel.uiState.value.status?.currentCelsius!!, 0.0)
        assertFalse(viewModel.uiState.value.busy)
    }

    @Test
    fun `setting the offset corrects the measured temperature`() = runTest {
        radio.thermostat.current = 26.8
        val viewModel = pairedViewModel()

        viewModel.setTemperatureOffset(-3.8)
        advanceUntilIdle()

        assertEquals(-3.8, radio.thermostat.offset, 0.0)
        assertEquals(-3.8, viewModel.uiState.value.temperatureOffset!!, 0.0)
        assertEquals(23.0, viewModel.uiState.value.status?.currentCelsius!!, 1e-9)
        assertEquals(listOf("status:21.0", "status:21.0"), listener.events)
    }

    @Test
    fun `a failed offset change is shown and keeps the old offset`() = runTest {
        val viewModel = pairedViewModel()
        viewModel.loadCalibration()
        advanceUntilIdle()
        radio.connectError = ValveException(ValveError.UNREACHABLE)

        viewModel.setTemperatureOffset(-3.0)
        advanceUntilIdle()

        assertEquals(0.0, viewModel.uiState.value.temperatureOffset!!, 0.0)
        assertEquals(ValveError.UNREACHABLE, viewModel.uiState.value.failure?.error)
    }

    @Test
    fun `the offset is forgotten with the device`() = runTest {
        val viewModel = pairedViewModel()
        viewModel.loadCalibration()
        advanceUntilIdle()

        viewModel.remove()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.temperatureOffset)
    }

    @Test
    fun `calibration without device does nothing`() = runTest {
        val viewModel = viewModel()
        viewModel.loadCalibration()
        viewModel.setTemperatureOffset(-1.0)
        advanceUntilIdle()

        assertTrue(radio.links.isEmpty())
    }

    @Test
    fun `valve calibration is started and announced`() = runTest {
        radio.thermostat.errors = listOf("not_calibrated")
        val viewModel = pairedViewModel()

        viewModel.calibrateValve()
        advanceUntilIdle()

        assertTrue("TRV.Calibrate" in radio.thermostat.methods)
        assertTrue(viewModel.uiState.value.valveCalibrationStarted)
        assertTrue(viewModel.uiState.value.status!!.issues.isEmpty())
        assertFalse(viewModel.uiState.value.busy)
    }

    @Test
    fun `a failed valve calibration is shown and not announced`() = runTest {
        val viewModel = pairedViewModel()
        radio.connectError = ValveException(ValveError.UNREACHABLE)

        viewModel.calibrateValve()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.valveCalibrationStarted)
        assertEquals(ValveError.UNREACHABLE, viewModel.uiState.value.failure?.error)
    }

    @Test
    fun `the calibration notice is forgotten with the device`() = runTest {
        val viewModel = pairedViewModel()
        viewModel.calibrateValve()
        advanceUntilIdle()

        viewModel.remove()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.valveCalibrationStarted)
    }

    @Test
    fun `valve calibration without device does nothing`() = runTest {
        val viewModel = viewModel()
        viewModel.calibrateValve()
        advanceUntilIdle()

        assertTrue(radio.links.isEmpty())
        assertFalse(viewModel.uiState.value.valveCalibrationStarted)
    }

    @Test
    fun `server thermostat can additionally be paired with the phone`() = runTest {
        val api = FakeHomeServerApi().apply { valveList = listOf(ServerTestData.valve.copy(address = TRV_ADDRESS)) }
        val server = ThermostatHarness(radio, listener, settings, api, ConnectionMode.AUTO, TestServerConnection)
        val viewModel = HeatingViewModel(radio, server.client, settings, server.directory, api, server.locks)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.canPairPhone)

        viewModel.pairPhone()
        runCurrent()
        radio.advertisements.emit(trvAdvertisement())
        advanceUntilIdle()

        assertEquals(listOf(TRV_ADDRESS), radio.bonded)
        assertEquals(TRV_ADDRESS, settings.device.first()?.address)
        assertFalse(viewModel.uiState.value.canPairPhone)
        assertNull(viewModel.uiState.value.pairingAddress)
    }

    @Test
    fun `phone pairing fails when the thermostat is not found`() = runTest {
        val api = FakeHomeServerApi().apply { valveList = listOf(ServerTestData.valve.copy(address = TRV_ADDRESS)) }
        val server = ThermostatHarness(radio, listener, settings, api, ConnectionMode.AUTO, TestServerConnection)
        val viewModel = HeatingViewModel(radio, server.client, settings, server.directory, api, server.locks)
        advanceUntilIdle()

        viewModel.pairPhone()
        advanceUntilIdle()

        assertEquals(ValveError.UNREACHABLE, viewModel.uiState.value.failure?.error)
        assertTrue(radio.bonded.isEmpty())
        assertNull(settings.device.first())
    }

    @Test
    fun `the linked room sensor provides the effective temperature`() = runTest {
        val valve = ServerTestData.valve.copy(address = TRV_ADDRESS, externalSensor = "11:22:33:44:55:66", externalCelsius = 17.5)
        val api = FakeHomeServerApi().apply { valveList = listOf(valve) }
        val server = ThermostatHarness(radio, listener, settings, api, ConnectionMode.AUTO, TestServerConnection)
        val viewModel = HeatingViewModel(radio, server.client, settings, server.directory, api, server.locks)
        advanceUntilIdle()

        assertEquals(17.5, viewModel.uiState.value.effectiveCelsius)
        assertEquals(17.5, server.directory.roomTemperature(TRV_ADDRESS))

        api.valveList = listOf(valve.copy(externalSensor = null, externalCelsius = null))
        server.directory.refresh()
        advanceUntilIdle()
        assertNull(server.directory.roomTemperature(TRV_ADDRESS))
        assertEquals(viewModel.uiState.value.status?.currentCelsius, viewModel.uiState.value.effectiveCelsius)
    }

    @Test
    fun `climate refresh updates the server valve status`() = runTest {
        val valve = ServerTestData.valve.copy(address = TRV_ADDRESS)
        val api = FakeHomeServerApi().apply { valveList = listOf(valve) }
        val server = ThermostatHarness(radio, listener, settings, api, ConnectionMode.AUTO, TestServerConnection)
        val viewModel = HeatingViewModel(radio, server.client, settings, server.directory, api, server.locks)
        advanceUntilIdle()

        api.valveList = listOf(valve.copy(status = valve.status?.copy(valvePercent = 77)))
        viewModel.refreshClimate()
        advanceUntilIdle()

        assertEquals(77, viewModel.uiState.value.status?.valvePercent)
    }

    @Test
    fun `clock of the thermostat is set over bluetooth`() = runTest {
        val viewModel = pairedViewModel()

        viewModel.syncClock()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.clockSynced)
        assertTrue("Sys.SetTime" in radio.thermostat.methods)
    }
}
