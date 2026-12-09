package com.wafflehq.lightdeck.data.settings

import com.wafflehq.lib.uicore.topbar.TOP_BAR_SWIPE_HOLD_MILLIS_DEFAULT
import com.wafflehq.lightdeck.data.model.ThemeMode
import com.wafflehq.lightdeck.domain.dashboard.DashboardCard
import com.wafflehq.lightdeck.domain.dashboard.DashboardLayout
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lib.uicore.topbar.TopBarRevealButtonPosition
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRepositoryTest {

    private val repository = SettingsRepository(FakePreferencesDataStore())

    @Test
    fun `defaults are system theme and five second polling`() = runTest {
        assertEquals(ThemeMode.SYSTEM, repository.themeMode.first())
        assertEquals(SettingsRepository.POLL_INTERVAL_DEFAULT, repository.pollIntervalSeconds.first())
    }

    @Test
    fun `theme mode is persisted`() = runTest {
        repository.setThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, repository.themeMode.first())
    }

    @Test
    fun `poll interval is persisted`() = runTest {
        repository.setPollIntervalSeconds(10)
        assertEquals(10, repository.pollIntervalSeconds.first())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `unsupported poll intervals are rejected`() = runTest {
        repository.setPollIntervalSeconds(3)
    }

    @Test
    fun `top bar settings follow the library defaults`() = runTest {
        val settings = repository.topBarSettings.first()

        assertTrue(settings.collapsible)
        assertFalse(settings.showRevealButton)
        assertEquals(TopBarRevealButtonPosition.RIGHT, settings.revealButtonPosition)
        assertEquals(TOP_BAR_SWIPE_HOLD_MILLIS_DEFAULT, settings.swipeHoldMillis)
    }

    @Test
    fun `top bar collapsible flag is persisted`() = runTest {
        repository.setTopBarCollapsible(false)
        assertFalse(repository.topBarSettings.first().collapsible)
        repository.setTopBarCollapsible(true)
        assertTrue(repository.topBarSettings.first().collapsible)
    }

    @Test
    fun `reveal icon visibility is persisted`() = runTest {
        repository.setShowCollapsedTopBarIcon(false)
        assertFalse(repository.topBarSettings.first().showRevealButton)
    }

    @Test
    fun `reveal icon position is persisted`() = runTest {
        repository.setTopBarRevealButtonPosition(TopBarRevealButtonPosition.LEFT)
        assertEquals(TopBarRevealButtonPosition.LEFT, repository.topBarSettings.first().revealButtonPosition)
    }

    @Test
    fun `swipe hold snaps to the nearest level`() = runTest {
        repository.setTopBarSwipeHoldMillis(600)
        assertEquals(500, repository.topBarSettings.first().swipeHoldMillis)
        repository.setTopBarSwipeHoldMillis(0)
        assertEquals(0, repository.topBarSettings.first().swipeHoldMillis)
        repository.setTopBarSwipeHoldMillis(99_999)
        assertEquals(5000, repository.topBarSettings.first().swipeHoldMillis)
    }

    @Test
    fun `dashboard layout defaults and is persisted`() = runTest {
        assertEquals(DashboardLayout(), repository.dashboardLayout.first())

        val layout = DashboardLayout().moveDown(DashboardCard.CLIMATE).withVisibility(DashboardCard.VALVE, false)
        repository.setDashboardLayout(layout)

        assertEquals(layout, repository.dashboardLayout.first())
    }
}
