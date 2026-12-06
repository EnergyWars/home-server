package com.wafflehq.lightdeck.ui.setup

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.model.BridgeInfo
import com.wafflehq.lightdeck.domain.model.DiscoveredBridge
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.testutil.FakeBridgePairing
import com.wafflehq.lightdeck.testutil.SampleBridgeInfo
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
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SetupScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()

    private val actions = SetupActions(
        onHostChange = { calls += "host:$it" },
        onDiscover = { calls += "discover" },
        onSelectBridge = { calls += "select:${it.host}" },
        onCheckHost = { calls += "check" },
        onStartPairing = { calls += "pair" },
        onCancelPairing = { calls += "cancel" },
        onAppKeyChange = { calls += "key:$it" },
        onConnectWithKey = { calls += "useKey" },
        onBackStep = { calls += "backStep" },
    )

    private fun show(initial: SetupUiState): (SetupUiState) -> Unit {
        var state by mutableStateOf(initial)
        rule.setThemedContent { SetupScreen(state, { calls += "back" }, actions) }
        return { state = it }
    }

    @Test
    fun `host step offers discovery and manual entry`() {
        val update = show(SetupUiState(discovered = listOf(DiscoveredBridge("a", "10.0.0.2")), host = "10.0.0.2"))

        rule.onNodeWithTag(DISCOVER_TAG).performClick()
        rule.onNodeWithTag(DISCOVERED_TAG + "10.0.0.2").performScrollTo().performClick()
        rule.onNodeWithTag(HOST_FIELD_TAG).performScrollTo().performTextReplacement("bridge.local")
        rule.onNodeWithTag(CHECK_HOST_TAG).performScrollTo().performClick()
        rule.onNodeWithContentDescription(string(R.string.label_back)).performClick()

        update(SetupUiState(discoverySearched = true, host = "", hostInvalid = true))
        rule.onNodeWithText(string(R.string.setup_none_found)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.setup_host_invalid)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(CHECK_HOST_TAG).assertIsNotEnabled()

        update(SetupUiState(discovering = true, error = HueError.UNREACHABLE))
        rule.onNodeWithTag(SETUP_ERROR_TAG).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.setup_searching)).assertIsDisplayed()

        assertEquals(listOf("discover", "select:10.0.0.2", "host:bridge.local", "check", "back"), calls)
    }

    @Test
    fun `link button step pairs or uses an existing key`() {
        val update = show(SetupUiState(step = SetupStep.LINK_BUTTON, bridge = SampleBridgeInfo, appKey = "abc"))

        rule.onNodeWithText("Hue Bridge").assertExists()
        rule.onNodeWithTag(PAIR_TAG).performScrollTo().performClick()
        rule.onNodeWithTag(APP_KEY_FIELD_TAG).performScrollTo().performTextReplacement("key")
        rule.onNodeWithTag(USE_KEY_TAG).performScrollTo().performClick()
        rule.onNodeWithTag(BACK_STEP_TAG).performScrollTo().performClick()

        update(SetupUiState(step = SetupStep.LINK_BUTTON, bridge = BridgeInfo("10.0.0.3", "id", "", null)))
        rule.onNodeWithText(string(R.string.setup_bridge_default_name)).assertExists()
        rule.onNodeWithTag(USE_KEY_TAG).assertIsNotEnabled()

        assertEquals(listOf("pair", "key:key", "useKey", "backStep"), calls)
    }

    @Test
    fun `pairing and checking steps show progress`() {
        val update = show(SetupUiState(step = SetupStep.PAIRING, bridge = SampleBridgeInfo, secondsLeft = 12))

        rule.onNodeWithTag(PAIRING_PROGRESS_TAG).assertIsDisplayed()
        rule.onNodeWithText(plural(R.plurals.setup_pairing_seconds, 12)).assertIsDisplayed()
        rule.onNodeWithTag(CANCEL_PAIRING_TAG).performClick()

        update(SetupUiState(step = SetupStep.CHECKING))
        rule.onNodeWithTag(CHECKING_TAG).assertIsDisplayed()
        update(SetupUiState(step = SetupStep.DONE))
        rule.onNodeWithTag(CHECKING_TAG).assertIsDisplayed()

        assertEquals(listOf("cancel"), calls)
    }

    @Test
    fun `route completes the pairing flow`() {
        val pairing = FakeBridgePairing()
        val viewModel = SetupViewModel(pairing)
        var done = 0
        rule.setThemedContent { SetupRoute(onBack = {}, onDone = { done++ }, viewModel = viewModel) }

        rule.onNodeWithTag(HOST_FIELD_TAG).performScrollTo().performTextReplacement("192.168.1.50")
        rule.onNodeWithTag(CHECK_HOST_TAG).performScrollTo().performClick()
        rule.waitUntil(5_000) { viewModel.state.value.step == SetupStep.LINK_BUTTON }
        rule.onNodeWithTag(PAIR_TAG).performScrollTo().performClick()
        rule.waitUntil(5_000) { done == 1 }

        assertEquals(listOf("192.168.1.50"), pairing.inspectedHosts)
        assertEquals(1, pairing.pairAttempts)
    }
}
