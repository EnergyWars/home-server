package com.wafflehq.lightdeck.ui.heating

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.trv.TrvTemperatureOffset
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.components.AppDialog
import com.wafflehq.lib.uicore.components.AppLinearProgress
import com.wafflehq.lib.uicore.components.AppTextField
import com.wafflehq.lib.uicore.theme.AppSpacing

@Composable
internal fun TemperatureCalibrationDialog(
    state: HeatingUiState,
    onApply: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var reference by rememberSaveable { mutableStateOf("") }
    val measured = state.status?.currentCelsius
    val offset = state.temperatureOffset
    val proposed = proposedOffset(reference, measured, offset)
    val invalid = reference.isNotBlank() && measured != null && offset != null && proposed == null
    val ready = !state.busy && measured != null && offset != null
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.heating_calibration_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                Text(stringResource(R.string.heating_calibration_explanation), style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = stringResource(R.string.heating_calibration_measured, temperatureText(measured)),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.heating_calibration_current_offset, offsetText(offset)),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag(HEATING_CALIBRATION_OFFSET_TAG),
                )
                if (state.busy) {
                    AppLinearProgress(modifier = Modifier.fillMaxWidth().testTag(HEATING_CALIBRATION_PROGRESS_TAG))
                }
                AppTextField(
                    value = reference,
                    onValueChange = { reference = it },
                    label = { Text(stringResource(R.string.heating_calibration_reference_label)) },
                    singleLine = true,
                    isError = invalid,
                    supportingText = when {
                        invalid -> {
                            { Text(stringResource(R.string.heating_calibration_invalid, TrvTemperatureOffset.LIMIT_CELSIUS)) }
                        }
                        proposed != null -> {
                            { Text(stringResource(R.string.heating_calibration_new_offset, offsetText(proposed))) }
                        }
                        else -> null
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag(HEATING_CALIBRATION_FIELD_TAG),
                )
                Text(
                    text = stringResource(R.string.heating_calibration_delay_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (offset != null && offset != 0.0) {
                    AppButton(
                        text = stringResource(R.string.heating_calibration_reset),
                        role = AppButtonRole.Neutral,
                        variant = AppButtonVariant.Tonal,
                        onClick = {
                            onApply(0.0)
                            onDismiss()
                        },
                        enabled = ready,
                        modifier = Modifier.fillMaxWidth().testTag(HEATING_CALIBRATION_RESET_TAG),
                    )
                }
            }
        },
        confirmButton = {
            AppButton(
                text = stringResource(R.string.heating_calibration_apply),
                role = AppButtonRole.Primary,
                variant = AppButtonVariant.Tonal,
                onClick = {
                    proposed?.let(onApply)
                    onDismiss()
                },
                enabled = ready && proposed != null,
                modifier = Modifier.testTag(HEATING_CALIBRATION_APPLY_TAG),
            )
        },
        dismissButton = {
            AppButton(
                text = stringResource(R.string.action_cancel),
                role = AppButtonRole.Neutral,
                variant = AppButtonVariant.Text,
                onClick = onDismiss,
            )
        },
    )
}

private fun proposedOffset(reference: String, measured: Double?, offset: Double?): Double? {
    if (measured == null || offset == null) return null
    val celsius = TrvTemperatureOffset.parse(reference) ?: return null
    return TrvTemperatureOffset.forReference(measured, offset, celsius)
}

@Composable
internal fun offsetText(celsius: Double?): String =
    if (celsius == null) stringResource(R.string.heating_unknown_value) else stringResource(R.string.heating_offset, celsius)

const val HEATING_CALIBRATION_FIELD_TAG = "heating_calibration_field"
const val HEATING_CALIBRATION_APPLY_TAG = "heating_calibration_apply"
const val HEATING_CALIBRATION_RESET_TAG = "heating_calibration_reset"
const val HEATING_CALIBRATION_OFFSET_TAG = "heating_calibration_offset"
const val HEATING_CALIBRATION_PROGRESS_TAG = "heating_calibration_progress"
