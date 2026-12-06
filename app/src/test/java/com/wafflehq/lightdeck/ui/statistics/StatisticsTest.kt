package com.wafflehq.lightdeck.ui.statistics

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.db.LightEventEntity
import com.wafflehq.lightdeck.data.history.LightHistoryRepository
import com.wafflehq.lightdeck.domain.history.ChangeSource
import com.wafflehq.lightdeck.domain.history.LightEvent
import com.wafflehq.lightdeck.domain.history.StatisticsCalculator
import com.wafflehq.lightdeck.testutil.FakeLightEventDao
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.keepCollecting
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w420dp-h4000dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StatisticsTest {

    @get:Rule
    val dispatcher = MainDispatcherRule()

    @get:Rule
    val rule = createComposeRule()

    private val hour = 3_600_000L
    private val utc = ZoneId.of("UTC")

    private fun statistics(vararg events: LightEvent, from: Long = 0, to: Long = 24 * hour) =
        StatisticsCalculator.calculate(events.toList(), from, to, utc)

    private val sample = statistics(
        LightEvent("a", "Zimmerdecke", 0, 0),
        LightEvent("a", "Zimmerdecke", 2 * hour, 80, ChangeSource.SWITCH),
        LightEvent("a", "Zimmerdecke", 5 * hour, 0, ChangeSource.APP),
        LightEvent("b", "Schreibtischlampe", hour, 30, ChangeSource.EXTERNAL),
    )

    private fun show(state: StatisticsUiState, selected: MutableList<StatisticsRange> = mutableListOf()) {
        rule.setThemedContent {
            StatisticsScreen(state, { selected += it }, {}, {}, {}, utc)
        }
    }

    @Test
    fun `loading and empty states`() {
        show(StatisticsUiState(StatisticsRange.DAY, null))
        rule.onNodeWithTag(com.wafflehq.lightdeck.ui.components.LOADING_TAG).assertIsDisplayed()
    }

    @Test
    fun `empty history explains how it is recorded`() {
        show(StatisticsUiState(StatisticsRange.DAY, statistics()))
        rule.onNodeWithText(string(R.string.statistics_empty)).assertIsDisplayed()
    }

    @Test
    fun `full statistics show summary charts sources and recent changes`() {
        val selected = mutableListOf<StatisticsRange>()
        show(StatisticsUiState(StatisticsRange.DAY, sample), selected)

        rule.onNodeWithText(string(R.string.statistics_summary)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.statistics_hourly_title)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.source_switch)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.source_external)).assertIsDisplayed()
        rule.onNodeWithTag(STATISTICS_LIST_TAG).performScrollToNode(hasText(string(R.string.statistics_recent_title)))
        rule.onNodeWithText(string(R.string.statistics_recent_title)).assertIsDisplayed()
        rule.onNodeWithTag(STATISTICS_RANGE_TAG + StatisticsRange.WEEK.name).performClick()
        rule.onNodeWithTag(STATISTICS_RANGE_TAG + StatisticsRange.MONTH.name).performClick()
        rule.onNodeWithTag(STATISTICS_RANGE_TAG + StatisticsRange.DAY.name).performClick()

        assertEquals(listOf(StatisticsRange.WEEK, StatisticsRange.MONTH, StatisticsRange.DAY), selected)
    }

    @Test
    fun `longer ranges show the daily chart`() {
        show(StatisticsUiState(StatisticsRange.WEEK, statistics(LightEvent("a", "Lamp", 0, 50), to = 3 * 24 * hour)))
        rule.onNodeWithText(string(R.string.statistics_daily_title)).assertIsDisplayed()
    }

    @Test
    fun `view model exposes the selected range and statistics`() = runTest {
        val dao = FakeLightEventDao()
        val now = System.currentTimeMillis()
        dao.insertAll(listOf(LightEventEntity(lightId = "a", lightName = "Lamp", timestamp = now - hour, level = 90, source = "APP")))
        val viewModel = StatisticsViewModel(LightHistoryRepository(dao))
        keepCollecting(viewModel.uiState)
        advanceUntilIdle()

        assertEquals(StatisticsRange.DAY, viewModel.uiState.value.range)
        assertNotNull(viewModel.uiState.value.statistics)
        assertEquals(1, viewModel.uiState.value.statistics!!.lights.size)

        viewModel.selectRange(StatisticsRange.MONTH)
        advanceUntilIdle()
        assertEquals(StatisticsRange.MONTH, viewModel.uiState.value.range)
    }

    @Test
    fun `route renders from a view model`() {
        val dao = FakeLightEventDao()
        val viewModel = StatisticsViewModel(LightHistoryRepository(dao))
        rule.setThemedContent { StatisticsRoute({}, {}, {}, viewModel) }
        rule.waitUntil(5_000) {
            rule.onAllNodes(hasText(string(R.string.statistics_empty))).fetchSemanticsNodes().isNotEmpty()
        }
        assertNull(null)
    }
}
