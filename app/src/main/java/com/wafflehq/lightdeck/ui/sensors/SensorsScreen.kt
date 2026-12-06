package com.wafflehq.lightdeck.ui.sensors

import com.wafflehq.homeserver.shared.model.MotionSensorDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.lightdeck.ui.components.CommitSlider
import com.wafflehq.lightdeck.ui.components.SwitchLine
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.MotionPhotosOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.model.DeviceBattery
import com.wafflehq.lightdeck.domain.model.MotionSensor
import com.wafflehq.lightdeck.ui.components.AppHeaderScaffold
import com.wafflehq.lightdeck.ui.components.BigActionButton
import com.wafflehq.lightdeck.ui.components.ErrorSnackbarEffect
import com.wafflehq.lightdeck.ui.components.FailedContent
import com.wafflehq.lightdeck.ui.components.HeaderItem
import com.wafflehq.lightdeck.ui.components.LoadingContent
import com.wafflehq.lightdeck.ui.components.NotConfiguredContent
import com.wafflehq.lightdeck.ui.components.SectionLabel
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.button.AppIconButton
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.components.AppEmptyState
import com.wafflehq.lib.uicore.components.AppSnackbarHost
import com.wafflehq.lib.uicore.components.AppStatTile
import com.wafflehq.lib.uicore.theme.AppSpacing

data class SensorsActions(
    val onMotionEnabled: (MotionSensor, Boolean) -> Unit = { _, _ -> },
    val onRefresh: () -> Unit = {},
    val onSetup: () -> Unit = {},
    val onUpdate: (String, MotionSensorSettingsDto) -> Unit = { _, _ -> },
)

@Composable
fun SensorsRoute(
    onOpenMenu: () -> Unit,
    onNavigateHome: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSetup: () -> Unit,
    viewModel: SensorsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, viewModel) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.autoRefresh() }
    }
    ErrorSnackbarEffect(viewModel.errors, snackbarHostState)
    SensorsScreen(
        state = state,
        actions = SensorsActions(viewModel::setMotionEnabled, viewModel::refresh, onOpenSetup, viewModel::updateMotionSensor),
        snackbarHostState = snackbarHostState,
        onOpenMenu = onOpenMenu,
        onNavigateHome = onNavigateHome,
        onOpenSettings = onOpenSettings,
    )
}

@Composable
fun SensorsScreen(
    state: SensorsUiState,
    actions: SensorsActions,
    snackbarHostState: SnackbarHostState,
    onOpenMenu: () -> Unit,
    onNavigateHome: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    AppHeaderScaffold(
        title = stringResource(R.string.sensors_title),
        activeItem = HeaderItem.None,
        onOpenMenu = onOpenMenu,
        onNavigateHome = onNavigateHome,
        onOpenSettings = onOpenSettings,
        snackbarHost = { AppSnackbarHost(snackbarHostState) },
        actions = {
            AppIconButton(
                icon = Icons.Outlined.Refresh,
                contentDescription = stringResource(R.string.cd_refresh),
                role = AppButtonRole.Neutral,
                onClick = actions.onRefresh,
            )
        },
    ) { padding ->
        when (state) {
            SensorsUiState.Loading -> LoadingContent(Modifier.padding(padding))
            SensorsUiState.NotConfigured -> NotConfiguredContent(actions.onSetup, Modifier.padding(padding))
            is SensorsUiState.Failed -> FailedContent(state.error, actions.onRefresh, actions.onSetup, Modifier.padding(padding))
            is SensorsUiState.Ready -> SensorsContent(state, actions, padding)
        }
    }
}

@Composable
private fun SensorsContent(state: SensorsUiState.Ready, actions: SensorsActions, padding: PaddingValues) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag(SENSORS_LIST_TAG),
        contentPadding = PaddingValues(
            start = AppSpacing.lg,
            end = AppSpacing.lg,
            top = padding.calculateTopPadding() + AppSpacing.md,
            bottom = padding.calculateBottomPadding() + AppSpacing.xl,
        ),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.lg),
    ) {
        if (state.sensors.isEmpty() && state.batteries.isEmpty()) {
            item(key = "empty") { AppEmptyState(text = stringResource(R.string.sensors_empty)) }
        }
        items(state.sensors, key = { it.deviceId }) { device -> SensorCard(device, actions) }
        if (state.batteries.isNotEmpty()) {
            item(key = "batteries_label") { SectionLabel(stringResource(R.string.label_batteries)) }
            items(state.batteries, key = { "battery_" + it.deviceId }) { battery -> BatteryRow(battery) }
        }
    }
}

@Composable
private fun SensorCard(device: SensorDevice, actions: SensorsActions) {
    AppCard(modifier = Modifier.fillMaxWidth().testTag(SENSOR_CARD_TAG + device.deviceId)) {
        Column(Modifier.padding(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
            Text(
                text = device.name.ifBlank { stringResource(R.string.sensor_unnamed) },
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.md), modifier = Modifier.fillMaxWidth()) {
                device.motion?.let { motion ->
                    AppStatTile(
                        value = stringResource(motionStateRes(motion)),
                        label = stringResource(R.string.label_motion),
                        modifier = Modifier.weight(1f),
                    )
                }
                device.temperature?.celsius?.let { celsius ->
                    AppStatTile(
                        value = stringResource(R.string.value_celsius, celsius),
                        label = stringResource(R.string.label_temperature),
                        modifier = Modifier.weight(1f),
                    )
                }
                device.lightLevel?.lux?.let { lux ->
                    AppStatTile(
                        value = stringResource(R.string.value_lux, lux),
                        label = stringResource(R.string.label_light_level),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            device.battery?.let { BatteryRow(it) }
            device.motion?.let { motion ->
                BigActionButton(
                    text = stringResource(if (motion.enabled) R.string.action_disable_motion else R.string.action_enable_motion),
                    icon = if (motion.enabled) Icons.Outlined.MotionPhotosOff else Icons.AutoMirrored.Outlined.DirectionsWalk,
                    role = if (motion.enabled) AppButtonRole.Neutral else AppButtonRole.Primary,
                    variant = if (motion.enabled) AppButtonVariant.Tonal else AppButtonVariant.Filled,
                    onClick = { actions.onMotionEnabled(motion, !motion.enabled) },
                    modifier = Modifier.fillMaxWidth().testTag(MOTION_TOGGLE_TAG + motion.id),
                )
            }
            device.settings?.let { MotionSettings(it, actions.onUpdate) }
        }
    }
}

@Composable
private fun MotionSettings(sensor: MotionSensorDto, onUpdate: (String, MotionSensorSettingsDto) -> Unit) {
    val max = sensor.sensitivityMax
    if (max != null && max > 1) {
        Text(stringResource(R.string.sensor_sensitivity, sensor.sensitivity ?: 0, max), style = MaterialTheme.typography.labelLarge)
        CommitSlider(
            value = (sensor.sensitivity ?: 1).toFloat(),
            range = 1f..max.toFloat(),
            steps = (max - 2).coerceAtLeast(0),
            onCommit = { onUpdate(sensor.id, MotionSensorSettingsDto(sensitivity = it.toInt())) },
            modifier = Modifier.testTag(SENSITIVITY_TAG + sensor.id),
        )
    }
    sensor.temperatureEnabled?.let { enabled ->
        SwitchLine(
            stringResource(R.string.sensor_temperature_enabled),
            enabled,
            { onUpdate(sensor.id, MotionSensorSettingsDto(temperatureEnabled = it)) },
            tag = TEMPERATURE_SWITCH_TAG + sensor.id,
        )
    }
    sensor.lightLevelEnabled?.let { enabled ->
        SwitchLine(
            stringResource(R.string.sensor_light_enabled),
            enabled,
            { onUpdate(sensor.id, MotionSensorSettingsDto(lightLevelEnabled = it)) },
            tag = LIGHT_LEVEL_SWITCH_TAG + sensor.id,
        )
    }
}

@Composable
private fun BatteryRow(battery: DeviceBattery) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            imageVector = if (battery.low) Icons.Outlined.BatteryAlert else Icons.Outlined.BatteryFull,
            contentDescription = null,
            tint = if (battery.low) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = battery.name.ifBlank { stringResource(R.string.sensor_unnamed) },
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.value_percent, battery.percent),
            style = MaterialTheme.typography.titleSmall,
            color = if (battery.low) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun motionStateRes(motion: MotionSensor): Int = when {
    !motion.enabled -> R.string.motion_disabled
    motion.motionDetected == true -> R.string.motion_detected
    motion.motionDetected == false -> R.string.motion_none
    else -> R.string.motion_unknown
}

const val SENSORS_LIST_TAG = "sensors_list"
const val SENSOR_CARD_TAG = "sensor_card_"
const val MOTION_TOGGLE_TAG = "motion_toggle_"

const val SENSITIVITY_TAG = "sensor_sensitivity_"
const val TEMPERATURE_SWITCH_TAG = "sensor_temperature_"
const val LIGHT_LEVEL_SWITCH_TAG = "sensor_light_level_"
