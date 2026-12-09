package com.wafflehq.lightdeck.ui.heating

import androidx.compose.material.icons.outlined.Lock
import com.wafflehq.lightdeck.ui.components.ChoiceField
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lib.uicore.components.AppStatusPill
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Stairs
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Alignment
import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.homeserver.shared.model.HeatingMode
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
import androidx.compose.material.icons.outlined.Schedule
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
    val onStage: (HeatingStage) -> Unit = {},
    val onRemove: () -> Unit = {},
    val onGrantPermission: () -> Unit = {},
    val onLoadCalibration: () -> Unit = {},
    val onSetTemperatureOffset: (Double) -> Unit = {},
    val onCalibrateValve: () -> Unit = {},
    val onSelect: (String) -> Unit = {},
    val onRename: (String) -> Unit = {},
    val onExternalSensor: (String?) -> Unit = {},
    val onPairPhone: () -> Unit = {},
    val onSyncClock: () -> Unit = {},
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

private enum class AfterGrant { REFRESH, SEARCH, PAIR_PHONE }

@Composable
fun rememberHeatingActions(viewModel: HeatingViewModel): HeatingActions {
    val lifecycleOwner = LocalLifecycleOwner.current
    var afterGrant by rememberSaveable { mutableStateOf(AfterGrant.REFRESH) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        when {
            results.isEmpty() || results.values.any { !it } -> viewModel.permissionDenied()
            afterGrant == AfterGrant.SEARCH -> viewModel.startSearch()
            afterGrant == AfterGrant.PAIR_PHONE -> viewModel.pairPhone()
            else -> viewModel.refresh()
        }
    }
    val requestPermission: (AfterGrant) -> Unit = { next ->
        afterGrant = next
        permissionLauncher.launch(TrvPermissions.required().toTypedArray())
    }
    LaunchedEffect(lifecycleOwner, viewModel) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.watch() }
    }
    return HeatingActions(
        onSearch = { if (viewModel.uiState.value.usesServer) viewModel.startSearch() else requestPermission(AfterGrant.SEARCH) },
        onStopSearch = viewModel::stopSearch,
        onPair = viewModel::pair,
        onRefresh = viewModel::refresh,
        onWarmer = viewModel::warmer,
        onColder = viewModel::colder,
        onBoost = viewModel::toggleBoost,
        onStage = viewModel::selectStage,
        onRemove = viewModel::remove,
        onGrantPermission = {
            requestPermission(if (viewModel.uiState.value.device == null) AfterGrant.SEARCH else AfterGrant.REFRESH)
        },
        onPairPhone = { requestPermission(AfterGrant.PAIR_PHONE) },
        onLoadCalibration = viewModel::loadCalibration,
        onSetTemperatureOffset = viewModel::setTemperatureOffset,
        onCalibrateValve = viewModel::calibrateValve,
        onSelect = viewModel::select,
        onRename = viewModel::rename,
        onExternalSensor = viewModel::setExternalSensor,
        onSyncClock = viewModel::syncClock,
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
                text = candidate.rssi?.let { stringResource(R.string.heating_device_info, candidate.address, it) }
                    ?: candidate.address,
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
                label = {
                    val battery = thermostat.serverValve?.batteryPercent
                    Text(
                        if (battery == null) {
                            thermostat.device.name
                        } else {
                            stringResource(R.string.heating_chip_battery, thermostat.device.name, battery)
                        },
                    )
                },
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
    PhonePairing(state, actions.onPairPhone)
    RoomSensorChoice(state, actions.onExternalSensor)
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
    ValveCalibrationAction(state, actions.onCalibrateValve)
    BigActionButton(
        text = stringResource(R.string.heating_clock_sync),
        icon = Icons.Outlined.Schedule,
        role = AppButtonRole.Neutral,
        variant = AppButtonVariant.Tonal,
        onClick = actions.onSyncClock,
        enabled = !state.busy,
        modifier = Modifier.fillMaxWidth().testTag(HEATING_CLOCK_TAG),
    )
    if (state.clockSynced) {
        AppBanner(
            text = stringResource(R.string.heating_clock_synced),
            role = AppBannerRole.Primary,
            variant = AppBannerVariant.Card,
            icon = Icons.Outlined.Schedule,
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
private fun PhonePairing(state: HeatingUiState, onPair: () -> Unit) {
    var explaining by rememberSaveable { mutableStateOf(false) }
    if (!state.canPairPhone) return
    if (state.pairingAddress != null) {
        Text(stringResource(R.string.heating_pairing), style = MaterialTheme.typography.bodyMedium)
        AppLinearProgress(modifier = Modifier.fillMaxWidth().testTag(HEATING_PROGRESS_TAG))
        return
    }
    BigActionButton(
        text = stringResource(R.string.heating_pair_phone),
        icon = Icons.Outlined.Bluetooth,
        role = AppButtonRole.Primary,
        variant = AppButtonVariant.Tonal,
        onClick = { explaining = true },
        modifier = Modifier.fillMaxWidth().testTag(HEATING_PAIR_PHONE_TAG),
    )
    if (explaining) {
        AppDialog(
            onDismissRequest = { explaining = false },
            title = { Text(stringResource(R.string.heating_pair_phone)) },
            text = { Text(stringResource(R.string.heating_pair_phone_steps)) },
            confirmButton = {
                AppButton(
                    text = stringResource(R.string.heating_pair),
                    role = AppButtonRole.Primary,
                    variant = AppButtonVariant.Tonal,
                    onClick = {
                        explaining = false
                        onPair()
                    },
                    modifier = Modifier.testTag(HEATING_PAIR_PHONE_CONFIRM_TAG),
                )
            },
            dismissButton = {
                AppButton(
                    text = stringResource(R.string.action_cancel),
                    role = AppButtonRole.Neutral,
                    variant = AppButtonVariant.Text,
                    onClick = { explaining = false },
                )
            },
        )
    }
}

@Composable
private fun RoomSensorChoice(state: HeatingUiState, onSelect: (String?) -> Unit) {
    if (state.selected?.serverValve == null) return
    if (state.roomSensors.isEmpty() && state.externalSensor == null) {
        Text(
            text = stringResource(R.string.heating_room_sensor_none),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(HEATING_ROOM_SENSOR_HINT_TAG),
        )
        return
    }
    val current = state.externalSensor
    val options = listOf<String?>(null) + (state.roomSensors.map { it.address } + listOfNotNull(current)).distinct()
    ChoiceField(
        label = stringResource(R.string.heating_room_sensor),
        options = options,
        selected = current,
        optionLabel = { address ->
            if (address == null) {
                UiText.Res(R.string.heating_room_sensor_internal)
            } else {
                UiText.Plain(state.roomSensors.firstOrNull { it.address == address }?.name ?: address)
            }
        },
        onSelect = { if (it != current) onSelect(it) },
        tag = HEATING_ROOM_SENSOR_TAG,
    )
}

@Composable
internal fun ThermostatControls(state: HeatingUiState, actions: HeatingActions) {
    val status = state.status
    val target = state.shownTarget
    val leavesMode = state.mode.let { it != null && it != HeatingMode.TEMPERATURE }
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(AppSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = state.device?.name.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                BatteryPill(state)
            }
            ModePills(state)
            SetPoint(state)
            Text(
                text = stringResource(R.string.heating_effective, temperatureText(state.effectiveCelsius)),
                style = MaterialTheme.typography.titleSmall,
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
            if (state.busy) AppLinearProgress(modifier = Modifier.fillMaxWidth().testTag(HEATING_PROGRESS_TAG))
        }
    }
    if (state.locked) {
        AppBanner(
            text = stringResource(R.string.heating_locked_by, state.lockedBy.joinToString()),
            role = AppBannerRole.Warning,
            variant = AppBannerVariant.Card,
            icon = Icons.Outlined.Lock,
            modifier = Modifier.fillMaxWidth().testTag(HEATING_LOCK_TAG),
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
        BigActionButton(
            text = stringResource(R.string.heating_colder),
            icon = Icons.Outlined.Remove,
            role = AppButtonRole.Primary,
            variant = AppButtonVariant.Tonal,
            onClick = actions.onColder,
            enabled = leavesMode && !state.locked || !leavesMode && target != null && target > TrvTemperature.MIN_CELSIUS,
            height = ControlDefaults.HugeButtonHeight,
            modifier = Modifier.weight(1f),
        )
        BigActionButton(
            text = stringResource(R.string.heating_warmer),
            icon = Icons.Outlined.Add,
            role = AppButtonRole.Primary,
            variant = AppButtonVariant.Tonal,
            onClick = actions.onWarmer,
            enabled = !state.locked && (leavesMode || target != null && target < TrvTemperature.MAX_CELSIUS),
            height = ControlDefaults.HugeButtonHeight,
            modifier = Modifier.weight(1f),
        )
    }
    StageSelector(state, actions.onStage)
    BigActionButton(
        text = stringResource(if (status?.boostActive == true) R.string.heating_boost_stop else R.string.heating_boost_start),
        icon = Icons.Outlined.LocalFireDepartment,
        role = if (status?.boostActive == true) AppButtonRole.Error else AppButtonRole.Primary,
        variant = AppButtonVariant.Tonal,
        onClick = actions.onBoost,
        enabled = status != null && !state.busy && (!state.locked || status.boostActive),
        modifier = Modifier.fillMaxWidth().testTag(HEATING_BOOST_TAG),
    )
    if (state.valveCalibrationStarted) ValveCalibrationStartedBanner()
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
private fun BatteryPill(state: HeatingUiState) {
    val percent = state.batteryPercent
    val low = state.status?.issues?.contains(ValveIssue.BATTERY_LOW) == true ||
        percent != null && percent <= LOW_BATTERY_PERCENT
    val colors = MaterialTheme.colorScheme
    AppStatusPill(
        text = if (percent == null) {
            stringResource(R.string.heating_battery_unknown)
        } else {
            stringResource(R.string.heating_battery, percent)
        },
        containerColor = if (low) colors.errorContainer else colors.primaryContainer,
        contentColor = if (low) colors.onErrorContainer else colors.onPrimaryContainer,
        icon = if (low) Icons.Outlined.BatteryAlert else Icons.Outlined.BatteryFull,
        modifier = Modifier.testTag(HEATING_BATTERY_TAG),
    )
}

@Composable
private fun ModePills(state: HeatingUiState) {
    val mode = state.mode ?: return
    val colors = MaterialTheme.colorScheme
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        AppStatusPill(
            text = stringResource(mode.labelRes()),
            containerColor = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer,
            icon = mode.icon(),
            modifier = Modifier.testTag(HEATING_MODE_TAG),
        )
        if (state.status?.boostActive == true) {
            AppStatusPill(
                text = stringResource(R.string.heating_mode_boost),
                containerColor = colors.errorContainer,
                contentColor = colors.onErrorContainer,
                icon = Icons.Outlined.LocalFireDepartment,
            )
        }
    }
}

@Composable
private fun SetPoint(state: HeatingUiState) {
    val label: String
    val value: String
    val tag: String
    when (state.mode) {
        HeatingMode.STAGE -> {
            label = stringResource(R.string.heating_stage)
            value = state.shownStage?.level?.toString() ?: stringResource(R.string.heating_unknown_value)
            tag = HEATING_STAGE_TAG
        }
        HeatingMode.MANUAL -> {
            label = stringResource(R.string.heating_manual_position)
            value = state.status?.valvePercent?.let { stringResource(R.string.heating_percent, it) }
                ?: stringResource(R.string.heating_unknown_value)
            tag = HEATING_POSITION_TAG
        }
        else -> {
            label = stringResource(R.string.heating_target)
            value = temperatureText(state.shownTarget)
            tag = HEATING_TARGET_TAG
        }
    }
    Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(text = value, style = MaterialTheme.typography.displaySmall, modifier = Modifier.testTag(tag))
}

@Composable
private fun StageSelector(state: HeatingUiState, onStage: (HeatingStage) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        Text(stringResource(R.string.heating_stages), style = MaterialTheme.typography.titleSmall)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            HeatingStage.entries.forEach { stage ->
                AppFilterChip(
                    selected = state.shownStage == stage,
                    onClick = { onStage(stage) },
                    label = {
                        Text(
                            text = stage.level.toString(),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    enabled = state.status != null && (!state.locked || stage.level == 0),
                    modifier = Modifier.weight(1f).testTag(heatingStageTag(stage)),
                )
            }
        }
    }
}

private fun HeatingMode.labelRes(): Int = when (this) {
    HeatingMode.TEMPERATURE -> R.string.heating_mode_temperature
    HeatingMode.STAGE -> R.string.heating_mode_stage
    HeatingMode.MANUAL -> R.string.heating_mode_manual
}

private fun HeatingMode.icon(): ImageVector = when (this) {
    HeatingMode.TEMPERATURE -> Icons.Outlined.Thermostat
    HeatingMode.STAGE -> Icons.Outlined.Stairs
    HeatingMode.MANUAL -> Icons.Outlined.Tune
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
    ValveError.LOCKED -> R.string.error_heating_locked
}

fun ValveIssue.messageRes(): Int = when (this) {
    ValveIssue.NOT_CALIBRATED -> R.string.heating_issue_not_calibrated
    ValveIssue.NOT_MOUNTED -> R.string.heating_issue_not_mounted
    ValveIssue.BATTERY_LOW -> R.string.heating_issue_battery_low
    ValveIssue.EXTERNAL_TEMPERATURE_MISSING -> R.string.heating_issue_external_missing
}

const val HEATING_LOCK_TAG = "heating_lock"
const val HEATING_BOOST_TAG = "heating_boost"
const val HEATING_ROOM_SENSOR_TAG = "heating_room_sensor"
const val HEATING_ROOM_SENSOR_HINT_TAG = "heating_room_sensor_hint"
const val HEATING_CLOCK_TAG = "heating_clock"
const val HEATING_PAIR_PHONE_TAG = "heating_pair_phone"
const val HEATING_PAIR_PHONE_CONFIRM_TAG = "heating_pair_phone_confirm"

fun heatingPairTag(address: String) = "heating_pair_$address"

fun heatingSelectTag(address: String) = "heating_select_$address"

const val HEATING_ADD_TAG = "heating_add"
const val HEATING_ADD_CANCEL_TAG = "heating_add_cancel"
const val HEATING_RENAME_TAG = "heating_rename"
const val HEATING_RENAME_CONFIRM_TAG = "heating_rename_confirm"
const val HEATING_NAME_TAG = "heating_name"
const val HEATING_ROUTE_TAG = "heating_route"

fun heatingStageTag(stage: HeatingStage) = "heating_stage_${stage.level}"

private const val LOW_BATTERY_PERCENT = 20

const val HEATING_BATTERY_TAG = "heating_battery"
const val HEATING_MODE_TAG = "heating_mode"
const val HEATING_STAGE_TAG = "heating_stage"
const val HEATING_POSITION_TAG = "heating_position"
const val HEATING_PROGRESS_TAG = "heating_progress"
const val HEATING_TARGET_TAG = "heating_target"
const val HEATING_REMOVE_TAG = "heating_remove"
const val HEATING_CALIBRATION_OPEN_TAG = "heating_calibration_open"
const val HEATING_CONFIRM_REMOVE_TAG = "heating_confirm_remove"
