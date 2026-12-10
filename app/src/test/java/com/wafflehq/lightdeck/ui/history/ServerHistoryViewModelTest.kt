package com.wafflehq.lightdeck.ui.history

import com.wafflehq.homeserver.shared.model.HistoryResolution
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lightdeck.ui.statistics.StatisticsRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ServerHistoryViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeHomeServerApi()

    @Test
    fun `loads light and valve history for the last day`() {
        val viewModel = ServerHistoryViewModel(api)

        val state = viewModel.history.value
        assertTrue(state.loaded)
        assertEquals(ServerTestData.lightHistory, state.lights)
        assertEquals(ServerTestData.valveHistory, state.valves)
        val (from, to, resolution) = api.historyQueries.first()
        assertEquals(HistoryResolution.HOUR, resolution)
        assertEquals(StatisticsRange.DAY.millis, to - from)
        assertEquals(listOf("lightHistory(HOUR)", "valveHistory(FIVE_MINUTES)", "sensorHistory(FIVE_MINUTES)"), api.calls)
    }

    @Test
    fun `selecting a range reloads with daily buckets`() {
        val viewModel = ServerHistoryViewModel(api)

        viewModel.selectRange(StatisticsRange.WEEK)
        assertEquals(StatisticsRange.WEEK, viewModel.history.value.range)
        assertEquals(HistoryResolution.DAY, api.historyQueries.last().third)

        val calls = api.calls.size
        viewModel.selectRange(StatisticsRange.WEEK)
        assertEquals(calls, api.calls.size)
    }

    @Test
    fun `errors are shown and keep the state unloaded`() {
        api.failures["valveHistory"] = ServerException(ServerException.NETWORK)
        val viewModel = ServerHistoryViewModel(api)

        assertFalse(viewModel.history.value.loaded)
        assertNotNull(viewModel.error.value)
        api.failures.clear()
        viewModel.reload()
        assertTrue(viewModel.history.value.loaded)
    }
}

class HistoryRangesTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val now = Instant.parse("2026-12-07T15:30:00Z").toEpochMilli()

    @Test
    fun `day uses the last 24 hours`() {
        assertEquals(HistoryWindow(now - StatisticsRange.DAY.millis, now, HistoryResolution.HOUR, HistoryResolution.FIVE_MINUTES), HistoryRanges.window(StatisticsRange.DAY, now, zone))
    }

    @Test
    fun `week and month start at local midnight`() {
        assertEquals(
            HistoryWindow(Instant.parse("2026-11-30T23:00:00Z").toEpochMilli(), now, HistoryResolution.DAY),
            HistoryRanges.window(StatisticsRange.WEEK, now, zone),
        )
        assertEquals(
            HistoryWindow(Instant.parse("2026-11-07T23:00:00Z").toEpochMilli(), now, HistoryResolution.DAY),
            HistoryRanges.window(StatisticsRange.MONTH, now, zone),
        )
    }
}
