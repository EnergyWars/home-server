package com.wafflehq.lightdeck.ui.blesensors

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.wafflehq.homeserver.shared.model.SensorCandidateDto
import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.homeserver.shared.model.SensorReadingDto
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.trv.TrvPermissions
import com.wafflehq.lightdeck.ui.heating.FailureBanner
import kotlinx.coroutines.launch
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RoutineDescriber
import com.wafflehq.lightdeck.ui.components.BusyIndicator
import com.wafflehq.lightdeck.ui.components.EmptyHint
import com.wafflehq.lightdeck.ui.components.ErrorBanner
import com.wafflehq.lightdeck.ui.components.PageScaffold
import com.wafflehq.lightdeck.ui.components.SectionLabel
import com.wafflehq.lightdeck.ui.components.Shell
import com.wafflehq.lightdeck.ui.components.TextInput
import com.wafflehq.lightdeck.ui.events.EventTime
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.button.AppExtendedFab
import com.wafflehq.lib.uicore.button.AppIconButton
import com.wafflehq.lib.uicore.components.AppBanner
import com.wafflehq.lib.uicore.components.AppBannerRole
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.components.AppDialog
import com.wafflehq.lib.uicore.components.AppStatTile
import com.wafflehq.lib.uicore.components.DeleteConfirmationDialog
import com.wafflehq.lib.uicore.theme.AppSpacing

object BleSensorsTags {
    const val ROOT = "ble_sensors_root"
    const val SCAN = "ble_sensors_scan"
    const val NAME = "ble_sensors_name"
    const val CONFIRM = "ble_sensors_confirm"
    const val CLOCK_CONFIRM = "ble_sensors_clock_confirm"
    fun clock(address: String) = "ble_sensor_clock_$address"
    fun card(address: String) = "ble_sensor_$address"
    fun add(address: String) = "ble_sensor_add_$address"
    fun rename(address: String) = "ble_sensor_rename_$address"
    fun delete(address: String) = "ble_sensor_delete_$address"
}

data class BleSensorsActions(
    val onScan: () -> Unit = {},
    val onAdd: (SensorCandidateDto, String) -> Unit = { _, _ -> },
    val onRename: (String, String) -> Unit = { _, _ -> },
    val onRemove: (String) -> Unit = {},
    val onDismissError: () -> Unit = {},
    val onGrantPermission: () -> Unit = {},
    val onSetClock: (String) -> Unit = {},
)

@Composable
fun BleSensorsRoute(shell: Shell, viewModel: BleSensorsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var clockAddress by rememberSaveable { mutableStateOf<String?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.retryListening()
        clockAddress?.let(viewModel::setClock)
        clockAddress = null
    }
    LaunchedEffect(lifecycleOwner, viewModel) {
        viewModel.refresh()
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch { viewModel.listen() }
            viewModel.watch()
        }
    }
    BleSensorsContent(
        shell, state, error, busy,
        BleSensorsActions(
            viewModel::scan, viewModel::add, viewModel::rename, viewModel::remove, viewModel::dismissError,
            onGrantPermission = { permissionLauncher.launch(TrvPermissions.required().toTypedArray()) },
            onSetClock = {
                clockAddress = it
                permissionLauncher.launch(TrvPermissions.required().toTypedArray())
            },
        ),
    )
}

fun sensorKindLabel(kind: SensorKind): Int = when (kind) {
    SensorKind.CONTACT -> R.string.sensor_kind_contact
    SensorKind.CLIMATE -> R.string.sensor_kind_climate
}

@Composable
fun BleSensorsContent(shell: Shell, state: BleSensorsState, error: UiText?, busy: Boolean, actions: BleSensorsActions) {
    var adding by remember { mutableStateOf<SensorCandidateDto?>(null) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var timing by rememberSaveable { mutableStateOf<String?>(null) }
    PageScaffold(
        title = stringResource(R.string.nav_ble_sensors),
        shell = shell,
        tag = BleSensorsTags.ROOT,
        floating = {
            AppExtendedFab(
                text = stringResource(R.string.sensor_scan),
                icon = Icons.Outlined.Bluetooth,
                role = AppButtonRole.Primary,
                onClick = actions.onScan,
                modifier = Modifier.testTag(BleSensorsTags.SCAN),
            )
        },
    ) {
        BusyIndicator(busy)
        ErrorBanner(error, actions.onDismissError)
        if (state.serverUnreachable) {
            AppBanner(text = stringResource(R.string.sensor_phone_only), role = AppBannerRole.Warning, icon = Icons.Outlined.WarningAmber)
        }
        state.phoneFailure?.let { FailureBanner(it, actions.onGrantPermission) }
        state.clockResult?.let { success ->
            AppBanner(
                text = stringResource(if (success) R.string.sensor_clock_set else R.string.sensor_clock_failed),
                role = if (success) AppBannerRole.Primary else AppBannerRole.Error,
                icon = Icons.Outlined.Schedule,
            )
        }
        state.candidates?.let { candidates ->
            SectionLabel(stringResource(R.string.sensor_found))
            if (candidates.isEmpty()) EmptyHint(stringResource(R.string.sensor_found_none))
            candidates.forEach { candidate -> CandidateCard(candidate) { adding = candidate } }
        }
        val sensors = state.sensors.orEmpty()
        if (state.sensors != null && sensors.isEmpty()) EmptyHint(stringResource(R.string.sensor_hub_empty))
        sensors.forEach { sensor ->
            SensorCard(
                sensor,
                settingClock = state.settingClock == sensor.address,
                onSetClock = { timing = sensor.address },
                onRename = { renaming = sensor.address },
                onDelete = { deleting = sensor.address },
            )
        }
    }
    timing?.let { address ->
        AppDialog(
            onDismissRequest = { timing = null },
            title = { Text(stringResource(R.string.sensor_clock)) },
            text = { Text(stringResource(R.string.sensor_clock_steps)) },
            confirmButton = {
                AppButton(
                    text = stringResource(R.string.sensor_clock), role = AppButtonRole.Primary, variant = AppButtonVariant.Tonal,
                    onClick = {
                        timing = null
                        actions.onSetClock(address)
                    },
                    modifier = Modifier.testTag(BleSensorsTags.CLOCK_CONFIRM),
                )
            },
            dismissButton = {
                AppButton(text = stringResource(R.string.label_cancel), role = AppButtonRole.Neutral, variant = AppButtonVariant.Text, onClick = { timing = null })
            },
        )
    }
    adding?.let { candidate ->
        NameDialog(
            title = stringResource(R.string.sensor_add_title),
            initial = candidate.name ?: stringResource(sensorKindLabel(candidate.kind)),
            onConfirm = {
                actions.onAdd(candidate, it)
                adding = null
            },
            onDismiss = { adding = null },
        )
    }
    state.sensors.orEmpty().firstOrNull { it.address == renaming }?.let { sensor ->
        NameDialog(
            title = stringResource(R.string.sensor_rename_title),
            initial = sensor.name,
            onConfirm = {
                actions.onRename(sensor.address, it)
                renaming = null
            },
            onDismiss = { renaming = null },
        )
    }
    state.sensors.orEmpty().firstOrNull { it.address == deleting }?.let { sensor ->
        DeleteConfirmationDialog(
            title = stringResource(R.string.sensor_delete_title),
            message = stringResource(R.string.sensor_delete_message, sensor.name),
            onConfirm = {
                actions.onRemove(sensor.address)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun CandidateCard(candidate: SensorCandidateDto, onAdd: () -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(AppSpacing.md), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            Text(stringResource(sensorKindLabel(candidate.kind)), style = MaterialTheme.typography.titleMedium)
            Text(candidate.address, style = MaterialTheme.typography.bodySmall)
            AppButton(
                text = stringResource(R.string.sensor_add),
                role = AppButtonRole.Primary,
                variant = AppButtonVariant.Tonal,
                onClick = onAdd,
                modifier = Modifier.fillMaxWidth().testTag(BleSensorsTags.add(candidate.address)),
            )
        }
    }
}

@Composable
private fun SensorCard(
    sensor: SensorDto,
    settingClock: Boolean,
    onSetClock: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    AppCard(modifier = Modifier.fillMaxWidth().testTag(BleSensorsTags.card(sensor.address))) {
        Column(modifier = Modifier.padding(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(sensor.name, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(sensorKindLabel(sensor.kind)), style = MaterialTheme.typography.bodySmall)
                }
                AppIconButton(
                    icon = Icons.Outlined.Edit, contentDescription = stringResource(R.string.sensor_rename_title), role = AppButtonRole.Neutral,
                    onClick = onRename, modifier = Modifier.testTag(BleSensorsTags.rename(sensor.address)),
                )
                AppIconButton(
                    icon = Icons.Outlined.Delete, contentDescription = stringResource(R.string.sensor_delete_title), role = AppButtonRole.Error,
                    onClick = onDelete, modifier = Modifier.testTag(BleSensorsTags.delete(sensor.address)),
                )
            }
            ReadingTiles(sensor.reading)
            if (sensor.kind == SensorKind.CLIMATE) {
                AppButton(
                    text = stringResource(R.string.sensor_clock),
                    role = AppButtonRole.Primary,
                    variant = AppButtonVariant.Tonal,
                    leadingIcon = Icons.Outlined.Schedule,
                    enabled = !settingClock,
                    onClick = onSetClock,
                    modifier = Modifier.fillMaxWidth().testTag(BleSensorsTags.clock(sensor.address)),
                )
            }
            if (sensor.stale) {
                AppBanner(text = stringResource(R.string.sensor_stale), role = AppBannerRole.Warning, icon = Icons.Outlined.WarningAmber)
            }
            sensor.contactChangedAt?.let { Text(stringResource(R.string.sensor_contact_since, EventTime.format(it)), style = MaterialTheme.typography.bodySmall) }
            Text(
                text = sensor.lastSeen?.let { stringResource(R.string.sensor_last_seen, EventTime.format(it)) }
                    ?: stringResource(R.string.sensor_never_seen),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadingTiles(reading: SensorReadingDto) {
    val tiles = buildList {
        reading.contactOpen?.let {
            add(stringResource(if (it) R.string.state_open else R.string.state_closed) to stringResource(R.string.sensor_label_contact))
        }
        reading.temperature?.let {
            add(stringResource(R.string.heating_celsius, it) to stringResource(R.string.label_temperature))
        }
        reading.humidity?.let { add(stringResource(R.string.value_percent, it) to stringResource(R.string.sensor_label_humidity)) }
        reading.motion?.let {
            add(stringResource(if (it) R.string.motion_detected else R.string.motion_none) to stringResource(R.string.label_motion))
        }
        reading.brightness?.let {
            add(stringResource(RoutineDescriber.brightnessLabel(it)) to stringResource(R.string.label_light_level))
        }
        reading.lux?.let { add(RoutineDescriber.number(it) to stringResource(R.string.field_lux)) }
        reading.batteryPercent?.let { add(stringResource(R.string.value_percent, it) to stringResource(R.string.sensor_label_battery)) }
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
    ) {
        tiles.forEach { (value, label) -> AppStatTile(value = value, label = label) }
    }
    if (reading.batteryLow == true) {
        AppBanner(text = stringResource(R.string.sensor_battery_low), role = AppBannerRole.Warning, icon = Icons.Outlined.WarningAmber)
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable(initial) { mutableStateOf(initial) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TextInput(stringResource(R.string.editor_name), name, { name = it }, tag = BleSensorsTags.NAME) },
        confirmButton = {
            AppButton(
                text = stringResource(R.string.label_apply), role = AppButtonRole.Primary, enabled = name.isNotBlank(),
                onClick = { onConfirm(name) }, modifier = Modifier.testTag(BleSensorsTags.CONFIRM),
            )
        },
        dismissButton = {
            AppButton(text = stringResource(R.string.label_cancel), role = AppButtonRole.Neutral, variant = AppButtonVariant.Text, onClick = onDismiss)
        },
    )
}
