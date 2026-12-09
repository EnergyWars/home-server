package com.wafflehq.lightdeck.ui.heating

import android.app.Application
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.connection.ConnectionMode
import com.wafflehq.lightdeck.data.trv.Thermostat
import com.wafflehq.lightdeck.domain.trv.TrvDevice
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.FakeTrvRadio
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lightdeck.testutil.TestServerConnection
import com.wafflehq.lightdeck.testutil.ThermostatHarness
import com.wafflehq.lightdeck.testutil.choose
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.testutil.tap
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
class HeatingLockedTest {
    @get:Rule(order = 0)
    val main = MainDispatcherRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private val api = FakeHomeServerApi().apply {
        sensorList = listOf(ServerTestData.climateSensor, ServerTestData.contactSensor)
        lockList = listOf(ServerTestData.heatingLock)
        activeLockIds = setOf(ServerTestData.heatingLock.id)
    }

    private val thermostat = Thermostat(
        TrvDevice(ServerTestData.VALVE_ADDRESS, "Bedroom"), onServer = true, onPhone = false, serverValve = ServerTestData.valve,
    )

    private val locked = HeatingUiState(
        loading = false,
        thermostats = listOf(thermostat),
        selected = thermostat,
        status = ValveStatusDto(currentCelsius = 18.0, targetCelsius = 4.0),
        lockedBy = listOf("Window open"),
        roomSensors = listOf(ServerTestData.climateSensor),
    )

    @Test
    fun `view model shows active locks and assigns a room sensor`() {
        val radio = FakeTrvRadio()
        val harness = ThermostatHarness(radio, api = api, mode = ConnectionMode.SERVER, server = TestServerConnection)
        val viewModel = HeatingViewModel(radio, harness.client, harness.settings, harness.directory, api, harness.locks)

        assertEquals(listOf("Window open"), viewModel.uiState.value.lockedBy)
        assertEquals(listOf(ServerTestData.climateSensor), viewModel.uiState.value.roomSensors)

        viewModel.setExternalSensor(ServerTestData.CLIMATE_ADDRESS)

        assertTrue(api.calls.contains("setExternalSensor(${ServerTestData.VALVE_ADDRESS},${ServerTestData.CLIMATE_ADDRESS})"))
        assertEquals(ServerTestData.CLIMATE_ADDRESS, viewModel.uiState.value.externalSensor)
    }

    @Test
    fun `locked thermostat disables everything that heats`() {
        rule.setThemedContent { HeatingScreen(locked, HeatingActions(), {}, {}, {}) }

        rule.onNodeWithTag(HEATING_LOCK_TAG).assertExists()
        rule.onNodeWithText(string(R.string.heating_locked_by, "Window open")).assertExists()
        rule.onNodeWithText(string(R.string.heating_warmer)).assertIsNotEnabled()
        rule.onNodeWithTag(HEATING_BOOST_TAG).assertIsNotEnabled()
        rule.onNodeWithTag(heatingStageTag(HeatingStage.THREE)).assertIsNotEnabled()
        rule.onNodeWithTag(heatingStageTag(HeatingStage.entries.first())).assertIsEnabled()
    }

    @Test
    fun `room sensor can be chosen for server thermostats`() {
        val chosen = mutableListOf<String?>()
        rule.setThemedContent { HeatingScreen(locked, HeatingActions(onExternalSensor = { chosen += it }), {}, {}, {}) }

        rule.choose(HEATING_ROOM_SENSOR_TAG, "Living climate")

        assertEquals(listOf<String?>(ServerTestData.CLIMATE_ADDRESS), chosen)
    }

    @Test
    fun `missing thermometer is explained and phone pairing is confirmed first`() {
        var paired = 0
        val state = locked.copy(roomSensors = emptyList())
        rule.setThemedContent { HeatingScreen(state, HeatingActions(onPairPhone = { paired++ }), {}, {}, {}) }

        rule.onNodeWithTag(HEATING_ROOM_SENSOR_HINT_TAG).assertExists()
        rule.onNodeWithTag(HEATING_PAIR_PHONE_TAG).tap()
        assertEquals(0, paired)
        rule.onNodeWithTag(HEATING_PAIR_PHONE_CONFIRM_TAG).performClick()

        assertEquals(1, paired)
    }
}
