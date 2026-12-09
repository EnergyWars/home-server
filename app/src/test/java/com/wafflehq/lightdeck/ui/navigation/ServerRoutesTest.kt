package com.wafflehq.lightdeck.ui.navigation

import com.wafflehq.lightdeck.ui.settings.ConnectionModeViewModel
import com.wafflehq.lightdeck.ui.settings.ConnectionSettingsRoute
import com.wafflehq.lightdeck.testutil.plural
import com.wafflehq.lightdeck.ui.settings.CONNECTION_ROUTE_TAG
import com.wafflehq.lightdeck.data.connection.RouteState
import com.wafflehq.lightdeck.data.connection.ConnectionMode
import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.connection.ServerConnectionStore
import com.wafflehq.lightdeck.testutil.ServerHomeFixture
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.domain.routine.RoutineAiGenerator
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.lightdeck.testutil.FakeGeminiGateway
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.PlainCipher
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.testutil.tap
import com.wafflehq.lightdeck.ui.components.Shell
import com.wafflehq.lightdeck.ui.events.EventsRoute
import com.wafflehq.lightdeck.ui.events.EventsTags
import com.wafflehq.lightdeck.ui.events.EventsViewModel
import com.wafflehq.lightdeck.ui.lights.LightsRoute
import com.wafflehq.lightdeck.ui.lights.LightsTags
import com.wafflehq.lightdeck.ui.lights.LightsViewModel
import com.wafflehq.lightdeck.ui.routines.EditorTags
import com.wafflehq.lightdeck.ui.routines.RoutineEditorRoute
import com.wafflehq.lightdeck.ui.routines.RoutineEditorViewModel
import com.wafflehq.lightdeck.ui.routines.RoutinesRoute
import com.wafflehq.lightdeck.ui.routines.RoutinesTags
import com.wafflehq.lightdeck.ui.routines.RoutinesViewModel
import com.wafflehq.lightdeck.ui.settings.ServerBridgeRoute
import com.wafflehq.lightdeck.ui.settings.BridgeViewModel
import com.wafflehq.lightdeck.ui.settings.ServerConnectionViewModel
import com.wafflehq.lightdeck.ui.settings.ServerOptionsRoute
import com.wafflehq.lightdeck.ui.settings.ServerOptionsViewModel
import com.wafflehq.lightdeck.ui.settings.SettingsTags
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ServerRoutesTest {
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeHomeServerApi()
    private val repository = ServerHomeFixture(api).data
    private val store = ServerConnectionStore(FakePreferencesDataStore(), PlainCipher)

    @Test
    fun `connection page switches the mode and the refresh interval`() {
        val settings = SettingsRepository(FakePreferencesDataStore())
        val server = ServerConnectionViewModel(store, { ServerTestData.status }, repository)
        rule.setThemedContent { ConnectionSettingsRoute({}, ConnectionModeViewModel(settings, RouteState()), server) }
        rule.onNodeWithTag(CONNECTION_ROUTE_TAG).assertExists()
        rule.onNodeWithText(string(R.string.connection_mode_auto)).performClick()
        rule.onNodeWithText(string(R.string.connection_mode_direct)).performClick()
        rule.waitUntil(5_000) { runBlocking { settings.connectionMode.first() } == ConnectionMode.DIRECT }
        rule.onNodeWithText(string(R.string.connection_mode_direct_sub)).assertExists()

        rule.onNodeWithText(plural(R.plurals.settings_poll_interval_value, SettingsRepository.POLL_INTERVAL_DEFAULT)).tap()
        rule.onNodeWithText(plural(R.plurals.settings_poll_interval_value, 10)).performClick()
        rule.waitUntil(5_000) { runBlocking { settings.pollIntervalSeconds.first() } == 10 }
    }

    @Test
    fun `route builders encode arguments`() {
        assertEquals("routine_editor/a%2Fb", Routes.routineEditor("a/b"))
        assertEquals("settings_color_category/PRIMARY", Routes.colorCategory("PRIMARY"))
    }

    @Test
    fun `lights route calls api`() {
        rule.setThemedContent { LightsRoute(Shell(), {}, LightsViewModel(repository)) }
        rule.onNodeWithTag(LightsTags.lightSwitch("light-1")).tap()
        assertEquals(listOf("light-1" to LightCommandDto(on = false)), api.lightCommands)
    }

    @Test
    fun `events route filters`() {
        rule.setThemedContent { EventsRoute(Shell(), EventsViewModel(api)) }
        rule.onNodeWithTag(EventsTags.filter(EventSource.HUE)).tap()
        assertEquals(EventSource.HUE, api.eventQueries.last().third)
    }

    @Test
    fun `routines route opens editor and runs routine`() {
        val opened = mutableListOf<String>()
        rule.setThemedContent { RoutinesRoute(Shell(), { opened += it }, { opened += "new" }, RoutinesViewModel(api, repository)) }

        rule.onNodeWithTag(RoutinesTags.run("r1")).tap()
        rule.onNodeWithTag(RoutinesTags.MESSAGE).assertExists()
        rule.onNodeWithTag(RoutinesTags.card("r1")).tap()
        rule.onNodeWithTag(RoutinesTags.ADD).performClick()

        assertEquals(listOf("r1", "new"), opened)
    }

    @Test
    fun `editor route saves and navigates back`() {
        var back = 0
        val gateway = FakeGeminiGateway()
        val viewModel = RoutineEditorViewModel(
            SavedStateHandle(mapOf(RoutineEditorViewModel.ARG_ID to "r1")), api, repository, RoutineAiGenerator(gateway), gateway,
        )

        rule.setThemedContent { RoutineEditorRoute({ back++ }, viewModel) }
        rule.onNodeWithTag(com.wafflehq.lib.navigation.settings.EditorScaffoldTestTags.SAVE_BUTTON).performClick()
        rule.waitForIdle()

        assertEquals(1, back)
        assertEquals("r1", api.savedRoutines.single().id)
        rule.onNodeWithTag(EditorTags.ROOT).assertExists()
    }

    @Test
    fun `connection route probes server`() {
        val viewModel = ServerConnectionViewModel(store, { ServerTestData.status }, repository)
        val mode = ConnectionModeViewModel(SettingsRepository(FakePreferencesDataStore()), RouteState())
        rule.setThemedContent { ConnectionSettingsRoute({}, mode, viewModel) }

        viewModel.setUrl("pi")
        viewModel.setToken("t".repeat(24))
        rule.onNodeWithTag(SettingsTags.CONNECT).tap()

        rule.onNodeWithTag(SettingsTags.CONNECTED).assertExists()
    }

    @Test
    fun `bridge and options routes`() {
        rule.setThemedContent { ServerBridgeRoute(BridgeViewModel(api, repository)) }
        rule.onNodeWithTag(SettingsTags.DISCOVER).tap()
        assertTrue(api.calls.contains("discoverBridges"))
    }

    @Test
    fun `options route saves`() {
        rule.setThemedContent { ServerOptionsRoute({}, ServerOptionsViewModel(api)) }
        rule.onNodeWithTag(SettingsTags.SAVE).tap()
        rule.onNodeWithTag(SettingsTags.SAVED).assertExists()
    }

}
