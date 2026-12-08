package com.wafflehq.lightdeck.data.widget

import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.lightdeck.data.trv.TrvSettingsRepository
import com.wafflehq.lightdeck.domain.trv.TrvDevice
import com.wafflehq.lightdeck.domain.widget.HeatingWidgetDisplay
import com.wafflehq.lightdeck.domain.widget.HeatingWidgetState
import com.wafflehq.lightdeck.domain.widget.HeatingWidgetStatus
import com.wafflehq.lightdeck.testutil.FakeHeatingHost
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.FakeTrvRadio
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lightdeck.testutil.TRV_ADDRESS
import com.wafflehq.lightdeck.testutil.ThermostatHarness
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeatingWidgetLockTest {
    private val radio = FakeTrvRadio()
    private val settings = TrvSettingsRepository(FakePreferencesDataStore())
    private val store = HeatingWidgetStore(FakePreferencesDataStore())
    private val host = FakeHeatingHost()
    private val api = FakeHomeServerApi().apply {
        lockList = listOf(ServerTestData.heatingLock)
        activeLockIds = setOf(ServerTestData.heatingLock.id)
    }
    private val harness = ThermostatHarness(radio, HeatingWidgetListener(store, host) { 1L }, settings, api)
    private val task = HeatingWidgetTask(harness.directory, harness.client, store, host, harness.locks)

    @Test
    fun `refresh marks the widget as locked`() = runTest {
        settings.save(TrvDevice(TRV_ADDRESS, "Bath"))

        task.refresh()

        val display = HeatingWidgetDisplay.of(true, store.current())
        assertEquals(HeatingWidgetStatus.LOCKED, display.status)
        assertTrue(display.showsValues && display.canColder)
        assertFalse(display.canWarmer)
    }

    @Test
    fun `a blocked command never reaches the valve`() = runTest {
        settings.save(TrvDevice(TRV_ADDRESS, "Bath"))
        store.recordStatus(ValveStatusDto(19.0, 4.0), 1L)
        store.requestTarget(22.0)

        task.send()

        assertFalse(radio.thermostat.methods.contains("TRV.SetTarget"))
        assertEquals(ValveError.LOCKED, store.current().failure)
    }

    @Test
    fun `a lock without any values still explains itself`() {
        val display = HeatingWidgetDisplay.of(true, HeatingWidgetState(failure = ValveError.LOCKED))

        assertEquals(HeatingWidgetStatus.LOCKED, display.status)
    }
}
