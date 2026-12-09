package com.wafflehq.lightdeck.ui.heating

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.wafflehq.homeserver.shared.model.HeatingMode
import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.widget.HeatingWidgetDisplay
import com.wafflehq.lightdeck.domain.widget.HeatingWidgetStatus
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.components.AppDialog
import com.wafflehq.lib.uicore.components.AppFilterChip
import com.wafflehq.lib.uicore.theme.AppSpacing

object HeatingStagePopupTags {
    const val STATUS = "stage_popup_status"
    const val REFRESH = "stage_popup_refresh"
    const val CLOSE = "stage_popup_close"

    fun stage(level: Int) = "stage_popup_stage_$level"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeatingStagePopup(
    display: HeatingWidgetDisplay,
    onStage: (HeatingStage) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.stage_popup_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
                Text(
                    statusText(display),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag(HeatingStagePopupTags.STATUS),
                )
                if (display.showsValues) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                        HeatingStage.entries.forEach { stage ->
                            AppFilterChip(
                                selected = display.mode == HeatingMode.STAGE && display.stage == stage,
                                onClick = { onStage(stage) },
                                enabled = display.status != HeatingWidgetStatus.LOCKED || stage.level == 0,
                                label = { Text(stage.level.toString()) },
                                modifier = Modifier.testTag(HeatingStagePopupTags.stage(stage.level)),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            AppButton(
                text = stringResource(R.string.stage_popup_refresh),
                role = AppButtonRole.Primary,
                variant = AppButtonVariant.Tonal,
                onClick = onRefresh,
                modifier = Modifier.testTag(HeatingStagePopupTags.REFRESH),
            )
        },
        dismissButton = {
            AppButton(
                text = stringResource(R.string.stage_popup_close),
                role = AppButtonRole.Neutral,
                variant = AppButtonVariant.Text,
                onClick = onDismiss,
                modifier = Modifier.testTag(HeatingStagePopupTags.CLOSE),
            )
        },
    )
}

@Composable
private fun statusText(display: HeatingWidgetDisplay): String {
    if (!display.showsValues) {
        return stringResource(
            when (display.status) {
                HeatingWidgetStatus.BLUETOOTH_OFF -> R.string.widget_heating_bluetooth_off
                HeatingWidgetStatus.UNREACHABLE -> R.string.widget_heating_unreachable
                HeatingWidgetStatus.UNKNOWN -> R.string.widget_heating_unknown
                HeatingWidgetStatus.NOT_CONFIGURED -> R.string.widget_heating_not_configured
                HeatingWidgetStatus.NEEDS_APP -> R.string.widget_heating_needs_app
                else -> R.string.widget_heating_error
            },
        )
    }
    return when {
        display.status == HeatingWidgetStatus.LOCKED -> stringResource(R.string.widget_heating_locked)
        display.status == HeatingWidgetStatus.SENDING -> stringResource(R.string.widget_heating_sending)
        display.mode == HeatingMode.STAGE -> stringResource(R.string.widget_heating_stage, display.stage?.level ?: 0)
        display.mode == HeatingMode.MANUAL -> stringResource(R.string.widget_heating_mode_manual)
        else -> stringResource(
            R.string.dashboard_target,
            display.targetCelsius ?: 0.0,
        )
    }
}
