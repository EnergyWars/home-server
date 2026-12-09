package com.wafflehq.lightdeck.data.widget

import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.lightdeck.testutil.ThermostatHarness
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.lightdeck.domain.trv.TrvTemperature
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.lightdeck.data.trv.TrvSettingsRepository
import com.wafflehq.lightdeck.domain.trv.TrvDevice
import com.wafflehq.lightdeck.domain.widget.HeatingWidgetState
import com.wafflehq.lightdeck.testutil.FakeHeatingHost
import com.wafflehq.lightdeck.testutil.FakeHeatingScheduler
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.FakeTrvRadio
import com.wafflehq.lightdeck.testutil.TRV_ADDRESS
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HeatingWidgetSyncTest {

    private val radio = FakeTrvRadio()
    private val settings = TrvSettingsRepository(FakePreferencesDataStore())
    private val store = HeatingWidgetStore(FakePreferencesDataStore())
    private val host = FakeHeatingHost()
    private val scheduler = FakeHeatingScheduler()
    private val listener = HeatingWidgetListener(store, host) { NOW }
    private val harness = ThermostatHarness(radio, listener, settings)
    private val controller = HeatingWidgetController(harness.directory, store, host, scheduler, harness.settings)
    private val task = HeatingWidgetTask(harness.directory, harness.client, store, host)

    private suspend fun configured(target: Double = 21.0) {
        settings.save(TrvDevice(TRV_ADDRESS, "Bath"))
        store.recordStatus(ValveStatusDto(19.5, target, 40, false), NOW)
    }

    @Test
    fun `quick taps are collected into one command`() = runTest {
        configured()

        launch { controller.onWarmer() }
        launch { controller.onWarmer() }
        advanceUntilIdle()

        assertEquals(22.0, store.current().pendingTarget)
        assertEquals(listOf("send"), scheduler.calls)
        assertEquals(2, host.refreshes)
    }

    @Test
    fun `a stage replaces a pending target and is sent to the thermostat`() = runTest {
        configured()
        store.requestTarget(23.0)

        controller.onStage(HeatingStage.TWO)

        assertEquals(2, store.current().pendingStage)
        assertNull(store.current().pendingTarget)
        assertEquals(listOf("send"), scheduler.calls)

        task.send()

        assertNull(store.current().pendingStage)
    }

    @Test
    fun `a lock only lets the heating be switched off`() = runTest {
        configured()
        store.recordFailure(ValveError.LOCKED)

        controller.onStage(HeatingStage.TWO)
        assertNull(store.current().pendingStage)

        controller.onStage(HeatingStage.ZERO)
        assertEquals(0, store.current().pendingStage)
    }

    @Test
    fun `colder lowers the target`() = runTest {
        configured()

        controller.onColder()

        assertEquals(20.5, store.current().pendingTarget)
        assertEquals(listOf("send"), scheduler.calls)
    }

    @Test
    fun `taps are ignored at the limit and without confirmed values`() = runTest {
        configured(target = 30.0)
        controller.onWarmer()
        store.recordFailure(ValveError.UNREACHABLE)
        controller.onColder()
        controller.onBoost()

        assertTrue(scheduler.calls.isEmpty())
        assertNull(store.current().pendingTarget)
        assertNull(store.current().pendingBoost)
    }

    @Test
    fun `boost toggles at once and refresh is delegated`() = runTest {
        configured()

        controller.onBoost()
        controller.onBoost()
        controller.onRefresh()

        assertEquals(false, store.current().pendingBoost)
        assertEquals(listOf("send", "send", "refresh"), scheduler.calls)
    }

    @Test
    fun `send transmits pending commands and stores the confirmed state`() = runTest {
        configured()
        store.requestTarget(22.5)
        store.requestBoost(true)

        task.send()

        assertEquals(22.5, radio.thermostat.target, 0.0)
        assertTrue(radio.thermostat.boost)
        val state = store.current()
        assertNull(state.pendingTarget)
        assertNull(state.pendingBoost)
        assertEquals(22.5, state.targetCelsius)
        assertTrue(state.boostActive)
    }

    @Test
    fun `send stops a boost`() = runTest {
        configured()
        radio.thermostat.boost = true
        store.requestBoost(false)

        task.send()

        assertTrue("TRV.ClearBoost" in radio.thermostat.methods)
    }

    @Test
    fun `send without pending commands does not connect`() = runTest {
        configured()

        task.send()

        assertEquals(0, radio.connectAttempts)
    }

    @Test
    fun `a failed command is dropped and the failure kept`() = runTest {
        configured()
        store.requestTarget(22.5)
        radio.connectError = ValveException(ValveError.BLUETOOTH_OFF)

        task.send()

        assertEquals(ValveError.BLUETOOTH_OFF, store.current().failure)
        assertNull(store.current().pendingTarget)
    }

    @Test
    fun `a command tapped while sending stays pending`() = runTest {
        configured()
        store.requestTarget(22.5)
        var tapped = false
        host.onRefresh = {
            if (!tapped) {
                tapped = true
                store.requestTarget(23.0)
            }
        }

        task.send()

        assertEquals(23.0, store.current().pendingTarget)
    }

    @Test
    fun `refresh reads the status or sends what is pending`() = runTest {
        configured()
        task.refresh()
        assertEquals(listOf("TRV.GetStatus", "TRV.GetConfig"), radio.thermostat.methods)

        store.requestTarget(23.0)
        task.refresh()
        assertEquals(23.0, radio.thermostat.target, 0.0)
    }

    @Test
    fun `periodic runs only with a placed widget`() = runTest {
        configured()
        host.placed = false
        task.periodic()
        assertEquals(0, radio.connectAttempts)

        host.placed = true
        task.periodic()
        assertEquals(1, radio.connectAttempts)
    }

    @Test
    fun `without a thermostat the widget state is cleared`() = runTest {
        store.requestTarget(22.0)
        task.send()
        task.refresh()

        assertEquals(HeatingWidgetState(), store.current())
        assertEquals(0, radio.connectAttempts)
    }

    @Test
    fun `plus in stage mode returns to the remembered temperature`() = runTest {
        configured()
        harness.settings.rememberComfortTarget(TRV_ADDRESS, 22.5)
        store.recordStatus(ValveStatusDto(19.5, 4.0, 35, false, minValvePercent = 35), NOW)

        controller.onWarmer()

        assertEquals(22.5, store.current().pendingTarget)
    }

    @Test
    fun `minus in stage mode goes to frost protection`() = runTest {
        configured()
        harness.settings.rememberComfortTarget(TRV_ADDRESS, 22.5)
        store.recordStatus(ValveStatusDto(19.5, 4.0, 35, false, minValvePercent = 35), NOW)

        controller.onColder()

        assertEquals(TrvTemperature.MIN_CELSIUS, store.current().pendingTarget)
    }

    @Test
    fun `sending records the last known battery level`() = runTest {
        configured()
        harness.settings.rememberBattery(TRV_ADDRESS, 42)

        task.refresh()

        assertEquals(42, store.current().batteryPercent)
    }

    @Test
    fun `the listener stores the battery level`() = runTest {
        listener.onBattery(64)

        assertEquals(64, store.current().batteryPercent)
        assertEquals(1, host.refreshes)
    }

    @Test
    fun `the listener refreshes the widgets only for a new room temperature`() = runTest {
        listener.onRoomTemperature(null)
        listener.onRoomTemperature(22.5)
        listener.onRoomTemperature(22.5)

        assertEquals(22.5, store.current().roomCelsius)
        assertEquals(1, host.refreshes)
    }

    @Test
    fun `the listener keeps the widgets up to date`() = runTest {
        listener.onStatus(ValveStatusDto(18.0, 20.0, 10, false))
        assertEquals(NOW, store.current().updatedAt)
        listener.onFailure(ValveError.PROTOCOL)
        assertEquals(ValveError.PROTOCOL, store.current().failure)
        listener.onDeviceChanged()
        listener.onRemoved()

        assertEquals(HeatingWidgetState(), store.current())
        assertEquals(4, host.refreshes)
    }

    private companion object {
        const val NOW = 5_000L
    }
}
