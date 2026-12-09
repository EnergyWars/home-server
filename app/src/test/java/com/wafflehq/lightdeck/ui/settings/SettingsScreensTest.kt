package com.wafflehq.lightdeck.ui.settings

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.homeserver.shared.model.BridgeStatusDto
import com.wafflehq.homeserver.shared.model.DiscoveredBridgeDto
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.testutil.tap
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsScreensTest {
    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()

    @Test
    fun `connection form edits connects and disconnects`() {
        var form by mutableStateOf(ConnectionForm(url = "http://pi:8080/", hasStoredToken = true, status = ServerTestData.status))
        val actions = ConnectionActions(
            onUrl = {
                calls += "url $it"
                form = form.copy(url = it)
            },
            onToken = {
                calls += "token $it"
                form = form.copy(token = it)
            },
            onConnect = { calls += "connect" },
            onDisconnect = { calls += "disconnect" },
            onDismissError = { calls += "dismiss" },
        )
        rule.setThemedContent {
            SubPage("page", {}) { ServerConnectionSection(form, UiText.Res(R.string.error_network), false, actions) }
        }

        rule.onNodeWithText(string(R.string.connection_connected, "1.0.0")).assertExists()
        rule.onNodeWithText(string(R.string.connection_token_keep)).assertExists()
        rule.onNodeWithTag(SettingsTags.URL).performTextReplacement("pi")
        rule.onNodeWithTag(SettingsTags.TOKEN).performTextReplacement("secret")
        rule.onNodeWithTag(SettingsTags.CONNECT).tap()
        rule.onNodeWithTag(SettingsTags.DISCONNECT).tap()
        rule.onNodeWithText(string(R.string.error_network)).tap()

        assertEquals(listOf("url pi", "token secret", "connect", "disconnect", "dismiss"), calls)
    }

    @Test
    fun `empty connection form cannot connect`() {
        rule.setThemedContent { ServerConnectionSection(ConnectionForm(), null, false, ConnectionActions()) }

        rule.onNodeWithTag(SettingsTags.CONNECT).assertIsNotEnabled()
        rule.onNodeWithTag(SettingsTags.DISCONNECT).assertDoesNotExist()
        rule.onNodeWithText(string(R.string.connection_token)).assertExists()
    }

    @Test
    fun `bridge page discovers pairs uses key and forgets`() {
        var state by mutableStateOf(BridgeState(ServerTestData.status.bridge, listOf(DiscoveredBridgeDto("b1", "192.0.2.30")), "192.0.2.10", "key"))
        val actions = BridgeActions(
            onHost = {
                calls += "host $it"
                state = state.copy(host = it)
            },
            onAppKey = {
                calls += "key $it"
                state = state.copy(appKey = it)
            },
            onDiscover = { calls += "discover" },
            onPair = { calls += "pair" },
            onUseKey = { calls += "use" },
            onForget = { calls += "forget" },
        )
        rule.setThemedContent { SubPage("page", {}) { ServerBridgeSection(state, null, false, actions) } }

        rule.onNodeWithText(string(R.string.bridge_connected_to, "Hue Bridge", "192.0.2.10")).assertExists()
        rule.onNodeWithTag(SettingsTags.DISCOVER).tap()
        rule.onNodeWithText(string(R.string.bridge_use)).tap()
        rule.onNodeWithTag(SettingsTags.HOST).performTextReplacement("192.0.2.40")
        rule.onNodeWithTag(SettingsTags.PAIR).tap()
        rule.onNodeWithTag(SettingsTags.APP_KEY).performTextReplacement("other")
        rule.onNodeWithTag(SettingsTags.USE_KEY).tap()
        rule.onNodeWithTag(SettingsTags.FORGET).tap()
        rule.onNodeWithText("Delete").performClick()

        assertEquals(listOf("discover", "host 192.0.2.30", "host 192.0.2.40", "pair", "key other", "use", "forget"), calls)
    }

    @Test
    fun `bridge page states`() {
        rule.setThemedContent {
            ServerBridgeSection(BridgeState(BridgeStatusDto(configured = false), discovered = emptyList()), null, false, BridgeActions())
        }

        rule.onNodeWithText(string(R.string.bridge_state_unconfigured)).assertExists()
        rule.onNodeWithText(string(R.string.bridge_discover_empty)).assertExists()
        rule.onNodeWithTag(SettingsTags.PAIR).assertIsNotEnabled()
        rule.onNodeWithTag(SettingsTags.FORGET).assertDoesNotExist()
    }

    @Test
    fun `offline bridge and cancelled forget`() {
        val status = BridgeStatusDto(configured = true, host = "192.0.2.10", connected = false)
        rule.setThemedContent {
            SubPage("page", {}) {
                ServerBridgeSection(BridgeState(status, host = "192.0.2.10"), null, false, BridgeActions(onForget = { calls += "forget" }))
            }
        }

        rule.onNodeWithText(string(R.string.bridge_offline_at, "192.0.2.10")).assertExists()
        rule.onNodeWithTag(SettingsTags.FORGET).tap()
        rule.onNodeWithText("Cancel").performClick()

        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun `options page edits and saves`() {
        var form by mutableStateOf(OptionsForm(latitude = 52.5, longitude = 13.4, loaded = true, saved = true))
        val actions = OptionsActions(onUpdate = { form = it(form) }, onSave = { calls += "save" })
        rule.setThemedContent { ServerOptionsContent({}, form, null, false, actions) }

        rule.onNodeWithTag(SettingsTags.SAVED).assertExists()
        rule.onNodeWithTag(SettingsTags.LATITUDE).performTextReplacement("48.1")
        rule.onNodeWithTag(SettingsTags.LONGITUDE).performTextReplacement("11.6")
        rule.onNodeWithTag(SettingsTags.POLL).performTextReplacement("30")
        rule.onNodeWithTag(SettingsTags.RETENTION).performTextReplacement("90")
        rule.onNodeWithTag(SettingsTags.SAVE).tap()

        assertEquals(OptionsForm(48.1, 11.6, 30, 90, loaded = true, saved = true), form)
        assertEquals(listOf("save"), calls)
    }

    @Test
    fun `options page waits for load`() {
        rule.setThemedContent { ServerOptionsContent({}, OptionsForm(), null, true, OptionsActions()) }

        rule.onNodeWithTag(SettingsTags.SAVE).assertIsNotEnabled()
    }
}
