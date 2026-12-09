package com.wafflehq.lightdeck.ui.heating

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.widget.HeatingWidgetDisplay
import com.wafflehq.lightdeck.domain.widget.HeatingWidgetStatus
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w400dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HeatingStagePopupTest {
    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()
    private var display by mutableStateOf(HeatingWidgetDisplay(HeatingWidgetStatus.READY, targetCelsius = 21.0))

    private fun show() = rule.setThemedContent {
        HeatingStagePopup(display, { calls += "stage ${it.level}" }, { calls += "refresh" }, { calls += "close" })
    }

    @Test
    fun `picking a level and the buttons call back`() {
        show()

        rule.onNodeWithTag(HeatingStagePopupTags.stage(HeatingStage.THREE.level)).performClick()
        rule.onNodeWithTag(HeatingStagePopupTags.REFRESH).performClick()
        rule.onNodeWithTag(HeatingStagePopupTags.CLOSE).performClick()

        assertEquals(listOf("stage 3", "refresh", "close"), calls)
    }

    @Test
    fun `lock allows only level zero and failures hide the levels`() {
        display = HeatingWidgetDisplay(HeatingWidgetStatus.LOCKED, targetCelsius = 4.0)
        show()

        rule.onNodeWithTag(HeatingStagePopupTags.stage(1)).assertIsNotEnabled()
        rule.onNodeWithTag(HeatingStagePopupTags.STATUS).assertTextEquals(string(R.string.widget_heating_locked))

        display = HeatingWidgetDisplay(HeatingWidgetStatus.UNREACHABLE)
        rule.onNodeWithTag(HeatingStagePopupTags.stage(0)).assertDoesNotExist()
        rule.onNodeWithTag(HeatingStagePopupTags.STATUS).assertTextEquals(string(R.string.widget_heating_unreachable))
    }
}
