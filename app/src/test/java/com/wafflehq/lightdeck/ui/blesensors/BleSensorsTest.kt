package com.wafflehq.lightdeck.ui.blesensors

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.ServerHomeFixture
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.testutil.tap
import com.wafflehq.lightdeck.ui.components.Shell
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
class BleSensorsTest {
    @get:Rule(order = 0)
    val main = MainDispatcherRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private val api = FakeHomeServerApi().apply { sensorList = listOf(ServerTestData.contactSensor) }
    private val calls = mutableListOf<String>()
    private val actions = BleSensorsActions(
        onScan = { calls += "scan" },
        onAdd = { candidate, name -> calls += "add ${candidate.address} $name" },
        onRename = { address, name -> calls += "rename $address $name" },
        onRemove = { calls += "remove $it" },
    )

    @Test
    fun `view model scans adds renames and removes`() {
        val viewModel = BleSensorsViewModel(api, ServerHomeFixture(api).data)

        viewModel.refresh()
        viewModel.scan()
        assertEquals(listOf(ServerTestData.sensorCandidate), viewModel.uiState.value.candidates)
        viewModel.add(ServerTestData.sensorCandidate, " Door ")
        assertTrue(viewModel.uiState.value.candidates.orEmpty().isEmpty())
        assertEquals(listOf("Window", "Door"), viewModel.uiState.value.sensors?.map { it.name })
        viewModel.rename(ServerTestData.CONTACT_ADDRESS, "Kitchen")
        viewModel.rename(ServerTestData.CONTACT_ADDRESS, "  ")
        viewModel.remove(ServerTestData.sensorCandidate.address)

        assertEquals(listOf("Kitchen"), viewModel.uiState.value.sensors?.map { it.name })
        assertEquals(1, api.calls.count { it.startsWith("renameSensor") })
    }

    @Test
    fun `view model reports errors`() {
        api.failures["scanSensors"] = ServerException(ServerException.NETWORK)
        val viewModel = BleSensorsViewModel(api, ServerHomeFixture(api).data)

        viewModel.scan()

        assertTrue(viewModel.error.value != null)
    }

    @Test
    fun `content shows readings and handles sensors`() {
        val state = BleSensorsState(
            sensors = listOf(ServerTestData.contactSensor, ServerTestData.climateSensor),
            candidates = listOf(ServerTestData.sensorCandidate),
        )
        rule.setThemedContent { BleSensorsContent(Shell(), state, null, false, actions) }

        rule.onNodeWithText(string(R.string.state_open)).assertExists()
        rule.onNodeWithText(string(R.string.sensor_stale)).assertExists()
        rule.onNodeWithText(string(R.string.sensor_battery_low)).assertExists()
        rule.onNodeWithText(string(R.string.sensor_never_seen)).assertExists()

        rule.onNodeWithTag(BleSensorsTags.add(ServerTestData.sensorCandidate.address)).tap()
        rule.onNodeWithTag(BleSensorsTags.NAME).performTextReplacement("Patio")
        rule.onNodeWithTag(BleSensorsTags.CONFIRM).performClick()
        rule.onNodeWithTag(BleSensorsTags.rename(ServerTestData.CONTACT_ADDRESS)).tap()
        rule.onNodeWithTag(BleSensorsTags.NAME).performTextReplacement("Bath")
        rule.onNodeWithTag(BleSensorsTags.CONFIRM).performClick()
        rule.onNodeWithTag(BleSensorsTags.delete(ServerTestData.CONTACT_ADDRESS)).tap()
        rule.onNodeWithText("Delete").performClick()
        rule.onNodeWithTag(BleSensorsTags.SCAN).performClick()

        assertEquals(
            listOf(
                "add ${ServerTestData.sensorCandidate.address} Patio",
                "rename ${ServerTestData.CONTACT_ADDRESS} Bath",
                "remove ${ServerTestData.CONTACT_ADDRESS}",
                "scan",
            ),
            calls,
        )
    }

    @Test
    fun `content explains empty states`() {
        rule.setThemedContent { BleSensorsContent(Shell(), BleSensorsState(emptyList(), emptyList()), null, false, actions) }

        rule.onNodeWithText(string(R.string.sensor_hub_empty)).assertExists()
        rule.onNodeWithText(string(R.string.sensor_found_none)).assertExists()
    }
}
