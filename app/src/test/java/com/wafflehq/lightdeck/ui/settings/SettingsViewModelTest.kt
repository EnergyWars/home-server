package com.wafflehq.lightdeck.ui.settings

import com.wafflehq.lightdeck.data.model.ThemeMode
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lib.uicore.topbar.TopBarCollapseSettings
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lib.uicore.topbar.TopBarRevealButtonPosition
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class SettingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun viewModel(): SettingsViewModel =
        SettingsViewModel(repository = SettingsRepository(FakePreferencesDataStore()))

    @Test
    fun `theme mode starts as system`() = runTest {
        assertEquals(ThemeMode.SYSTEM, viewModel().themeMode.first())
    }

    @Test
    fun `selecting a theme mode updates the exposed state`() = runTest {
        val viewModel = viewModel()

        viewModel.onThemeModeSelected(ThemeMode.DARK)

        assertEquals(ThemeMode.DARK, viewModel.themeMode.first { it == ThemeMode.DARK })
    }

    @Test
    fun `poll interval starts with the default and follows the selection`() = runTest {
        val viewModel = viewModel()
        assertEquals(SettingsRepository.POLL_INTERVAL_DEFAULT, viewModel.pollIntervalSeconds.first())

        viewModel.onPollIntervalSelected(30)

        assertEquals(30, viewModel.pollIntervalSeconds.first { it == 30 })
    }

    @Test
    fun `top bar settings start with defaults`() = runTest {
        assertEquals(TopBarCollapseSettings(), viewModel().topBarSettings.first())
    }

    @Test
    fun `top bar changes update the exposed settings`() = runTest {
        val viewModel = viewModel()

        viewModel.onTopBarCollapsibleChanged(false)
        assertFalse(viewModel.topBarSettings.first { !it.collapsible }.collapsible)

        viewModel.onShowCollapsedTopBarIconChanged(false)
        assertFalse(viewModel.topBarSettings.first { !it.showRevealButton }.showRevealButton)

        viewModel.onTopBarRevealButtonPositionChanged(TopBarRevealButtonPosition.CENTER)
        assertEquals(
            TopBarRevealButtonPosition.CENTER,
            viewModel.topBarSettings.first { it.revealButtonPosition == TopBarRevealButtonPosition.CENTER }.revealButtonPosition
        )

        viewModel.onTopBarSwipeHoldMillisChanged(250)
        assertEquals(250, viewModel.topBarSettings.first { it.swipeHoldMillis == 250 }.swipeHoldMillis)
    }
}
