package com.wafflehq.lightdeck.data.widget

import com.wafflehq.lightdeck.data.history.HistorySync
import com.wafflehq.lightdeck.data.history.LightHistoryRepository
import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.lightdeck.domain.group.GroupRole
import com.wafflehq.lightdeck.domain.widget.WidgetConnection
import com.wafflehq.lightdeck.testutil.FakeApiFactory
import com.wafflehq.lightdeck.testutil.FakeHueApi
import com.wafflehq.lightdeck.testutil.FakeLightEventDao
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.FakeWidgetRefreshScheduler
import com.wafflehq.lightdeck.testutil.SampleConnection
import com.wafflehq.lightdeck.testutil.sampleSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetRefreshTaskTest {

    private val api = FakeHueApi()
    private val store = WidgetStateStore(FakePreferencesDataStore())
    private val scheduler = FakeWidgetRefreshScheduler()
    private var refreshes = 0
    private val refresher = WidgetRefresher { refreshes++ }
    private val sync = HistorySync(
        FakeApiFactory(api).source(MutableStateFlow(SampleConnection)),
        WidgetSnapshotObserver(store, refresher),
        LightHistoryRepository(FakeLightEventDao()),
    )

    private fun task(placed: Boolean, now: Long = 0L) =
        WidgetRefreshTask({ placed }, sync, store, refresher, scheduler) { now }

    @Test
    fun `without placed widgets nothing is fetched and the loop stops`() = runTest {
        task(placed = false).run()

        assertEquals(0, api.fetchCount)
        assertEquals(0, scheduler.scheduledNext)
    }

    @Test
    fun `placed widgets fetch the state and schedule the next run`() = runTest {
        task(placed = true).run()

        assertEquals(1, api.fetchCount)
        assertEquals(1, scheduler.scheduledNext)
        assertEquals(WidgetConnection.CONNECTED, store.current(GroupRole.CEILING).connection)
        assertEquals(1, refreshes)
    }

    @Test
    fun `failed fetch shows the widgets offline and keeps the loop running`() = runTest {
        api.fetchError = HueException.Unreachable()

        task(placed = true).run()

        assertEquals(WidgetConnection.OFFLINE, store.current(GroupRole.DESK).connection)
        assertEquals(1, scheduler.scheduledNext)
    }

    @Test
    fun `left over cooldowns are cleared so the widget becomes tappable again`() = runTest {
        store.update(sampleSnapshot())
        store.setCooldown(GroupRole.CEILING, until = 1_000L, seconds = 2)
        store.setCooldown(GroupRole.DESK, until = 9_000L, seconds = 5)

        task(placed = true, now = 2_000L).run()

        assertEquals(0, store.current(GroupRole.CEILING).cooldownSeconds)
        assertEquals(5, store.current(GroupRole.DESK).cooldownSeconds)
        assertEquals(1, refreshes)
    }
}
