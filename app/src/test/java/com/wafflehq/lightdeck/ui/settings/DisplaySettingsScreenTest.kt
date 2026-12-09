package com.wafflehq.lightdeck.ui.settings

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.setThemedContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w420dp-h1600dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DisplaySettingsScreenTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `colors are opened from the display page`() {
        val viewModel = SettingsViewModel(SettingsRepository(FakePreferencesDataStore()))
        var opened = 0
        rule.setThemedContent { DisplaySettingsScreen(onBack = {}, viewModel = viewModel, onOpenColors = { opened++ }) }

        rule.onNodeWithTag(DISPLAY_COLORS_TAG).performScrollTo().performClick()

        assertEquals(1, opened)
    }
}
