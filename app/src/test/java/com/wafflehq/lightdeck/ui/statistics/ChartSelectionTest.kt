package com.wafflehq.lightdeck.ui.statistics

import android.app.Application
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.history.LevelBucket
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChartSelectionTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `positions map to slots and points`() {
        assertEquals(0, slotIndex(-5f, 100f, 4))
        assertEquals(2, slotIndex(60f, 100f, 4))
        assertEquals(3, slotIndex(100f, 100f, 4))
        assertEquals(2, pointIndex(60f, 100f, 4))
        assertNull(slotIndex(1f, 100f, 0))
        assertNull(pointIndex(1f, 0f, 3))
    }

    @Test
    fun `bucket positions and line scale`() {
        val buckets = mapOf(LevelBucket.OFF to 3L, LevelBucket.FULL to 1L)

        assertEquals(LevelBucket.OFF, bucketAt(buckets, 0f))
        assertEquals(LevelBucket.FULL, bucketAt(buckets, 1f))
        assertNull(bucketAt(emptyMap(), 0.5f))
        assertNull(LineScale.of(listOf(null)))
        assertEquals(LineScale(19.5, 20.5), LineScale.of(listOf(20.0, null)))
    }

    @Test
    fun `tapping a bar chart shows the value`() {
        rule.setThemedContent {
            BarChart(listOf(5L, 7L), "bars", "a", "b", labels = listOf("first", "second"))
        }

        rule.onNodeWithTag(CHART_READOUT_TAG).assertTextEquals(string(R.string.chart_hint))
        rule.onNodeWithContentDescription("bars").performTouchInput { click(centerRight) }

        rule.onNodeWithTag(CHART_READOUT_TAG).assertTextEquals(string(R.string.chart_readout, "second", "7"))
    }

    @Test
    fun `tapping a line chart shows the value or a gap`() {
        rule.setThemedContent {
            LineChart(listOf(20.0, null), listOf("first", "second"), "line", valueText = { it.toString() })
        }

        rule.onNodeWithContentDescription("line").performTouchInput { click(centerLeft) }
        rule.onNodeWithTag(CHART_READOUT_TAG).assertTextEquals(string(R.string.chart_readout, "first", "20.0"))
        rule.onNodeWithContentDescription("line").performTouchInput { click(centerRight) }
        rule.onNodeWithTag(CHART_READOUT_TAG)
            .assertTextEquals(string(R.string.chart_readout, "second", string(R.string.chart_no_value)))
    }
}
