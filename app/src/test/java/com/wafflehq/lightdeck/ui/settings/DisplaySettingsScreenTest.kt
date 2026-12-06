package com.wafflehq.lightdeck.ui.settings

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.plural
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
@Config(application = Application::class, sdk = [34], qualifiers = "w420dp-h1600dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DisplaySettingsScreenTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `poll interval can be changed`() {
        val repository = SettingsRepository(FakePreferencesDataStore())
        val viewModel = SettingsViewModel(repository)
        rule.setThemedContent { DisplaySettingsScreen(onBack = {}, viewModel = viewModel) }

        rule.onNodeWithText(string(R.string.settings_group_bridge_sync)).assertIsDisplayed()
        rule.onNodeWithText(plural(R.plurals.settings_poll_interval_value, SettingsRepository.POLL_INTERVAL_DEFAULT))
            .performScrollTo()
            .performClick()
        rule.onNodeWithText(plural(R.plurals.settings_poll_interval_value, 10)).performClick()

        rule.waitUntil(5_000) { viewModel.pollIntervalSeconds.value == 10 }
        assertEquals(10, viewModel.pollIntervalSeconds.value)
    }
}
