package com.wafflehq.lightdeck.data.widget

import com.wafflehq.lightdeck.testutil.FakeApiFactory
import com.wafflehq.lightdeck.data.history.HistorySync
import com.wafflehq.lightdeck.data.history.LightHistoryRepository
import com.wafflehq.lightdeck.data.hue.HueBridgeApi
import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.lightdeck.domain.group.GroupRole
import com.wafflehq.lightdeck.domain.model.BridgeConnection
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.widget.WidgetConnection
import com.wafflehq.lightdeck.domain.widget.WidgetState
import com.wafflehq.lightdeck.testutil.FakeHueApi
import com.wafflehq.lightdeck.testutil.FakeLightEventDao
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.FakeWidgetRefreshScheduler
import com.wafflehq.lightdeck.testutil.GatedHueApi
import com.wafflehq.lightdeck.testutil.SampleConnection
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WidgetToggleControllerTest {

    private val store = WidgetStateStore(FakePreferencesDataStore())
    private val scheduler = FakeWidgetRefreshScheduler()
    private val renders = mutableListOf<WidgetState>()
    private val refresher = WidgetRefresher { renders += store.current(GroupRole.CEILING) }

    private fun TestScope.controller(
        api: HueBridgeApi,
        connection: BridgeConnection? = SampleConnection,
    ): WidgetToggleController {
        val clock = { currentTime }
        val service = WidgetToggleService(FakeApiFactory(api).source(MutableStateFlow(connection)), WidgetSnapshotObserver(store, refresher), clock)
        val sync = HistorySync(
            FakeApiFactory(api).source(MutableStateFlow(connection)),
            WidgetSnapshotObserver(store, refresher),
            LightHistoryRepository(FakeLightEventDao()),
            clock,
        )
        return WidgetToggleController(service, sync, store, refresher, scheduler, clock)
    }

    @Test
    fun `successful toggle schedules a confirming refresh without cooldown`() = runTest {
        controller(FakeHueApi()).onTap(GroupRole.CEILING)

        assertEquals(listOf(WidgetToggleController.CONFIRM_DELAY_MILLIS), scheduler.refreshes)
        assertEquals(WidgetState(on = false, connection = WidgetConnection.CONNECTED), store.current(GroupRole.CEILING))
        assertEquals(0L, currentTime)
    }

    @Test
    fun `failed toggle shows a counting down cooldown and refreshes afterwards`() = runTest {
        val api = FakeHueApi().apply { fetchError = HueException.Unreachable(RuntimeException()) }

        controller(api).onTap(GroupRole.CEILING)

        assertEquals(WidgetToggleController.COOLDOWN_MILLIS, currentTime)
        assertEquals(listOf(0, 5, 4, 3, 2, 1, 0), renders.map { it.cooldownSeconds })
        assertEquals(WidgetConnection.OFFLINE, renders.first().connection)
        assertEquals(WidgetState(connection = WidgetConnection.OFFLINE), store.current(GroupRole.CEILING))
        assertEquals(listOf(0L), scheduler.refreshes)
    }

    @Test
    fun `taps during the cooldown are ignored`() = runTest {
        val api = FakeHueApi().apply { fetchError = HueException.Api("down") }
        val controller = controller(api)

        launch { controller.onTap(GroupRole.CEILING) }
        advanceTimeBy(1_500L)
        assertTrue(store.current(GroupRole.CEILING).isCoolingDown(currentTime))

        controller.onTap(GroupRole.CEILING)
        assertEquals(1, api.fetchCount)

        advanceUntilIdle()
        controller.onTap(GroupRole.CEILING)
        assertEquals(2, api.fetchCount)
    }

    @Test
    fun `missing configuration and missing group also cool down`() = runTest {
        controller(FakeHueApi(), connection = null).onTap(GroupRole.DESK)
        controller(FakeHueApi(HomeSnapshot.Empty)).onTap(GroupRole.DESK)

        assertEquals(2 * WidgetToggleController.COOLDOWN_MILLIS, currentTime)
        assertEquals(listOf(0L, 0L), scheduler.refreshes)
    }

    @Test
    fun `second tap while a toggle is running is ignored per role`() = runTest {
        val delegate = FakeHueApi()
        val api = GatedHueApi(delegate)
        val controller = controller(api)

        launch { controller.onTap(GroupRole.CEILING) }
        runCurrent()
        controller.onTap(GroupRole.CEILING)
        assertEquals(1, api.fetches)
        launch { controller.onTap(GroupRole.DESK) }
        runCurrent()
        assertEquals(2, api.fetches)

        api.gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(2, delegate.commands.size)
        assertEquals(2, scheduler.refreshes.size)
    }

    @Test
    fun `tap without connection only fetches the status and never toggles`() = runTest {
        listOf(HueError.UNREACHABLE, HueError.UNAUTHORIZED).forEach { error ->
            val api = FakeHueApi()
            store.markFailed(error)

            controller(api).onTap(GroupRole.CEILING)

            assertEquals(1, api.fetchCount)
            assertTrue(api.commands.isEmpty())
            assertEquals(WidgetState(on = true, connection = WidgetConnection.CONNECTED), store.current(GroupRole.CEILING))
        }
        assertEquals(0L, currentTime)
        assertTrue(scheduler.refreshes.isEmpty())
    }

    @Test
    fun `tap while still offline stays offline without cooldown`() = runTest {
        val api = FakeHueApi().apply { fetchError = HueException.Unreachable(RuntimeException()) }
        store.markFailed(HueError.UNREACHABLE)
        val controller = controller(api)

        controller.onTap(GroupRole.CEILING)
        controller.onTap(GroupRole.CEILING)

        assertEquals(2, api.fetchCount)
        assertEquals(WidgetState(connection = WidgetConnection.OFFLINE), store.current(GroupRole.CEILING))
        assertEquals(0L, currentTime)
        assertTrue(scheduler.refreshes.isEmpty())
    }

    @Test
    fun `second tap while the status is being fetched is ignored`() = runTest {
        val delegate = FakeHueApi()
        val api = GatedHueApi(delegate)
        store.markFailed(HueError.UNREACHABLE)
        val controller = controller(api)

        launch { controller.onTap(GroupRole.CEILING) }
        runCurrent()
        controller.onTap(GroupRole.CEILING)
        api.gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, api.fetches)
        assertTrue(delegate.commands.isEmpty())
    }

    @Test
    fun `cancelled cooldown still clears itself`() = runTest {
        val api = FakeHueApi().apply { fetchError = HueException.Api("down") }
        val controller = controller(api)

        val tap = launch { controller.onTap(GroupRole.CEILING) }
        advanceTimeBy(2_000L)
        tap.cancel()
        advanceUntilIdle()

        assertEquals(0, store.current(GroupRole.CEILING).cooldownSeconds)
        assertEquals(listOf(0L), scheduler.refreshes)
    }
}
