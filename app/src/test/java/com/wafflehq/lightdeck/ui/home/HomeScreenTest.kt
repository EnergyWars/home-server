package com.wafflehq.lightdeck.ui.home

import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import com.wafflehq.lightdeck.testutil.ThermostatHarness
import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.wafflehq.lightdeck.R
import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.domain.model.BridgeConnection
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.testutil.Ceiling
import com.wafflehq.lightdeck.testutil.Desk
import com.wafflehq.lightdeck.testutil.FakeApiFactory
import com.wafflehq.lightdeck.testutil.FakeHueApi
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.FakeTrvRadio
import com.wafflehq.lightdeck.testutil.SampleConnection
import com.wafflehq.lightdeck.testutil.group
import com.wafflehq.lightdeck.testutil.homeRepository
import com.wafflehq.lightdeck.testutil.preset
import com.wafflehq.lightdeck.testutil.presetRepository
import com.wafflehq.lightdeck.testutil.scene
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.ui.components.LOADING_TAG
import com.wafflehq.lightdeck.ui.heating.HeatingViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import com.wafflehq.lightdeck.data.widget.DashboardWidgetHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w420dp-h2400dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @After
    fun tearDown() = scope.cancel()

    private val actions = HomeActions(
        onAllOn = { calls += "all:$it" },
        onToggleGroup = { group, on -> calls += "toggle:${group.id}:$on" },
        onBrightness = { group, value -> calls += "brightness:${group.id}:${value.toInt()}" },
        onPreset = { calls += "preset:${it.name}" },
        onScene = { calls += "scene:${it.name}" },
        onOpenGroup = { calls += "open:${it.id}" },
        onRefresh = { calls += "refresh" },
        onSetup = { calls += "setup" },
    )

    private fun show(state: HomeUiState) {
        rule.setThemedContent {
            HomeScreen(state, actions, SnackbarHostState(), { calls += "menu" }, { calls += "home" }, { calls += "settings" })
        }
    }

    private fun ready(offline: Boolean = false, refreshing: Boolean = false) = HomeUiState.Ready(
        groups = listOf(
            GroupCard(Ceiling, 2, 2, listOf(preset(1, "ceiling", name = "Evening")), listOf(scene("s1", "ceiling", "Relax", active = true))),
            GroupCard(Desk, 1, 0, emptyList(), emptyList()),
        ),
        allLightsPosition = 2,
        anyOn = true,
        refreshing = refreshing,
        offline = offline,
    )

    @Test
    fun `cards are collapsed by default and show the state at a glance`() {
        show(ready())

        rule.onNodeWithText("Ceiling").assertIsDisplayed()
        rule.onNodeWithText(string(R.string.home_some_on)).assertIsDisplayed()
        rule.onNodeWithTag(GROUP_SWITCH_TAG + "ceiling").assertIsOn()
        rule.onNodeWithTag(GROUP_SWITCH_TAG + "desk").assertIsOff()
        rule.onNodeWithTag(ALL_SWITCH_TAG).assertIsOn()
        rule.onNodeWithTag(BRIGHTNESS_TAG_PREFIX + "ceiling").assertDoesNotExist()
        rule.onNodeWithTag(ALL_ON_TAG).assertDoesNotExist()
        rule.onNodeWithText(string(R.string.home_lights_on_of, 2, 2) + " · 60 %", substring = true).assertIsDisplayed()
    }

    @Test
    fun `all lights card sits between the priority groups and the rest`() {
        val state = ready().copy(
            groups = ready().groups + GroupCard(group("other", "Kitchen", listOf("l9")), 1, 0, emptyList(), emptyList()),
            allLightsPosition = 2,
        )
        show(state)

        val tops = listOf(GROUP_CARD_TAG + "ceiling", GROUP_CARD_TAG + "desk", ALL_CARD_TAG, GROUP_CARD_TAG + "other")
            .map { rule.onNodeWithTag(it).fetchSemanticsNode().positionInRoot.y }
        assertEquals(tops.sorted(), tops)
    }

    @Test
    fun `expanded cards offer big controls for every group`() {
        show(ready())

        rule.onNodeWithTag(GROUP_SWITCH_TAG + "ceiling").performClick()
        rule.onNodeWithTag(GROUP_SWITCH_TAG + "desk").performClick()
        rule.onNodeWithTag(ALL_SWITCH_TAG).performClick()
        rule.onNodeWithTag(ALL_SWITCH_TAG + "_expand").performClick()
        rule.onNodeWithTag(ALL_ON_TAG).performClick()
        rule.onNodeWithTag(ALL_OFF_TAG).performClick()
        rule.onNodeWithTag(GROUP_SWITCH_TAG + "ceiling_expand").performClick()
        rule.onNodeWithTag(BRIGHTNESS_TAG_PREFIX + "ceiling").performSemanticsAction(SemanticsActions.SetProgress) { it(35f) }
        rule.onNodeWithText("Evening").performClick()
        rule.onNodeWithText("Relax").performClick()
        rule.onNodeWithText(string(R.string.scene_active)).assertIsDisplayed()
        rule.onNodeWithTag(OPEN_GROUP_TAG + "ceiling").performClick()
        rule.onNodeWithContentDescription(string(R.string.cd_refresh)).performClick()
        rule.onNodeWithTag(GROUP_SWITCH_TAG + "ceiling_expand").performClick()
        rule.onNodeWithTag(BRIGHTNESS_TAG_PREFIX + "ceiling").assertDoesNotExist()

        assertEquals(
            listOf(
                "toggle:ceiling:false", "toggle:desk:true", "all:false", "all:true", "all:false", "brightness:ceiling:35",
                "preset:Evening", "scene:Relax", "open:ceiling", "refresh",
            ),
            calls,
        )
    }

    @Test
    fun `offline banner refreshing state and empty homes are shown`() {
        var state by mutableStateOf<HomeUiState>(ready(offline = true, refreshing = true))
        rule.setThemedContent {
            HomeScreen(state, actions, SnackbarHostState(), {}, {}, {})
        }
        rule.onNodeWithText(string(R.string.banner_offline)).assertIsDisplayed()
        rule.onNodeWithContentDescription(string(R.string.cd_refresh)).assertIsNotEnabled()

        state = HomeUiState.Ready(emptyList(), allLightsPosition = 0, anyOn = false, refreshing = false, offline = false)
        rule.onNodeWithText(string(R.string.home_no_groups)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.home_all_off)).assertIsDisplayed()
    }

    @Test
    fun `loading not configured and failures`() {
        var state by mutableStateOf<HomeUiState>(HomeUiState.Loading)
        rule.setThemedContent {
            HomeScreen(state, actions, SnackbarHostState(), {}, {}, {})
        }
        rule.onNodeWithTag(LOADING_TAG).assertIsDisplayed()

        state = HomeUiState.NotConfigured
        rule.onNodeWithText(string(R.string.action_connect_bridge)).performClick()

        state = HomeUiState.Failed(HueError.UNREACHABLE)
        rule.onNodeWithText(string(R.string.error_unreachable)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.action_retry)).performClick()

        state = HomeUiState.Failed(HueError.CERTIFICATE_CHANGED)
        rule.onNodeWithText(string(R.string.action_connect_bridge)).performClick()

        assertEquals(listOf("setup", "refresh", "setup"), calls)
    }

    @Test
    fun `heating sits below the lights in every state`() {
        var state by mutableStateOf<HomeUiState>(ready())
        rule.setThemedContent {
            HomeScreen(state, actions, SnackbarHostState(), {}, {}, {}, heating = { Text("heating slot") })
        }
        val allLights = rule.onNodeWithTag(ALL_CARD_TAG).fetchSemanticsNode().positionInRoot.y
        val heating = rule.onNodeWithText("heating slot").fetchSemanticsNode().positionInRoot.y
        assertTrue(heating > allLights)

        state = HomeUiState.NotConfigured
        rule.onNodeWithText("heating slot").assertIsDisplayed()

        state = HomeUiState.Failed(HueError.UNREACHABLE)
        rule.onNodeWithText("heating slot").assertIsDisplayed()
    }

    @Test
    fun `route connects the view model and shows errors`() {
        val api = FakeHueApi()
        val connection = MutableStateFlow<BridgeConnection?>(SampleConnection)
        val home = homeRepository(scope, connection, FakeApiFactory(api), interval = 0L)
        val viewModel = HomeViewModel(
            home,
            presetRepository(),
            SettingsRepository(FakePreferencesDataStore()),
            object : DashboardWidgetHost {
                override suspend fun refresh() = Unit

                override suspend fun anyPlaced() = false
            },
        )
        val opened = mutableListOf<String>()
        val radio = FakeTrvRadio()
        val heatingViewModel = ThermostatHarness(radio).let { HeatingViewModel(radio, it.client, it.settings, it.directory, it.api, it.locks) }

        rule.setThemedContent {
            HomeRoute({}, {}, {}, { opened += it }, { opened += "setup" }, viewModel, heatingViewModel)
        }
        rule.waitUntil(5_000) { viewModel.uiState.value is HomeUiState.Ready }
        fun click(tag: String) {
            rule.onNodeWithTag(HOME_LIST_TAG).performScrollToNode(hasTestTag(tag))
            rule.onNodeWithTag(tag).performClick()
        }
        click(ALL_SWITCH_TAG + "_expand")
        click(ALL_OFF_TAG)
        click(GROUP_SWITCH_TAG + Ceiling.id + "_expand")
        click(OPEN_GROUP_TAG + Ceiling.id)
        rule.waitUntil(5_000) { api.commands.isNotEmpty() }

        api.fetchError = HueException.Api("boom")
        rule.onNodeWithContentDescription(string(R.string.cd_refresh)).performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(string(R.string.error_api))).fetchSemanticsNodes().isNotEmpty() }

        assertEquals(listOf("ceiling"), opened)
    }

    @Test
    fun `edit button opens the dashboard editor`() {
        var edits = 0
        rule.setThemedContent {
            HomeScreen(ready(), actions, SnackbarHostState(), {}, {}, {}, onEditDashboard = { edits++ })
        }

        rule.onNodeWithContentDescription(string(R.string.dashboard_edit)).performClick()

        assertEquals(1, edits)
    }
}
