package com.wafflehq.lightdeck.data.widget

import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.homeserver.shared.model.SensorReadingDto
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.data.connection.ConnectionMode
import com.wafflehq.lightdeck.data.trv.TrvSettingsRepository
import com.wafflehq.lightdeck.domain.history.ChangeOrigin
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.trv.TrvDevice
import com.wafflehq.lightdeck.domain.dashboard.DashboardItem
import com.wafflehq.lightdeck.domain.widget.WidgetClimate
import com.wafflehq.lightdeck.domain.widget.WidgetRoom
import com.wafflehq.lightdeck.testutil.Ceiling
import com.wafflehq.lightdeck.testutil.Desk
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.FakeTrvRadio
import com.wafflehq.lightdeck.testutil.TRV_ADDRESS
import com.wafflehq.lightdeck.testutil.ThermostatHarness
import com.wafflehq.lightdeck.testutil.sampleSnapshot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DashboardWidgetTest {

    private class FakeHost(var placed: Boolean = true) : DashboardWidgetHost {
        var refreshes = 0

        override suspend fun refresh() {
            refreshes++
        }

        override suspend fun anyPlaced(): Boolean = placed
    }

    private val store = DashboardWidgetStore(FakePreferencesDataStore())
    private val heating = HeatingWidgetStore(FakePreferencesDataStore())
    private val host = FakeHost()
    private val settings = TrvSettingsRepository(FakePreferencesDataStore())
    private val api = FakeHomeServerApi()
    private val harness = ThermostatHarness(FakeTrvRadio(), settings = settings, api = api, mode = ConnectionMode.DIRECT)
    private val task = DashboardWidgetTask(api, harness.directory, heating, store, host) { NOW }

    @Test
    fun `snapshots record the rooms and missing configuration hides them`() = runTest {
        val observer = DashboardSnapshotObserver(store, host)

        observer.onSnapshot(sampleSnapshot(), ChangeOrigin())
        observer.onSnapshot(sampleSnapshot(), ChangeOrigin())

        assertEquals(
            listOf(WidgetRoom(Ceiling.id, Ceiling.name, true), WidgetRoom(Desk.id, Desk.name, false)),
            store.current().rooms,
        )
        assertEquals(true, store.current().lightsOn)
        assertEquals(1, host.refreshes)

        observer.onSnapshotFailed(HueError.UNREACHABLE)
        assertEquals(true, store.current().lightsOn)
        assertEquals(1, host.refreshes)

        observer.onNotConfigured()

        assertNull(store.current().lightsOn)
        assertEquals(2, host.refreshes)
    }

    @Test
    fun `refresh reads the climate sensor and the valve`() = runTest {
        api.sensorList = listOf(
            SensorDto("C0:00:00:00:00:02", "Living", SensorKind.CLIMATE, SensorReadingDto(temperature = 20.5, humidity = 45), stale = false),
        )
        settings.save(TrvDevice(TRV_ADDRESS, "Bath"))
        heating.recordStatus(ValveStatusDto(19.0, 21.0, 35, false), NOW)

        task.refresh()

        val state = store.current()
        assertEquals(listOf(WidgetClimate(DashboardItem.climate("C0:00:00:00:00:02"), "Living", 20.5, 45)), state.climates)
        assertEquals(35, state.valvePercent)
        assertEquals(NOW, state.updatedAt)
    }

    @Test
    fun `refresh drops old readings and does nothing without a widget`() = runTest {
        api.sensorList = emptyList()

        host.placed = false
        task.refresh()
        assertEquals(0L, store.current().updatedAt)

        host.placed = true
        task.refresh()
        assertEquals(emptyList<WidgetClimate>(), store.current().climates)
        assertNull(store.current().valvePercent)
    }

    @Test
    fun `failed fetches keep the last known readings`() = runTest {
        api.sensorList = listOf(
            SensorDto("C0:00:00:00:00:02", "Living", SensorKind.CLIMATE, SensorReadingDto(temperature = 20.5, humidity = 45), stale = false),
        )
        settings.save(TrvDevice(TRV_ADDRESS, "Bath"))
        heating.recordStatus(ValveStatusDto(19.0, 21.0, 35, false), NOW)
        task.refresh()

        api.sensorError = ServerException(ServerException.NETWORK)
        heating.recordStatus(ValveStatusDto(19.0, 21.0, 35, false), NOW)
        task.refresh()

        val state = store.current()
        assertEquals(listOf(WidgetClimate(DashboardItem.climate("C0:00:00:00:00:02"), "Living", 20.5, 45)), state.climates)
        assertEquals(35, state.valvePercent)
    }

    private companion object {
        const val NOW = 1_000L
    }
}
