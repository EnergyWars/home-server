package com.wafflehq.lightdeck.data.trv

import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.shared.model.ErrorCodes
import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.data.connection.ConnectionMode
import com.wafflehq.lightdeck.data.connection.ControlRoute
import com.wafflehq.lightdeck.domain.trv.TrvDevice
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.FakeTrvRadio
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.RecordingTrvListener
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lightdeck.testutil.TRV_ADDRESS
import com.wafflehq.lightdeck.testutil.TestServerConnection
import com.wafflehq.lightdeck.testutil.ThermostatHarness
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ThermostatRoutingTest {

    @get:Rule
    val main = MainDispatcherRule()

    private val radio = FakeTrvRadio()
    private val listener = RecordingTrvListener()
    private val valve = ServerTestData.VALVE_ADDRESS

    private fun harness(mode: ConnectionMode = ConnectionMode.AUTO) =
        ThermostatHarness(radio, listener, mode = mode, server = TestServerConnection)

    private suspend fun failure(block: suspend () -> Unit): ValveException =
        runCatching { block() }.exceptionOrNull() as ValveException

    @Test
    fun `phone thermostats are controlled over bluetooth`() = runTest {
        val harness = ThermostatHarness(radio, listener)
        harness.settings.save(TrvDevice(TRV_ADDRESS, "Bath"))

        assertEquals(22.0, harness.client.setTarget(TRV_ADDRESS, 22.0).targetCelsius)
        assertTrue(harness.client.startBoost(TRV_ADDRESS, 600).boostActive)
        assertFalse(harness.client.stopBoost(TRV_ADDRESS).boostActive)
        assertEquals(0.0, harness.client.readCalibration(TRV_ADDRESS).offsetCelsius, 0.0)
        assertEquals(1.5, harness.client.setTemperatureOffset(TRV_ADDRESS, 1.5).offsetCelsius, 0.0)
        assertEquals(21.0, harness.client.readStatus(TRV_ADDRESS).currentCelsius)
        harness.client.calibrateValve(TRV_ADDRESS)
        assertTrue("TRV.Calibrate" in radio.thermostat.methods)
        assertTrue(harness.api.calls.none { it.startsWith("setValveTarget") || it.startsWith("calibrateValve") })
        assertEquals(7, listener.events.size)
    }

    @Test
    fun `server thermostats are controlled through the server and update the directory`() = runTest {
        val harness = harness()
        assertTrue(harness.directory.refresh())

        assertEquals(21.5, harness.client.setTarget(valve, 21.5).targetCelsius)
        harness.client.startBoost(valve, 600)
        harness.client.stopBoost(valve)
        harness.client.readStatus(valve)
        harness.client.calibrateValve(valve)
        harness.api.valveList = listOf(ServerTestData.valve.copy(temperatureOffset = 0.5))
        assertEquals(0.5, harness.client.readCalibration(valve).offsetCelsius, 0.0)
        assertEquals(-1.0, harness.client.setTemperatureOffset(valve, -1.0).offsetCelsius, 0.0)

        assertTrue(harness.api.calls.containsAll(listOf("setValveTarget($valve,21.5)", "startBoost($valve,600)", "stopBoost($valve)", "refreshValve($valve)", "readOffset($valve)", "setOffset($valve,-1.0)", "calibrateValve($valve)")))
        assertEquals(-1.0, harness.directory.current().first { it.device.address == valve }.serverValve?.temperatureOffset)
    }

    @Test
    fun `a thermostat known to both is controlled over bluetooth first`() = runTest {
        val harness = harness()
        harness.settings.save(TrvDevice(valve, "Bedroom"))
        harness.directory.refresh()
        assertEquals(setOf(ControlRoute.SERVER, ControlRoute.DIRECT), harness.directory.routesFor(valve))

        assertEquals(23.0, harness.client.setTarget(valve, 23.0).targetCelsius)

        assertEquals(23.0, radio.thermostat.target, 0.0)
        assertTrue(harness.api.calls.none { it.startsWith("setValveTarget") })
    }

    @Test
    fun `without bluetooth reach the server takes over`() = runTest {
        val harness = harness()
        harness.settings.save(TrvDevice(valve, "Bedroom"))
        harness.directory.refresh()
        radio.connectError = ValveException(ValveError.UNREACHABLE)

        assertEquals(23.0, harness.client.setTarget(valve, 23.0).targetCelsius)

        assertTrue("setValveTarget($valve,23.0)" in harness.api.calls)
    }

    @Test
    fun `server rejections are reported`() = runTest {
        val harness = harness()
        harness.settings.save(TrvDevice(valve, "Bedroom"))
        harness.directory.refresh()
        radio.connectError = ValveException(ValveError.UNREACHABLE)
        harness.api.failures["setValveTarget"] = ServerException(ErrorCodes.VALIDATION)

        assertEquals(ValveError.REJECTED, failure { harness.client.setTarget(valve, 23.0) }.error)
        assertEquals(listOf("failure:REJECTED"), listener.events)
    }

    @Test
    fun `the temperature before a stage is remembered`() = runTest {
        val harness = ThermostatHarness(radio, listener)
        harness.settings.save(TrvDevice(TRV_ADDRESS, "Bath"))
        assertEquals(20.0, harness.client.comfortTarget(TRV_ADDRESS), 0.0)

        harness.client.setTarget(TRV_ADDRESS, 22.0)
        val staged = harness.client.setStage(TRV_ADDRESS, HeatingStage.TWO)

        assertEquals(HeatingStage.TWO, staged.stage)
        assertEquals(22.0, harness.client.comfortTarget(TRV_ADDRESS), 0.0)
    }

    @Test
    fun `server stages are set through the server`() = runTest {
        val harness = harness()
        harness.directory.refresh()

        harness.client.setStage(valve, HeatingStage.FIVE)

        assertTrue("setValveStage($valve,5)" in harness.api.calls)
    }

    @Test
    fun `reported battery levels are remembered and announced`() = runTest {
        val harness = ThermostatHarness(radio, listener)

        harness.client.reportBattery(TRV_ADDRESS, 33)

        assertEquals(33, harness.client.lastBattery(TRV_ADDRESS))
        assertEquals(listOf("battery:33"), listener.events)
    }

    @Test
    fun `unknown thermostats are rejected`() = runTest {
        val harness = ThermostatHarness(radio, listener)
        assertEquals(ValveError.UNKNOWN_VALVE, failure { harness.client.readStatus("11:22:33:44:55:66") }.error)
    }

    @Test
    fun `server valves without status or offset are reported as errors`() = runTest {
        val harness = harness()
        harness.api.valveList = listOf(ValveDto(valve, "Bedroom", lastError = "UNREACHABLE"))
        harness.directory.refresh()

        assertEquals(ValveError.UNREACHABLE, failure { harness.client.readStatus(valve) }.error)
        assertEquals(ValveError.PROTOCOL, failure { ServerThermostatControl(harness.api).readCalibration(valve) }.error)
    }

    @Test
    fun `server errors map to valve errors`() {
        fun map(code: String) = ServerException(code).toValveException().error
        assertEquals(ValveError.UNREACHABLE, map(ServerException.NETWORK))
        assertEquals(ValveError.UNREACHABLE, map(ErrorCodes.VALVE_UNREACHABLE))
        assertEquals(ValveError.BLUETOOTH_UNAVAILABLE, map(ErrorCodes.BLUETOOTH_UNAVAILABLE))
        assertEquals(ValveError.UNKNOWN_VALVE, map(ErrorCodes.NOT_FOUND))
        assertEquals(ValveError.PROTOCOL, map(ErrorCodes.VALVE_ERROR))
        assertEquals(ValveError.REJECTED, map(ErrorCodes.UNAUTHORIZED))
    }

    @Test
    fun `the directory merges phone and server thermostats by mode`() = runTest {
        val harness = harness()
        harness.settings.save(TrvDevice(TRV_ADDRESS, "Bath"))
        harness.directory.refresh()

        val all = harness.directory.thermostats.first { it.size == 2 }
        assertEquals(listOf(TRV_ADDRESS, valve), all.map { it.device.address })
        assertEquals(TRV_ADDRESS, harness.directory.selectedNow()?.device?.address)

        harness.directory.select(valve)
        assertEquals(valve, harness.directory.selected.first { it?.device?.address == valve }?.device?.address)

        harness.modes.value = ConnectionMode.SERVER
        assertEquals(listOf(valve), harness.directory.current().map { it.device.address })

        harness.modes.value = ConnectionMode.DIRECT
        assertEquals(listOf(TRV_ADDRESS), harness.directory.current().map { it.device.address })
        assertTrue(harness.directory.refresh())
    }

    @Test
    fun `the directory keeps server valves up to date`() = runTest {
        val harness = harness()
        harness.directory.refresh()
        harness.directory.update(ValveDto("11:22:33:44:55:66", "Kitchen"))
        harness.directory.update(ServerTestData.valve.copy(name = "Sleeping room"))
        assertEquals(listOf("Sleeping room", "Kitchen"), harness.directory.current().map { it.device.name })

        harness.directory.drop(valve)
        assertEquals(listOf("Kitchen"), harness.directory.current().map { it.device.name })
    }

    @Test
    fun `an unreachable server leaves the directory to the phone`() = runTest {
        val api = FakeHomeServerApi().apply { failures["valves"] = ServerException(ServerException.NETWORK) }
        val harness = ThermostatHarness(radio, listener, api = api, mode = ConnectionMode.AUTO, server = TestServerConnection)
        assertFalse(harness.directory.refresh())
        assertTrue(harness.directory.current().isEmpty())
        assertNull(harness.directory.selectedNow())
    }

    @Test
    fun `the client forwards device changes and removal`() = runTest {
        val harness = ThermostatHarness(radio, listener)
        harness.client.deviceChanged()
        harness.client.forget()
        assertEquals(listOf("changed", "removed"), listener.events)
    }
}
