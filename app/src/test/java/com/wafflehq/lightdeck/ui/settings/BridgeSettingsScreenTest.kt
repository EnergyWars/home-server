package com.wafflehq.lightdeck.ui.settings

import androidx.compose.material3.Text
import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.settings.BridgeSettingsRepository
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.testutil.FakeApiFactory
import com.wafflehq.lightdeck.testutil.FakeBridgePairing
import com.wafflehq.lightdeck.testutil.FakeCipher
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.SampleConnection
import com.wafflehq.lightdeck.testutil.homeRepository
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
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
class BridgeSettingsScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @After
    fun tearDown() = scope.cancel()

    private val connected = BridgeSettingsUiState(
        configured = true,
        host = "192.168.1.50",
        name = null,
        bridgeId = "abc123",
        pinned = true,
        status = BridgeStatus.ERROR,
        error = HueError.UNAUTHORIZED,
    )

    @Test
    fun `configured bridge shows details and asks before disconnecting`() {
        rule.setThemedContent {
            HueBridgeSettingsScreen(
                onBack = { calls += "back" },
                phone = { PhoneBridgeSection(connected, { calls += "setup" }, { calls += "disconnect" }) },
                server = {},
            )
        }

        rule.onNodeWithText("192.168.1.50").assertIsDisplayed()
        rule.onNodeWithText("abc123").assertIsDisplayed()
        rule.onAllNodesWithText(string(R.string.setup_bridge_default_name)).assertCountEquals(2)
        rule.onNodeWithText(string(R.string.status_error)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.settings_bridge_pinned)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.error_unauthorized)).assertIsDisplayed()

        rule.onNodeWithTag(RECONNECT_TAG).performScrollTo().performClick()
        rule.onNodeWithTag(DISCONNECT_TAG).performScrollTo().performClick()
        rule.onNodeWithText(string(R.string.action_cancel)).performClick()
        rule.onNodeWithTag(DISCONNECT_TAG).performScrollTo().performClick()
        rule.onNodeWithTag(CONFIRM_DISCONNECT_TAG).performClick()
        rule.onNodeWithContentDescription(string(R.string.label_back)).performClick()

        assertEquals(listOf("setup", "disconnect", "back"), calls)
    }

    @Test
    fun `missing bridge offers to connect and statuses have labels`() {
        var state by mutableStateOf(BridgeSettingsUiState())
        rule.setThemedContent { PhoneBridgeSection(state, { calls += "setup" }, {}) }

        rule.onNodeWithText(string(R.string.settings_bridge_none)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.action_connect_bridge)).performClick()

        state = connected.copy(name = "Hue", pinned = false, status = BridgeStatus.OFFLINE, error = null, bridgeId = null)
        rule.onNodeWithText(string(R.string.settings_bridge_not_pinned)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.status_offline)).assertIsDisplayed()

        assertEquals(listOf("setup"), calls)
        assertEquals(R.string.status_connected, BridgeStatus.CONNECTED.labelRes())
        assertEquals(R.string.status_connecting, BridgeStatus.CONNECTING.labelRes())
    }

    @Test
    fun `segmented buttons switch between phone and server`() {
        rule.setThemedContent { HueBridgeSettingsScreen({}, phone = { Text("phone side") }, server = { Text("server side") }) }

        rule.onNodeWithText("phone side").assertIsDisplayed()
        rule.onNodeWithTag(bridgeOwnerTag(BridgeOwner.SERVER)).performClick()
        rule.onNodeWithText("server side").assertIsDisplayed()
        rule.onNodeWithText("phone side").assertDoesNotExist()
    }

    @Test
    fun `route disconnects through the pairing service`() {
        val settings = BridgeSettingsRepository(FakePreferencesDataStore(), FakeCipher())
        runBlocking { settings.save(SampleConnection) }
        val pairing = FakeBridgePairing()
        val viewModel = BridgeSettingsViewModel(settings, homeRepository(scope, settings.connection, FakeApiFactory()), pairing)
        rule.setThemedContent {
            HueBridgeSettingsScreen({}, phone = { PhoneBridgeRoute({}, viewModel) }, server = {})
        }

        rule.waitUntil(5_000) { viewModel.uiState.value.status == BridgeStatus.CONNECTED }
        rule.onAllNodesWithText("Hue Bridge").assertCountEquals(2)
        rule.onNodeWithTag(DISCONNECT_TAG).performScrollTo().performClick()
        rule.onNodeWithTag(CONFIRM_DISCONNECT_TAG).performClick()
        rule.waitUntil(5_000) { pairing.disconnected == 1 }
    }
}
