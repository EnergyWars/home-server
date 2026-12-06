package com.wafflehq.lightdeck.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Router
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.ui.components.BigActionButton
import com.wafflehq.lightdeck.ui.components.messageRes
import com.wafflehq.lib.navigation.settings.SettingsGroup
import com.wafflehq.lib.navigation.settings.SettingsScaffold
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.components.AppDialog
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.theme.AppSpacing

@Composable
fun BridgeSettingsRoute(
    onBack: () -> Unit,
    onOpenSetup: () -> Unit,
    viewModel: BridgeSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BridgeSettingsScreen(state, onBack, onOpenSetup, viewModel::disconnect)
}

@Composable
fun BridgeSettingsScreen(
    state: BridgeSettingsUiState,
    onBack: () -> Unit,
    onOpenSetup: () -> Unit,
    onDisconnect: () -> Unit,
) {
    var confirmDisconnect by rememberSaveable { mutableStateOf(false) }
    SettingsScaffold(
        title = stringResource(R.string.settings_bridge_title),
        onBack = onBack,
        backDescription = stringResource(R.string.label_back),
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()),
        ) {
            SettingsGroup(label = stringResource(R.string.settings_bridge_connection)) {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                    if (state.configured) {
                        InfoLine(R.string.settings_bridge_name, state.name ?: stringResource(R.string.setup_bridge_default_name))
                        InfoLine(R.string.settings_bridge_host, state.host)
                        state.bridgeId?.let { InfoLine(R.string.settings_bridge_id, it) }
                        InfoLine(R.string.settings_bridge_status, stringResource(state.status.labelRes()))
                        InfoLine(
                            R.string.settings_bridge_certificate,
                            stringResource(if (state.pinned) R.string.settings_bridge_pinned else R.string.settings_bridge_not_pinned),
                        )
                        state.error?.let {
                            Text(
                                text = stringResource(it.messageRes()),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    } else {
                        Text(stringResource(R.string.settings_bridge_none), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            Column(
                modifier = Modifier.padding(horizontal = AppSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
            ) {
                BigActionButton(
                    text = stringResource(if (state.configured) R.string.action_reconnect_bridge else R.string.action_connect_bridge),
                    icon = Icons.Outlined.Router,
                    role = AppButtonRole.Primary,
                    variant = AppButtonVariant.Filled,
                    onClick = onOpenSetup,
                    modifier = Modifier.fillMaxWidth().testTag(RECONNECT_TAG),
                )
                if (state.configured) {
                    BigActionButton(
                        text = stringResource(R.string.action_disconnect_bridge),
                        icon = Icons.Outlined.LinkOff,
                        role = AppButtonRole.Error,
                        variant = AppButtonVariant.Tonal,
                        onClick = { confirmDisconnect = true },
                        modifier = Modifier.fillMaxWidth().testTag(DISCONNECT_TAG),
                    )
                }
            }
        }
    }
    if (confirmDisconnect) {
        AppDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text(stringResource(R.string.settings_disconnect_title)) },
            text = { Text(stringResource(R.string.settings_disconnect_message)) },
            confirmButton = {
                AppButton(
                    text = stringResource(R.string.action_disconnect_bridge),
                    role = AppButtonRole.Error,
                    onClick = {
                        confirmDisconnect = false
                        onDisconnect()
                    },
                    modifier = Modifier.testTag(CONFIRM_DISCONNECT_TAG),
                )
            },
            dismissButton = {
                AppButton(
                    text = stringResource(R.string.action_cancel),
                    role = AppButtonRole.Neutral,
                    variant = AppButtonVariant.Text,
                    onClick = { confirmDisconnect = false },
                )
            },
        )
    }
}

@Composable
private fun InfoLine(labelRes: Int, value: String) {
    Column {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = value, style = MaterialTheme.typography.bodyLarge)
    }
}

fun BridgeStatus.labelRes(): Int = when (this) {
    BridgeStatus.CONNECTED -> R.string.status_connected
    BridgeStatus.OFFLINE -> R.string.status_offline
    BridgeStatus.CONNECTING -> R.string.status_connecting
    BridgeStatus.ERROR -> R.string.status_error
}

const val RECONNECT_TAG = "reconnect"
const val DISCONNECT_TAG = "disconnect"
const val CONFIRM_DISCONNECT_TAG = "confirm_disconnect"
