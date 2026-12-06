package com.wafflehq.lightdeck.ui.sensors

import android.app.Application
import androidx.compose.material3.SnackbarHostState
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
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.domain.model.BridgeConnection
import com.wafflehq.lightdeck.domain.model.DeviceBattery
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.model.LightLevelReading
import com.wafflehq.lightdeck.domain.model.MotionSensor
import com.wafflehq.lightdeck.domain.model.TemperatureReading
import com.wafflehq.lightdeck.testutil.FakeApiFactory
import com.wafflehq.lightdeck.testutil.FakeHueApi
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.SampleConnection
import com.wafflehq.lightdeck.testutil.homeRepository
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.ui.components.LOADING_TAG
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w420dp-h2400dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SensorsScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @After
    fun tearDown() = scope.cancel()

    private val actions = SensorsActions(
        onMotionEnabled = { motion, enabled -> calls += "${motion.id}:$enabled" },
        onRefresh = { calls += "refresh" },
        onSetup = { calls += "setup" },
    )

    private fun motion(id: String, enabled: Boolean, detected: Boolean?) =
        MotionSensor(id, "dev-$id", "", enabled, detected)

    @Test
    fun `sensor readings motion states and batteries are shown`() {
        val state = SensorsUiState.Ready(
            sensors = listOf(
                SensorDevice(
                    "dev-a", "Hallway", motion("a", true, true),
                    TemperatureReading("t", "dev-a", "Hallway", 21.5), LightLevelReading("l", "dev-a", "Hallway", 12),
                    DeviceBattery("dev-a", "Hallway", 90, low = false),
                ),
                SensorDevice("dev-b", "", motion("b", false, null), null, null, null),
                SensorDevice("dev-c", "Kitchen", motion("c", true, false), null, null, null),
                SensorDevice("dev-d", "Bath", motion("d", true, null), null, null, null),
            ),
            batteries = listOf(DeviceBattery("dev-x", "", 4, low = true)),
        )
        rule.setThemedContent { SensorsScreen(state, actions, SnackbarHostState(), {}, {}, {}) }

        rule.onAllNodesWithText("Hallway").assertCountEquals(2)
        rule.onNodeWithText(string(R.string.motion_detected)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.motion_disabled)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.motion_none)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.motion_unknown)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.value_lux, 12)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.value_percent, 4)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.label_batteries)).assertIsDisplayed()
        rule.onNodeWithTag(MOTION_TOGGLE_TAG + "a").performClick()
        rule.onNodeWithTag(MOTION_TOGGLE_TAG + "b").performClick()
        rule.onNodeWithContentDescription(string(R.string.cd_refresh)).performClick()

        assertEquals(listOf("a:false", "b:true", "refresh"), calls)
    }

    @Test
    fun `empty loading and error states`() {
        var state by mutableStateOf<SensorsUiState>(SensorsUiState.Ready(emptyList(), emptyList()))
        rule.setThemedContent { SensorsScreen(state, actions, SnackbarHostState(), {}, {}, {}) }
        rule.onNodeWithText(string(R.string.sensors_empty)).assertIsDisplayed()

        state = SensorsUiState.Loading
        rule.onNodeWithTag(LOADING_TAG).assertIsDisplayed()

        state = SensorsUiState.NotConfigured
        rule.onNodeWithText(string(R.string.action_connect_bridge)).performClick()

        state = SensorsUiState.Failed(HueError.UNAUTHORIZED)
        rule.onNodeWithText(string(R.string.error_unauthorized)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.action_connect_bridge)).performClick()

        assertEquals(listOf("setup", "setup"), calls)
    }

    @Test
    fun `route toggles motion sensors through the bridge`() {
        val api = FakeHueApi()
        val home = homeRepository(scope, MutableStateFlow<BridgeConnection?>(SampleConnection), FakeApiFactory(api), interval = 0L)
        val viewModel = SensorsViewModel(home, SettingsRepository(FakePreferencesDataStore()))
        rule.setThemedContent { SensorsRoute({}, {}, {}, {}, viewModel) }

        rule.waitUntil(5_000) { viewModel.uiState.value is SensorsUiState.Ready }
        rule.onNodeWithTag(MOTION_TOGGLE_TAG + "m1").performClick()
        rule.waitUntil(5_000) { api.motionChanges.isNotEmpty() }
        rule.onNodeWithText(string(R.string.action_enable_motion)).assertIsDisplayed()
        assertEquals(listOf("m1" to false), api.motionChanges)
    }
}
