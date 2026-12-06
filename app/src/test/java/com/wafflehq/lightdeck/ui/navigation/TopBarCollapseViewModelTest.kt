package com.wafflehq.lightdeck.ui.navigation

import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lib.uicore.topbar.TopBarCollapseSettings
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class TopBarCollapseViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `settings start with defaults`() = runTest {
        val viewModel = TopBarCollapseViewModel(SettingsRepository(FakePreferencesDataStore()))

        assertEquals(TopBarCollapseSettings(), viewModel.settings.first())
    }

    @Test
    fun `settings follow the repository`() = runTest {
        val repository = SettingsRepository(FakePreferencesDataStore())
        val viewModel = TopBarCollapseViewModel(repository)

        repository.setTopBarCollapsible(false)

        assertFalse(viewModel.settings.first { !it.collapsible }.collapsible)
    }
}
