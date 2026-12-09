package com.wafflehq.lightdeck.ui.heating

import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.lightdeck.testutil.ThermostatHarness
import com.wafflehq.lightdeck.data.trv.Thermostat
import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.shared.model.ValveIssue
import com.wafflehq.homeserver.core.valve.ValveError
import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.trv.TrvCandidate
import com.wafflehq.lightdeck.domain.trv.TrvDevice
import com.wafflehq.lightdeck.testutil.FakeTrvRadio
import com.wafflehq.lightdeck.testutil.TRV_ADDRESS
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.ui.components.LOADING_TAG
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
class HeatingScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()
    private val actions = HeatingActions(
        onSearch = { calls += "search" },
        onStopSearch = { calls += "stop" },
        onPair = { calls += "pair:${it.address}" },
        onRefresh = { calls += "refresh" },
        onWarmer = { calls += "warmer" },
        onColder = { calls += "colder" },
        onBoost = { calls += "boost" },
        onStage = { calls += "stage:${it.level}" },
        onRemove = { calls += "remove" },
        onGrantPermission = { calls += "grant" },
        onCalibrateValve = { calls += "calibrateValve" },
    )
    private var state by mutableStateOf(HeatingUiState(loading = false))
    private val paired = HeatingUiState(
        loading = false,
        selected = Thermostat(TrvDevice(TRV_ADDRESS, "Bath"), onServer = false, onPhone = true),
        status = ValveStatusDto(19.5, 21.0, 40, false),
        batteryPercent = 77,
    )

    private fun show(initial: HeatingUiState) {
        state = initial
        rule.setThemedContent { HeatingScreen(state, actions, {}, {}, {}) }
    }

    private fun click(textRes: Int) = rule.onNodeWithText(string(textRes)).performScrollTo().performClick()

    @Test
    fun `loading shows a progress indicator`() {
        show(HeatingUiState())

        rule.onNodeWithTag(LOADING_TAG).assertIsDisplayed()
    }

    @Test
    fun `unpaired state explains pairing and offers a search`() {
        show(HeatingUiState(loading = false))

        rule.onNodeWithText(string(R.string.heating_pair_steps)).assertIsDisplayed()
        click(R.string.heating_search)

        assertEquals(listOf("search"), calls)
    }

    @Test
    fun `found devices can be paired while searching`() {
        show(
            HeatingUiState(
                loading = false,
                searching = true,
                candidates = listOf(TrvCandidate(TRV_ADDRESS, null, -55, false)),
            ),
        )

        rule.onNodeWithText(string(R.string.heating_unnamed_device)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.heating_device_info, TRV_ADDRESS, -55)).assertIsDisplayed()
        rule.onNodeWithTag(heatingPairTag(TRV_ADDRESS)).performClick()
        click(R.string.heating_stop_search)

        assertEquals(listOf("pair:$TRV_ADDRESS", "stop"), calls)
    }

    @Test
    fun `devices without signal strength show only their address`() {
        show(HeatingUiState(loading = false, candidates = listOf(TrvCandidate(TRV_ADDRESS, null, null, false))))

        rule.onNodeWithText(TRV_ADDRESS).assertIsDisplayed()
        rule.onNodeWithText("dBm", substring = true).assertDoesNotExist()
    }

    @Test
    fun `empty searches and running pairing are reported`() {
        show(HeatingUiState(loading = false, searched = true))
        rule.onNodeWithText(string(R.string.heating_nothing_found)).assertIsDisplayed()

        state = HeatingUiState(loading = false, pairingAddress = TRV_ADDRESS)
        rule.onNodeWithText(string(R.string.heating_pairing)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.heating_search)).assertDoesNotExist()
    }

    @Test
    fun `failures show their message detail and permission action`() {
        show(HeatingUiState(loading = false, failure = TrvFailure(ValveError.PERMISSION_MISSING)))
        click(R.string.heating_grant_permission)
        assertEquals(listOf("grant"), calls)

        state = HeatingUiState(loading = false, failure = TrvFailure(ValveError.PROTOCOL, "bad frame"))
        val expected = string(R.string.heating_error_protocol) + "\n" + string(R.string.heating_error_detail, "bad frame")
        rule.onNodeWithText(expected).assertIsDisplayed()
    }

    @Test
    fun `a linked room sensor provides the effective temperature`() {
        val valve = ValveDto("AA:BB:CC:DD:EE:FF", "Bath", externalSensor = "11:22:33:44:55:66", externalCelsius = 17.5)
        show(paired.copy(selected = paired.selected?.copy(onServer = true, serverValve = valve)))

        rule.onNodeWithText(string(R.string.heating_effective, string(R.string.heating_celsius, 17.5))).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.heating_current, string(R.string.heating_celsius, 19.5))).assertIsDisplayed()
    }

    @Test
    fun `paired thermostat shows values and reports actions`() {
        show(paired)

        rule.onNodeWithTag(HEATING_TARGET_TAG).assertTextEquals(string(R.string.heating_celsius, 21.0))
        rule.onNodeWithText(string(R.string.heating_current, string(R.string.heating_celsius, 19.5))).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.heating_valve, 40)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.heating_battery, 77)).assertIsDisplayed()
        click(R.string.heating_warmer)
        click(R.string.heating_colder)
        click(R.string.heating_boost_start)
        rule.onNodeWithContentDescription(string(R.string.cd_refresh)).performClick()

        assertEquals(listOf("warmer", "colder", "boost", "refresh"), calls)
    }

    @Test
    fun `temperature mode is announced and stages can be chosen`() {
        show(paired)

        rule.onNodeWithTag(HEATING_MODE_TAG).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.heating_mode_temperature)).assertIsDisplayed()
        HeatingStage.entries.forEach {
            rule.onNodeWithTag(heatingStageTag(it)).performScrollTo().assertIsNotSelected().performClick()
        }

        assertEquals(listOf("stage:0", "stage:1", "stage:2", "stage:3", "stage:4", "stage:5"), calls)
    }

    @Test
    fun `stage mode replaces the target temperature with the stage`() {
        show(paired.copy(status = ValveStatusDto(19.5, 4.0, 35, false, minValvePercent = 35)))

        rule.onNodeWithText(string(R.string.heating_mode_stage)).assertIsDisplayed()
        rule.onNodeWithTag(HEATING_STAGE_TAG).assertTextEquals("3")
        rule.onNodeWithTag(HEATING_TARGET_TAG).assertDoesNotExist()
        rule.onNodeWithTag(heatingStageTag(HeatingStage.THREE)).assertIsSelected()
        click(R.string.heating_colder)
        click(R.string.heating_warmer)

        assertEquals(listOf("colder", "warmer"), calls)
    }

    @Test
    fun `manual mode shows the fixed position`() {
        show(paired.copy(status = ValveStatusDto(19.5, 21.0, 40, false, thermostatEnabled = false)))

        rule.onNodeWithText(string(R.string.heating_mode_manual)).assertIsDisplayed()
        rule.onNodeWithTag(HEATING_POSITION_TAG).assertTextEquals(string(R.string.heating_percent, 40))
        rule.onNodeWithTag(HEATING_TARGET_TAG).assertDoesNotExist()
    }

    @Test
    fun `an unknown battery level is still visible`() {
        show(paired.copy(batteryPercent = null))

        rule.onNodeWithText(string(R.string.heating_battery_unknown)).assertIsDisplayed()
    }

    @Test
    fun `boost state issues and limits are reflected`() {
        show(
            paired.copy(
                status = ValveStatusDto(null, 30.0, null, true, ValveIssue.entries.toSet()),
                runningOperations = 0,
            ),
        )

        rule.onNodeWithText(string(R.string.heating_boost_stop)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.heating_warmer)).assertIsNotEnabled()
        ValveIssue.entries.forEach { rule.onNodeWithText(string(it.messageRes())).assertIsDisplayed() }
    }

    @Test
    fun `without status the controls are disabled`() {
        show(paired.copy(status = null, runningOperations = 1))

        rule.onNodeWithTag(HEATING_TARGET_TAG).assertTextEquals(string(R.string.heating_unknown_value))
        rule.onNodeWithText(string(R.string.heating_colder)).assertIsNotEnabled()
        rule.onNodeWithText(string(R.string.heating_boost_start)).assertIsNotEnabled()
        rule.onNodeWithTag(HEATING_PROGRESS_TAG).assertIsDisplayed()
    }

    @Test
    fun `removing asks for confirmation`() {
        show(paired)

        rule.onNodeWithTag(HEATING_REMOVE_TAG).performScrollTo().performClick()
        rule.onNodeWithText(string(R.string.action_cancel)).performClick()
        rule.onNodeWithTag(HEATING_REMOVE_TAG).performClick()
        rule.onNodeWithTag(HEATING_CONFIRM_REMOVE_TAG).performClick()

        assertEquals(listOf("remove"), calls)
    }

    @Test
    fun `valve calibration asks for confirmation`() {
        show(paired)

        rule.onNodeWithTag(HEATING_VALVE_CALIBRATION_OPEN_TAG).performScrollTo().performClick()
        rule.onNodeWithText(string(R.string.heating_valve_calibration_message)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.action_cancel)).performClick()
        assertEquals(emptyList<String>(), calls)
        rule.onNodeWithTag(HEATING_VALVE_CALIBRATION_OPEN_TAG).performClick()
        rule.onNodeWithTag(HEATING_VALVE_CALIBRATION_CONFIRM_TAG).performClick()

        assertEquals(listOf("calibrateValve"), calls)
    }

    @Test
    fun `valve calibration is disabled while busy and announced when started`() {
        show(paired.copy(runningOperations = 1))
        rule.onNodeWithTag(HEATING_VALVE_CALIBRATION_OPEN_TAG).performScrollTo().assertIsNotEnabled()

        state = paired.copy(valveCalibrationStarted = true)
        rule.onNodeWithTag(HEATING_VALVE_CALIBRATION_STARTED_TAG).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `every error has its own message`() {
        assertEquals(ValveError.entries.size, ValveError.entries.map { it.messageRes() }.toSet().size)
    }

    @Test
    fun `route shows the view model state`() {
        val radio = FakeTrvRadio()
        val viewModel = ThermostatHarness(radio).let { HeatingViewModel(radio, it.client, it.settings, it.directory, it.api, it.locks) }
        rule.setThemedContent { HeatingRoute({}, {}, {}, viewModel) }

        rule.onNodeWithText(string(R.string.heating_pair_title)).assertIsDisplayed()
    }
}
