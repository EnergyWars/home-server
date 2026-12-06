package com.wafflehq.lightdeck.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.model.DiscoveredBridge
import com.wafflehq.lightdeck.ui.components.BigActionButton
import com.wafflehq.lightdeck.ui.components.SectionLabel
import com.wafflehq.lightdeck.ui.components.messageRes
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.components.AppBanner
import com.wafflehq.lib.uicore.components.AppBannerRole
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.components.AppCircularProgress
import com.wafflehq.lib.uicore.components.AppLinearProgress
import com.wafflehq.lib.uicore.components.AppTextField
import com.wafflehq.lib.uicore.scaffold.AppScaffold
import com.wafflehq.lib.uicore.theme.AppSpacing

data class SetupActions(
    val onHostChange: (String) -> Unit = {},
    val onDiscover: () -> Unit = {},
    val onSelectBridge: (DiscoveredBridge) -> Unit = {},
    val onCheckHost: () -> Unit = {},
    val onStartPairing: () -> Unit = {},
    val onCancelPairing: () -> Unit = {},
    val onAppKeyChange: (String) -> Unit = {},
    val onConnectWithKey: () -> Unit = {},
    val onBackStep: () -> Unit = {},
)

@Composable
fun SetupRoute(
    onBack: () -> Unit,
    onDone: () -> Unit,
    viewModel: SetupViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.step) {
        if (state.step == SetupStep.DONE) onDone()
    }
    SetupScreen(
        state = state,
        onBack = onBack,
        actions = SetupActions(
            onHostChange = viewModel::onHostChange,
            onDiscover = viewModel::discover,
            onSelectBridge = viewModel::selectBridge,
            onCheckHost = viewModel::checkHost,
            onStartPairing = viewModel::startPairing,
            onCancelPairing = viewModel::cancelPairing,
            onAppKeyChange = viewModel::onAppKeyChange,
            onConnectWithKey = viewModel::connectWithKey,
            onBackStep = viewModel::back,
        ),
    )
}

@Composable
fun SetupScreen(state: SetupUiState, onBack: () -> Unit, actions: SetupActions) {
    AppScaffold(
        title = stringResource(R.string.setup_title),
        onBack = onBack,
        backDescription = stringResource(R.string.label_back),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(AppSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.lg),
        ) {
            state.error?.let { error ->
                AppBanner(
                    text = stringResource(error.messageRes()),
                    role = AppBannerRole.Error,
                    modifier = Modifier.testTag(SETUP_ERROR_TAG),
                )
            }
            when (state.step) {
                SetupStep.ENTER_HOST -> HostStep(state, actions)
                SetupStep.CHECKING -> CheckingStep()
                SetupStep.LINK_BUTTON -> LinkButtonStep(state, actions)
                SetupStep.PAIRING -> PairingStep(state, actions)
                SetupStep.DONE -> CheckingStep()
            }
        }
    }
}

@Composable
private fun HostStep(state: SetupUiState, actions: SetupActions) {
    Text(
        text = stringResource(R.string.setup_intro),
        style = MaterialTheme.typography.bodyLarge,
    )
    BigActionButton(
        text = stringResource(if (state.discovering) R.string.setup_searching else R.string.action_search_bridge),
        icon = Icons.Outlined.Search,
        role = AppButtonRole.Primary,
        variant = AppButtonVariant.Tonal,
        enabled = !state.discovering,
        onClick = actions.onDiscover,
        modifier = Modifier.fillMaxWidth().testTag(DISCOVER_TAG),
    )
    if (state.discovering) AppCircularProgress()
    if (state.discovered.isNotEmpty()) {
        SectionLabel(stringResource(R.string.setup_found))
        state.discovered.forEach { bridge ->
            AppButton(
                text = stringResource(R.string.setup_found_entry, bridge.host),
                role = AppButtonRole.Secondary,
                variant = AppButtonVariant.Outlined,
                leadingIcon = Icons.Outlined.Link,
                onClick = { actions.onSelectBridge(bridge) },
                modifier = Modifier.fillMaxWidth().testTag(DISCOVERED_TAG + bridge.host),
            )
        }
    } else if (state.discoverySearched && !state.discovering && state.error == null) {
        Text(
            text = stringResource(R.string.setup_none_found),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    SectionLabel(stringResource(R.string.setup_manual))
    AppTextField(
        value = state.host,
        onValueChange = actions.onHostChange,
        label = { Text(stringResource(R.string.setup_host_label)) },
        placeholder = { Text(stringResource(R.string.setup_host_placeholder)) },
        singleLine = true,
        isError = state.hostInvalid,
        supportingText = if (state.hostInvalid) {
            { Text(stringResource(R.string.setup_host_invalid)) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth().testTag(HOST_FIELD_TAG),
    )
    BigActionButton(
        text = stringResource(R.string.action_continue),
        icon = Icons.Outlined.Link,
        role = AppButtonRole.Primary,
        variant = AppButtonVariant.Filled,
        enabled = state.host.isNotBlank(),
        onClick = actions.onCheckHost,
        modifier = Modifier.fillMaxWidth().testTag(CHECK_HOST_TAG),
    )
}

@Composable
private fun CheckingStep() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
    ) {
        AppCircularProgress(modifier = Modifier.testTag(CHECKING_TAG))
        Text(stringResource(R.string.setup_checking), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun LinkButtonStep(state: SetupUiState, actions: SetupActions) {
    val bridge = state.bridge ?: return
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            Text(
                text = bridge.name.ifBlank { stringResource(R.string.setup_bridge_default_name) },
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            Text(
                text = stringResource(R.string.setup_bridge_details, bridge.host, bridge.bridgeId),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Text(text = stringResource(R.string.setup_link_instructions), style = MaterialTheme.typography.bodyLarge)
    BigActionButton(
        text = stringResource(R.string.action_pair),
        icon = Icons.Outlined.TouchApp,
        role = AppButtonRole.Primary,
        variant = AppButtonVariant.Filled,
        onClick = actions.onStartPairing,
        modifier = Modifier.fillMaxWidth().testTag(PAIR_TAG),
    )
    SectionLabel(stringResource(R.string.setup_existing_key))
    Text(
        text = stringResource(R.string.setup_existing_key_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    AppTextField(
        value = state.appKey,
        onValueChange = actions.onAppKeyChange,
        label = { Text(stringResource(R.string.setup_app_key_label)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag(APP_KEY_FIELD_TAG),
    )
    AppButton(
        text = stringResource(R.string.action_use_key),
        role = AppButtonRole.Secondary,
        variant = AppButtonVariant.Tonal,
        enabled = state.appKey.isNotBlank(),
        onClick = actions.onConnectWithKey,
        modifier = Modifier.fillMaxWidth().testTag(USE_KEY_TAG),
    )
    AppButton(
        text = stringResource(R.string.action_other_bridge),
        role = AppButtonRole.Neutral,
        variant = AppButtonVariant.Text,
        onClick = actions.onBackStep,
        modifier = Modifier.fillMaxWidth().testTag(BACK_STEP_TAG),
    )
}

@Composable
private fun PairingStep(state: SetupUiState, actions: SetupActions) {
    Text(
        text = stringResource(R.string.setup_pairing_waiting),
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    )
    AppLinearProgress(
        progress = { state.secondsLeft / SetupViewModel.PAIRING_SECONDS.toFloat() },
        modifier = Modifier.fillMaxWidth().testTag(PAIRING_PROGRESS_TAG),
    )
    Text(
        text = pluralStringResource(R.plurals.setup_pairing_seconds, state.secondsLeft, state.secondsLeft),
        style = MaterialTheme.typography.bodyLarge,
    )
    AppButton(
        text = stringResource(R.string.action_cancel),
        role = AppButtonRole.Neutral,
        variant = AppButtonVariant.Tonal,
        onClick = actions.onCancelPairing,
        modifier = Modifier.fillMaxWidth().testTag(CANCEL_PAIRING_TAG),
    )
}

const val SETUP_ERROR_TAG = "setup_error"
const val DISCOVER_TAG = "discover"
const val DISCOVERED_TAG = "discovered_"
const val HOST_FIELD_TAG = "host_field"
const val CHECK_HOST_TAG = "check_host"
const val CHECKING_TAG = "checking"
const val PAIR_TAG = "pair"
const val APP_KEY_FIELD_TAG = "app_key_field"
const val USE_KEY_TAG = "use_key"
const val BACK_STEP_TAG = "back_step"
const val PAIRING_PROGRESS_TAG = "pairing_progress"
const val CANCEL_PAIRING_TAG = "cancel_pairing"
