package com.wafflehq.lightdeck.ui.history

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.wafflehq.homeserver.shared.model.HistoryResolution
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.testutil.tap
import com.wafflehq.lightdeck.ui.components.Shell
import com.wafflehq.lightdeck.ui.statistics.StatisticsRange
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ServerHistoryScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `shows light bars usage and valve charts`() {
        val ranges = mutableListOf<StatisticsRange>()
        rule.setThemedContent {
            ServerHistoryContent(
                Shell(),
                ServerHistoryState(StatisticsRange.DAY, ServerTestData.lightHistory, ServerTestData.valveHistory),
                null,
                false,
                ServerHistoryActions(onRange = { ranges += it }),
                zone = ZoneOffset.UTC,
            )
        }

        rule.onNodeWithTag(ServerHistoryTags.light("l1")).assertExists()
        rule.onNodeWithTag(ServerHistoryTags.light("l2")).assertExists()
        rule.onNodeWithText("Desk lamp").assertExists()
        rule.onNodeWithText(string(R.string.history_switch_ons, 2)).assertExists()
        rule.onNodeWithText(string(R.string.history_usage_hourly)).assertExists()
        rule.onNodeWithText(string(R.string.history_valve_summary, 43, 80, 12)).assertExists()
        rule.onNodeWithText(string(R.string.history_valve_no_data)).assertExists()
        rule.onNodeWithTag(ServerHistoryTags.valve("AA:BB:CC:DD:EE:FF")).assertExists()
        rule.onNodeWithTag(ServerHistoryTags.range(StatisticsRange.MONTH)).tap()

        assertEquals(listOf(StatisticsRange.MONTH), ranges)
    }

    @Test
    fun `empty reports show hints`() {
        val lights = ServerTestData.lightHistory.copy(lights = emptyList(), resolution = HistoryResolution.DAY)
        val valves = ServerTestData.valveHistory.copy(valves = emptyList())
        rule.setThemedContent { ServerHistoryContent(Shell(), ServerHistoryState(StatisticsRange.WEEK, lights, valves), null, true, ServerHistoryActions()) }

        rule.onNodeWithTag(ServerHistoryTags.LIGHTS_EMPTY).assertExists()
        rule.onNodeWithTag(ServerHistoryTags.VALVES_EMPTY).assertExists()
        rule.onNodeWithTag(ServerHistoryTags.USAGE).assertDoesNotExist()
    }

    @Test
    fun `daily reports use day labels`() {
        val lights = ServerTestData.lightHistory.copy(resolution = HistoryResolution.DAY)
        rule.setThemedContent { ServerHistoryContent(Shell(), ServerHistoryState(StatisticsRange.WEEK, lights, null), null, false, ServerHistoryActions()) }

        rule.onNodeWithText(string(R.string.history_usage_daily)).assertExists()
    }

    @Test
    fun `labels cover ranges and resolutions`() {
        assertEquals(StatisticsRange.entries.size, StatisticsRange.entries.map(::rangeLabel).toSet().size)
        assertEquals("", bucketLabel(null, HistoryResolution.HOUR, ZoneOffset.UTC))
        assertEquals(false, bucketLabel(0, HistoryResolution.DAY, ZoneOffset.UTC).isEmpty())
        assertEquals(false, bucketLabel(0, HistoryResolution.HOUR, ZoneOffset.UTC).isEmpty())
    }
}
