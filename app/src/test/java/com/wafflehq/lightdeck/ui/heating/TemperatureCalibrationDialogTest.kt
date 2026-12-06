package com.wafflehq.lightdeck.ui.heating

import com.wafflehq.lightdeck.data.trv.Thermostat
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.trv.TrvDevice
import com.wafflehq.lightdeck.testutil.TRV_ADDRESS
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
class TemperatureCalibrationDialogTest {

    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()
    private val actions = HeatingActions(
        onLoadCalibration = { calls += "calibration" },
        onSetTemperatureOffset = { calls += "offset:$it" },
    )
    private var state by mutableStateOf(HeatingUiState(loading = false))
    private val paired = HeatingUiState(
        loading = false,
        selected = Thermostat(TrvDevice(TRV_ADDRESS, "Bath"), onServer = false, onPhone = true),
        status = ValveStatusDto(19.5, 21.0, 40, false),
    )

    private fun show(initial: HeatingUiState) {
        state = initial
        rule.setThemedContent { HeatingScreen(state, actions, {}, {}, {}) }
    }

    private fun openCalibration() {
        rule.onNodeWithTag(HEATING_CALIBRATION_OPEN_TAG).performScrollTo().performClick()
    }

    private fun offset(celsius: Double) = string(R.string.heating_offset, celsius)

    @Test
    fun `calibration turns the room temperature into an offset`() {
        show(paired.copy(status = ValveStatusDto(26.8, 21.0, 40, false), temperatureOffset = 0.0))

        openCalibration()
        rule.onNodeWithText(string(R.string.heating_calibration_measured, string(R.string.heating_celsius, 26.8)))
            .assertIsDisplayed()
        rule.onNodeWithTag(HEATING_CALIBRATION_OFFSET_TAG)
            .assertTextEquals(string(R.string.heating_calibration_current_offset, offset(0.0)))
        rule.onNodeWithTag(HEATING_CALIBRATION_RESET_TAG).assertDoesNotExist()
        rule.onNodeWithTag(HEATING_CALIBRATION_APPLY_TAG).assertIsNotEnabled()
        rule.onNodeWithTag(HEATING_CALIBRATION_FIELD_TAG).performTextInput("23,0")
        rule.onNodeWithText(string(R.string.heating_calibration_new_offset, offset(-3.8))).assertIsDisplayed()
        rule.onNodeWithTag(HEATING_CALIBRATION_APPLY_TAG).assertIsEnabled().performClick()

        assertEquals(listOf("calibration", "offset:-3.8"), calls)
        rule.onNodeWithTag(HEATING_CALIBRATION_FIELD_TAG).assertDoesNotExist()
    }

    @Test
    fun `implausible room temperatures cannot be applied`() {
        show(paired.copy(temperatureOffset = 0.0))

        openCalibration()
        rule.onNodeWithTag(HEATING_CALIBRATION_FIELD_TAG).performTextInput("2")

        rule.onNodeWithText(string(R.string.heating_calibration_invalid, 12.5)).assertIsDisplayed()
        rule.onNodeWithTag(HEATING_CALIBRATION_APPLY_TAG).assertIsNotEnabled()
    }

    @Test
    fun `calibration cannot be opened while the thermostat is busy`() {
        show(paired.copy(runningOperations = 1))

        rule.onNodeWithTag(HEATING_CALIBRATION_OPEN_TAG).assertIsNotEnabled()
    }

    @Test
    fun `loading calibration shows progress and no input check`() {
        show(paired)

        openCalibration()
        state = paired.copy(runningOperations = 1)
        rule.onNodeWithTag(HEATING_CALIBRATION_PROGRESS_TAG).assertIsDisplayed()
        rule.onNodeWithTag(HEATING_CALIBRATION_OFFSET_TAG)
            .assertTextEquals(string(R.string.heating_calibration_current_offset, string(R.string.heating_unknown_value)))
        rule.onNodeWithTag(HEATING_CALIBRATION_FIELD_TAG).performTextInput("2")
        rule.onNodeWithText(string(R.string.heating_calibration_invalid, 12.5)).assertDoesNotExist()
        rule.onNodeWithTag(HEATING_CALIBRATION_APPLY_TAG).assertIsNotEnabled()
        rule.onNodeWithText(string(R.string.action_cancel)).performClick()

        assertEquals(listOf("calibration"), calls)
        rule.onNodeWithTag(HEATING_CALIBRATION_FIELD_TAG).assertDoesNotExist()
    }

    @Test
    fun `an active correction is shown and can be reset`() {
        show(paired.copy(temperatureOffset = -3.8))

        rule.onNodeWithText(string(R.string.heating_offset_active, offset(-3.8))).assertIsDisplayed()
        openCalibration()
        rule.onNodeWithTag(HEATING_CALIBRATION_RESET_TAG).performClick()

        assertEquals(listOf("calibration", "offset:0.0"), calls)
    }
}
