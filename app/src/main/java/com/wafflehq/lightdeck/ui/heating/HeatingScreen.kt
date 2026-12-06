package com.wafflehq.lightdeck.ui.heating

import com.wafflehq.homeserver.shared.model.ValveIssue
import com.wafflehq.homeserver.core.valve.ValveError
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.trv.Thermostat
import com.wafflehq.lightdeck.data.trv.TrvPermissions
import com.wafflehq.lightdeck.ui.components.TextInput
import com.wafflehq.lib.uicore.components.AppFilterChip
import com.wafflehq.lightdeck.domain.trv.TrvCandidate
import com.wafflehq.lightdeck.domain.trv.TrvTemperature
import com.wafflehq.lightdeck.ui.components.AppHeaderScaffold
import com.wafflehq.lightdeck.ui.components.BigActionButton
import com.wafflehq.lightdeck.ui.components.ControlDefaults
import com.wafflehq.lightdeck.ui.components.HeaderItem
import com.wafflehq.lightdeck.ui.components.LoadingContent
import com.wafflehq.lightdeck.ui.navigation.BackHistoryEffect
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.button.AppIconButton
import com.wafflehq.lib.uicore.components.AppBanner
import com.wafflehq.lib.uicore.components.AppBannerRole
import com.wafflehq.lib.uicore.components.AppBannerVariant
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.components.AppDialog
import com.wafflehq.lib.uicore.components.AppLinearProgress
import com.wafflehq.lib.uicore.theme.AppSpacing

data class HeatingActions(
    val onSearch: () -> Unit = {},
    val onStopSearch: () -> Unit = {},
    val onPair: (TrvCandidate) -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onWarmer: () -> Unit = {},
    val onColder: () -> Unit = {},
    val onBoost: () -> Unit = {},
    val onRemove: () -> Unit = {},
    val onGrantPermission: () -> Unit = {},
    val onLoadCalibration: () -> Unit = {},
    val onSetTemperatureOffset: (Double) -> Unit = {},
    val onSelect: (String) -> Unit = {},
    val onRename: (String) -> Unit = {},
)

@Composable
fun HeatingRoute(
    onOpenMenu: () -> Unit,
    onNavigateHome: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: HeatingViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val actions = rememberHeatingActions(viewModel)
    BackHistoryEffect(state.searching) { viewModel.stopSearch() }
    HeatingScreen(
        state = state,
        actions = actions,
        onOpenMenu = onOpenMenu,
        onNavigateHome = onNavigateHome,
        onOpenSettings = onOpenSettings,
    )
}

@Composable
fun rememberHeatingActions(viewModel: HeatingViewModel): HeatingActions {
    val lifecycleOwner = LocalLifecycleOwner.current
    var searchAfterGrant by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        when {
            results.isEmpty() || results.values.any { !it } -> viewModel.permissionDenied()
            searchAfterGrant -> viewModel.startSearch()
            else -> viewModel.refresh()
        }
    }
    val requestPermission: (Boolean) -> Unit = { search ->
        searchAfterGrant = search
        permissionLauncher.launch(TrvPermissions.required().toTypedArray())
    }
    LaunchedEffect(lifecycleOwner, viewModel) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.watch() }
    }
    return HeatingActions(
        onSearch = { if (viewModel.uiState.value.usesServer) viewModel.startSearch() else requestPermission(true) },
        onStopSearch = viewModel::stopSearch,
        onPair = viewModel::pair,
        onRefresh = viewModel::refresh,
        onWarmer = viewModel::warmer,
        onColder = viewModel::colder,
        onBoost = viewModel::toggleBoost,
        onRemove = viewModel::remove,
        onGrantPermission = { requestPermission(viewModel.uiState.value.device == null) },
        onLoadCalibration = viewModel::loadCalibration,
        onSetTemperatureOffset = viewModel::setTemperatureOffset,
        onSelect = viewModel::select,
        onRename = viewModel::rename,
    )
}

@Composable
fun HeatingScreen(
    state: HeatingUiState,
    actions: HeatingActions,
    onOpenMenu: () -> Unit,
    onNavigateHome: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    AppHeaderScaffold(
        title = stringResource(R.string.heating_title),
        activeItem = HeaderItem.None,
        onOpenMenu = onOpenMenu,
        onNavigateHome = onNavigateHome,
        onOpenSettings = onOpenSettings,
        actions = {
            if (state.device != null) {
                AppIconButton(
                    icon = Icons.Outlined.Refresh,
                    contentDescription = stringResource(R.string.cd_refresh),
                    role = AppButtonRole.Neutral,
                    onClick = actions.onRefresh,
                    enabled = !state.busy,
                )
            }
        },
    ) { padding ->
        if (state.loading) {
            LoadingContent(Modifier.padding(padding))
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(AppSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
            ) {
                var adding by rememberSaveable { mutableStateOf(false) }
                state.shownFailure?.let { FailureBanner(it, actions.onGrantPermission) }
                if (state.thermostats.size > 1) ThermostatSelector(state, actions.onSelect)
                when {
                    state.device == null -> PairingContent(state, actions)
                    adding -> {
                        PairingContent(state, actions)
                        BigActionButton(
                            text = stringResource(R.string.action_cancel),
                            icon = Icons.Outlined.Close,
                            role = AppButtonRole.Neutral,
                            variant = AppButtonVariant.Text,
                            onClick = {
                                actions.onStopSearch()
                                adding = false
                            },
                            modifier = Modifier.fillMaxWidth().testTag(HEATING_ADD_CANCEL_TAG),
                        )
                    }
                    else -> ThermostatContent(state, actions, onAdd = { adding = true })
                }
                LaunchedEffect(state.device?.address) { adding = false }
            }
        }
    }
}

@Composable
internal fun FailureBanner(failure: TrvFailure, onGrantPermission: () -> Unit) {
    val message = stringResource(failure.error.messageRes())
    val detail = failure.detail?.let { stringResource(R.string.heating_error_detail, it) }
    AppBanner(
        text = listOfNotNull(message, detail).joinToString("\n"),
        role = AppBannerRole.Error,
        variant = AppBannerVariant.Card,
        icon = Icons.Outlined.ErrorOutline,
        footer = if (failure.error == ValveError.PERMISSION_MISSING) {
            {
                AppButton(
                    text = stringResource(R.string.heating_grant_permission),
                    role = AppButtonRole.Primary,
                    variant = AppButtonVariant.Tonal,
                    onClick = onGrantPermission,
                )
            }
        } else {
            null
        },
    )
}

@Composable
private fun PairingContent(state: HeatingUiState, actions: HeatingActions) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(AppSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            Text(stringResource(R.string.heating_pair_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.heating_pair_steps), style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (state.pairingAddress != null) {
        Text(stringResource(R.string.heating_pairing), style = MaterialTheme.typography.bodyMedium)
        AppLinearProgress(modifier = Modifier.fillMaxWidth().testTag(HEATING_PROGRESS_TAG))
        return
    }
    BigActionButton(
        text = stringResource(if (state.searching) R.string.heating_stop_search else R.string.heating_search),
        icon = if (state.searching) Icons.Outlined.Close else Icons.Outlined.Search,
        role = if (state.searching) AppButtonRole.Neutral else AppButtonRole.Primary,
        variant = AppButtonVariant.Tonal,
        onClick = if (state.searching) actions.onStopSearch else actions.onSearch,
        modifier = Modifier.fillMaxWidth(),
    )
    if (state.searching) AppLinearProgress(modifier = Modifier.fillMaxWidth().testTag(HEATING_PROGRESS_TAG))
    state.candidates.forEach { CandidateCard(it, actions.onPair) }
    if (state.searched && state.candidates.isEmpty()) {
        Text(
            text = stringResource(R.string.heating_nothing_found),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun CandidateCard(candidate: TrvCandidate, onPair: (TrvCandidate) -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(AppSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            Text(
                text = candidate.name ?: stringResource(R.string.heating_unnamed_device),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = stringResource(R.string.heating_device_info, candidate.address, candidate.rssi),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BigActionButton(
                text = stringResource(R.string.heating_pair),
                icon = Icons.Outlined.Bluetooth,
                role = AppButtonRole.Primary,
                variant = AppButtonVariant.Tonal,
                onClick = { onPair(candidate) },
                modifier = Modifier.fillMaxWidth().testTag(heatingPairTag(candidate.address)),
            )
        }
    }
}

@Composable
private fun ThermostatSelector(state: HeatingUiState, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        state.thermostats.forEach { thermostat ->
            val address = thermostat.device.address
            AppFilterChip(
                selected = address == state.device?.address,
                onClick = { onSelect(address) },
                label = { Text(thermostat.device.name) },
                modifier = Modifier.testTag(heatingSelectTag(address)),
            )
        }
    }
}

@Composable
private fun ThermostatContent(state: HeatingUiState, actions: HeatingActions, onAdd: () -> Unit) {
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    var calibrating by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    ThermostatControls(state, actions)
    state.selected?.let { RouteHint(it) }
    BigActionButton(
        text = stringResource(R.string.heating_rename),
        icon = Icons.Outlined.Edit,
        role = AppButtonRole.Neutral,
        variant = AppButtonVariant.Tonal,
        onClick = { renaming = true },
        enabled = !state.busy,
        modifier = Modifier.fillMaxWidth().testTag(HEATING_RENAME_TAG),
    )
    if (renaming) {
        RenameDialog(
            current = state.device?.name.orEmpty(),
            onRename = {
                renaming = false
                actions.onRename(it)
            },
            onDismiss = { renaming = false },
        )
    }
    BigActionButton(
        text = stringResource(R.string.heating_calibration_open),
        icon = Icons.Outlined.Thermostat,
        role = AppButtonRole.Neutral,
        variant = AppButtonVariant.Tonal,
        onClick = {
            calibrating = true
            actions.onLoadCalibration()
        },
        enabled = !state.busy,
        modifier = Modifier.fillMaxWidth().testTag(HEATING_CALIBRATION_OPEN_TAG),
    )
    if (calibrating) {
        TemperatureCalibrationDialog(
            state = state,
            onApply = actions.onSetTemperatureOffset,
            onDismiss = { calibrating = false },
        )
    }
    BigActionButton(
        text = stringResource(R.string.heating_add),
        icon = Icons.Outlined.Add,
        role = AppButtonRole.Neutral,
        variant = AppButtonVariant.Tonal,
        onClick = onAdd,
        modifier = Modifier.fillMaxWidth().testTag(HEATING_ADD_TAG),
    )
    BigActionButton(
        text = stringResource(R.string.heating_remove),
        icon = Icons.Outlined.LinkOff,
        role = AppButtonRole.Error,
        variant = AppButtonVariant.Tonal,
        onClick = { confirmRemove = true },
        modifier = Modifier.fillMaxWidth().testTag(HEATING_REMOVE_TAG),
    )
    if (confirmRemove) {
        AppDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.heating_remove_title)) },
            text = { Text(stringResource(R.string.heating_remove_message)) },
            confirmButton = {
                AppButton(
                    text = stringResource(R.string.heating_remove),
                    role = AppButtonRole.Error,
                    variant = AppButtonVariant.Tonal,
                    onClick = {
                        confirmRemove = false
                        actions.onRemove()
                    },
                    modifier = Modifier.testTag(HEATING_CONFIRM_REMOVE_TAG),
                )
            },
            dismissButton = {
                AppButton(
                    text = stringResource(R.string.action_cancel),
                    role = AppButtonRole.Neutral,
                    variant = AppButtonVariant.Text,
                    onClick = { confirmRemove = false },
                )
            },
        )
    }
}

@Composable
internal fun ThermostatControls(state: HeatingUiState, actions: HeatingActions) {
    val status = state.status
    val target = state.shownTarget
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(AppSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            Text(state.device?.name.orEmpty(), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(R.string.heating_target),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = temperatureText(target),
                style = MaterialTheme.typography.displaySmall,
                modifier = Modifier.testTag(HEATING_TARGET_TAG),
            )
            Text(
                text = stringResource(R.string.heating_current, temperatureText(status?.currentCelsius)),
                style = MaterialTheme.typography.bodyMedium,
            )
            state.temperatureOffset?.takeIf { it != 0.0 }?.let {
                Text(stringResource(R.string.heating_offset_active, offsetText(it)), style = MaterialTheme.typography.bodyMedium)
            }
            status?.valvePercent?.let {
                Text(stringResource(R.string.heating_valve, it), style = MaterialTheme.typography.bodyMedium)
            }
            state.batteryPercent?.let {
                Text(stringResource(R.string.heating_battery, it), style = MaterialTheme.typography.bodyMedium)
            }
            if (state.busy) AppLinearProgress(modifier = Modifier.fillMaxWidth().testTag(HEATING_PROGRESS_TAG))
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
        BigActionButton(
            text = stringResource(R.string.heating_colder),
            icon = Icons.Outlined.Remove,
            role = AppButtonRole.Primary,
            variant = AppButtonVariant.Tonal,
            onClick = actions.onColder,
            enabled = target != null && target > TrvTemperature.MIN_CELSIUS,
            height = ControlDefaults.HugeButtonHeight,
            modifier = Modifier.weight(1f),
        )
        BigActionButton(
            text = stringResource(R.string.heating_warmer),
            icon = Icons.Outlined.Add,
            role = AppButtonRole.Primary,
            variant = AppButtonVariant.Tonal,
            onClick = actions.onWarmer,
            enabled = target != null && target < TrvTemperature.MAX_CELSIUS,
            height = ControlDefaults.HugeButtonHeight,
            modifier = Modifier.weight(1f),
        )
    }
    BigActionButton(
        text = stringResource(if (status?.boostActive == true) R.string.heating_boost_stop else R.string.heating_boost_start),
        icon = Icons.Outlined.LocalFireDepartment,
        role = if (status?.boostActive == true) AppButtonRole.Error else AppButtonRole.Primary,
        variant = AppButtonVariant.Tonal,
        onClick = actions.onBoost,
        enabled = status != null && !state.busy,
        modifier = Modifier.fillMaxWidth(),
    )
    status?.issues?.sorted()?.forEach {
        AppBanner(
            text = stringResource(it.messageRes()),
            role = AppBannerRole.Warning,
            variant = AppBannerVariant.Card,
            icon = Icons.Outlined.WarningAmber,
        )
    }
}

@Composable
private fun RouteHint(thermostat: Thermostat) {
    val res = when {
        thermostat.onServer && thermostat.onPhone -> R.string.heating_route_both
        thermostat.onServer -> R.string.heating_route_server
        else -> R.string.heating_route_phone
    }
    Text(
        text = stringResource(res),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag(HEATING_ROUTE_TAG),
    )
}

@Composable
private fun RenameDialog(current: String, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.heating_rename)) },
        text = {
            TextInput(
                label = stringResource(R.string.heating_name),
                value = name,
                onValue = { name = it.take(HeatingViewModel.MAX_NAME_LENGTH) },
                tag = HEATING_NAME_TAG,
            )
        },
        confirmButton = {
            AppButton(
                text = stringResource(R.string.action_save),
                role = AppButtonRole.Primary,
                enabled = name.isNotBlank(),
                onClick = { onRename(name) },
                modifier = Modifier.testTag(HEATING_RENAME_CONFIRM_TAG),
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

@Composable
internal fun temperatureText(celsius: Double?): String =
    if (celsius == null) stringResource(R.string.heating_unknown_value) else stringResource(R.string.heating_celsius, celsius)

fun ValveError.messageRes(): Int = when (this) {
    ValveError.BLUETOOTH_UNAVAILABLE -> R.string.heating_error_unavailable
    ValveError.BLUETOOTH_OFF -> R.string.heating_error_off
    ValveError.PERMISSION_MISSING -> R.string.heating_error_permission
    ValveError.PAIRING_FAILED -> R.string.heating_error_pairing
    ValveError.NOT_PAIRED -> R.string.heating_error_not_paired
    ValveError.UNREACHABLE -> R.string.heating_error_unreachable
    ValveError.PROTOCOL -> R.string.heating_error_protocol
    ValveError.REJECTED -> R.string.heating_error_rejected
    ValveError.UNKNOWN_VALVE -> R.string.heating_error_unknown
}

fun ValveIssue.messageRes(): Int = when (this) {
    ValveIssue.NOT_CALIBRATED -> R.string.heating_issue_not_calibrated
    ValveIssue.NOT_MOUNTED -> R.string.heating_issue_not_mounted
    ValveIssue.BATTERY_LOW -> R.string.heating_issue_battery_low
    ValveIssue.EXTERNAL_TEMPERATURE_MISSING -> R.string.heating_issue_external_missing
}

fun heatingPairTag(address: String) = "heating_pair_$address"

fun heatingSelectTag(address: String) = "heating_select_$address"

const val HEATING_ADD_TAG = "heating_add"
const val HEATING_ADD_CANCEL_TAG = "heating_add_cancel"
const val HEATING_RENAME_TAG = "heating_rename"
const val HEATING_RENAME_CONFIRM_TAG = "heating_rename_confirm"
const val HEATING_NAME_TAG = "heating_name"
const val HEATING_ROUTE_TAG = "heating_route"

const val HEATING_PROGRESS_TAG = "heating_progress"
const val HEATING_TARGET_TAG = "heating_target"
const val HEATING_REMOVE_TAG = "heating_remove"
const val HEATING_CALIBRATION_OPEN_TAG = "heating_calibration_open"
const val HEATING_CONFIRM_REMOVE_TAG = "heating_confirm_remove"
