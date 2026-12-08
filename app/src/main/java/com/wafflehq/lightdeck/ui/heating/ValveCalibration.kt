package com.wafflehq.lightdeck.ui.heating

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.ui.components.BigActionButton
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.components.AppBanner
import com.wafflehq.lib.uicore.components.AppBannerRole
import com.wafflehq.lib.uicore.components.AppBannerVariant
import com.wafflehq.lib.uicore.components.AppDialog

@Composable
internal fun ValveCalibrationAction(state: HeatingUiState, onCalibrate: () -> Unit) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    BigActionButton(
        text = stringResource(R.string.heating_valve_calibration_open),
        icon = Icons.Outlined.Tune,
        role = AppButtonRole.Neutral,
        variant = AppButtonVariant.Tonal,
        onClick = { confirming = true },
        enabled = !state.busy,
        modifier = Modifier.fillMaxWidth().testTag(HEATING_VALVE_CALIBRATION_OPEN_TAG),
    )
    if (confirming) {
        AppDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.heating_valve_calibration_title)) },
            text = { Text(stringResource(R.string.heating_valve_calibration_message)) },
            confirmButton = {
                AppButton(
                    text = stringResource(R.string.heating_valve_calibration_start),
                    role = AppButtonRole.Primary,
                    variant = AppButtonVariant.Tonal,
                    onClick = {
                        confirming = false
                        onCalibrate()
                    },
                    modifier = Modifier.testTag(HEATING_VALVE_CALIBRATION_CONFIRM_TAG),
                )
            },
            dismissButton = {
                AppButton(
                    text = stringResource(R.string.action_cancel),
                    role = AppButtonRole.Neutral,
                    variant = AppButtonVariant.Text,
                    onClick = { confirming = false },
                )
            },
        )
    }
}

@Composable
internal fun ValveCalibrationStartedBanner() {
    AppBanner(
        text = stringResource(R.string.heating_valve_calibration_started),
        role = AppBannerRole.Primary,
        variant = AppBannerVariant.Card,
        icon = Icons.Outlined.Info,
        modifier = Modifier.testTag(HEATING_VALVE_CALIBRATION_STARTED_TAG),
    )
}

const val HEATING_VALVE_CALIBRATION_OPEN_TAG = "heating_valve_calibration_open"
const val HEATING_VALVE_CALIBRATION_CONFIRM_TAG = "heating_valve_calibration_confirm"
const val HEATING_VALVE_CALIBRATION_STARTED_TAG = "heating_valve_calibration_started"
