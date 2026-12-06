package com.wafflehq.lightdeck.ui.heating

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.ui.components.BigActionButton
import com.wafflehq.lightdeck.ui.components.LoadingContent
import com.wafflehq.lightdeck.ui.components.SectionLabel
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.button.AppIconButton
import com.wafflehq.lib.uicore.button.AppIconButtonVariant
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.theme.AppSpacing

@Composable
fun HeatingSection(state: HeatingUiState, actions: HeatingActions, onOpenHeating: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag(HEATING_SECTION_TAG),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) { SectionLabel(stringResource(R.string.heating_title)) }
            if (state.device != null) {
                AppIconButton(
                    icon = Icons.Outlined.Refresh,
                    contentDescription = stringResource(R.string.heating_refresh),
                    role = AppButtonRole.Primary,
                    variant = AppIconButtonVariant.Tonal,
                    onClick = actions.onRefresh,
                    enabled = !state.busy,
                )
            }
        }
        when {
            state.loading -> LoadingContent()
            state.device == null -> ConnectCard(onOpenHeating)
            else -> {
                state.shownFailure?.let { FailureBanner(it, actions.onGrantPermission) }
                ThermostatControls(state, actions)
                BigActionButton(
                    text = stringResource(R.string.heating_open_details),
                    icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    role = AppButtonRole.Neutral,
                    variant = AppButtonVariant.Tonal,
                    onClick = onOpenHeating,
                    modifier = Modifier.fillMaxWidth().testTag(HEATING_DETAILS_TAG),
                )
            }
        }
    }
}

@Composable
private fun ConnectCard(onOpenHeating: () -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(AppSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
        ) {
            Text(stringResource(R.string.heating_connect_hint), style = MaterialTheme.typography.bodyMedium)
            BigActionButton(
                text = stringResource(R.string.heating_connect),
                icon = Icons.Outlined.Bluetooth,
                role = AppButtonRole.Primary,
                variant = AppButtonVariant.Tonal,
                onClick = onOpenHeating,
                modifier = Modifier.fillMaxWidth().testTag(HEATING_CONNECT_TAG),
            )
        }
    }
}

const val HEATING_SECTION_TAG = "heating_section"
const val HEATING_CONNECT_TAG = "heating_connect"
const val HEATING_DETAILS_TAG = "heating_details"
