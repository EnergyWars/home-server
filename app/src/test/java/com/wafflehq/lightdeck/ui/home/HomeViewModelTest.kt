package com.wafflehq.lightdeck.ui.home

import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.domain.model.BridgeConnection
import com.wafflehq.lightdeck.domain.model.ControlTarget
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.model.LightCommand
import com.wafflehq.lightdeck.testutil.Ceiling
import com.wafflehq.lightdeck.testutil.collectAll
import com.wafflehq.lightdeck.testutil.workScope
import com.wafflehq.lightdeck.testutil.FakeApiFactory
import com.wafflehq.lightdeck.testutil.FakeHueApi
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.SampleConnection
import com.wafflehq.lightdeck.testutil.homeRepository
import com.wafflehq.lightdeck.testutil.keepCollecting
import com.wafflehq.lightdeck.testutil.preset
import com.wafflehq.lightdeck.testutil.presetRepository
import com.wafflehq.lightdeck.testutil.sampleSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import com.wafflehq.lightdeck.data.widget.DashboardWidgetHost
import com.wafflehq.lightdeck.domain.dashboard.DashboardCard
import com.wafflehq.lightdeck.domain.dashboard.DashboardLayout
import org.junit.Rule
import org.junit.Test

class HomeViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val api = FakeHueApi()
    private val connection = MutableStateFlow<BridgeConnection?>(SampleConnection)
    private val presets = presetRepository()
    private val settings = SettingsRepository(FakePreferencesDataStore())
    private var widgetRefreshes = 0
    private val widgets = object : DashboardWidgetHost {
        override suspend fun refresh() {
            widgetRefreshes++
        }

        override suspend fun anyPlaced() = true
    }

    private fun TestScope.viewModel(): HomeViewModel {
        val home = homeRepository(workScope(), connection, FakeApiFactory(api), presets, clock = { 0L })
        return HomeViewModel(home, presets, settings, widgets).also { keepCollecting(it.uiState) }
    }

    @Test
    fun `ready state lists group cards with presets and scenes`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value as HomeUiState.Ready
        assertEquals(listOf("Ceiling", "Desk lamp"), state.groups.map { it.group.name })
        val ceiling = state.groups.first()
        assertEquals(2, ceiling.lightCount)
        assertEquals(2, ceiling.lightsOn)
        assertEquals(0, state.groups.last().lightsOn)
        assertEquals(2, state.allLightsPosition)
        assertEquals(4, ceiling.presets.size)
        assertEquals(listOf("Relax", "Read"), ceiling.scenes.map { it.name })
        assertTrue(state.anyOn)
    }

    @Test
    fun `not configured and failures are mapped`() = runTest {
        connection.value = null
        val viewModel = viewModel()
        advanceUntilIdle()
        assertEquals(HomeUiState.NotConfigured, viewModel.uiState.value)

        api.fetchError = HueException.Unreachable()
        connection.value = SampleConnection
        advanceUntilIdle()
        assertEquals(HomeUiState.Failed(HueError.UNREACHABLE), viewModel.uiState.value)
    }

    @Test
    fun `controls send group commands`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.setAllOn(false)
        viewModel.setGroupOn(Ceiling, true)
        viewModel.setGroupBrightness(Ceiling, 42f)
        viewModel.applyPreset(preset(1, "desk", brightness = 10))
        viewModel.applyPreset(preset(2, "unknown"))
        advanceUntilIdle()

        assertEquals(
            listOf(
                ControlTarget.Group("home") to LightCommand(on = false),
                ControlTarget.Group("gl-ceiling") to LightCommand(on = true),
                ControlTarget.Group("gl-desk") to preset(1, "desk", brightness = 10).toCommand(),
                ControlTarget.Group("gl-ceiling") to LightCommand(on = true, brightness = 42f),
            ),
            api.commands,
        )
    }

    @Test
    fun `all off without home group switches each group`() = runTest {
        api.snapshot = sampleSnapshot().copy(homeGroupedLightId = null)
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.setAllOn(true)
        advanceUntilIdle()

        assertEquals(listOf("gl-ceiling", "gl-desk"), api.commands.map { it.first.resourceId })
    }

    @Test
    fun `actions before loading are ignored`() = runTest {
        connection.value = null
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.setAllOn(true)
        viewModel.applyPreset(preset(1, "desk"))
        advanceUntilIdle()

        assertTrue(api.commands.isEmpty())
    }

    @Test
    fun `scene recall refresh and auto refresh reach the bridge`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()
        val start = api.fetchCount

        viewModel.recallScene(sampleSnapshot().scenes.first())
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(listOf("s1"), api.recalledScenes)
        assertEquals(start + 2, api.fetchCount)

        val job = backgroundScope.launch { viewModel.autoRefresh() }
        advanceTimeBy(SettingsRepository.POLL_INTERVAL_DEFAULT * 1_000L + 1)
        assertEquals(start + 3, api.fetchCount)
        job.cancel()
    }

    @Test
    fun `errors are forwarded`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()
        val errors = collectAll(viewModel.errors)
        runCurrent()

        api.fetchError = HueException.Api("x")
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(listOf(HueError.API), errors)
    }

    @Test
    fun `ceiling comes first then desk lamp then the remaining groups`() = runTest {
        val kitchen = com.wafflehq.lightdeck.testutil.group("kitchen", "Kitchen", listOf("l3"))
        api.snapshot = sampleSnapshot().let { it.copy(groups = listOf(kitchen, it.groups[1], it.groups[0])) }
        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value as HomeUiState.Ready
        assertEquals(listOf("Ceiling", "Desk lamp", "Kitchen"), state.groups.map { it.group.name })
        assertEquals(2, state.allLightsPosition)
    }

    @Test
    fun `dashboard layout changes are stored`() = runTest {
        val viewModel = viewModel()
        keepCollecting(viewModel.dashboardLayout)
        val layout = DashboardLayout().withVisibility(DashboardCard.WINDOWS, false)

        viewModel.updateDashboardLayout(layout)
        advanceUntilIdle()

        assertEquals(layout, viewModel.dashboardLayout.value)
        assertEquals(layout, settings.dashboardLayout.first())
        assertEquals(1, widgetRefreshes)
    }
}
