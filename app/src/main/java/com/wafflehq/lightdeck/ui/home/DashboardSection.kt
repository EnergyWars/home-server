package com.wafflehq.lightdeck.ui.home

import com.wafflehq.lib.uicore.components.AppFilterChip
import com.wafflehq.lightdeck.domain.dashboard.DashboardCard
import com.wafflehq.lightdeck.domain.dashboard.DashboardItem
import com.wafflehq.lightdeck.domain.dashboard.DashboardLayout
import com.wafflehq.lightdeck.domain.model.LightGroup
import androidx.compose.material.icons.outlined.SensorWindow
import androidx.compose.material3.Switch
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.climate.TemperatureScale
import com.wafflehq.lightdeck.domain.climate.TemperatureTone
import com.wafflehq.lightdeck.ui.theme.temperatureColors
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.theme.AppSpacing

const val DASHBOARD_TAG = "dashboard"
const val DASHBOARD_CLIMATE_TAG = "dashboard_climate"
const val DASHBOARD_LIGHTS_TAG = "dashboard_lights"
const val DASHBOARD_ALL_LIGHTS_TAG = "dashboard_all_lights"
const val DASHBOARD_VALVE_TAG = "dashboard_valve"
const val DASHBOARD_WINDOWS_TAG = "dashboard_windows"

private const val GAUGE_MIN_CELSIUS = 10.0
private const val GAUGE_MAX_CELSIUS = 30.0
private const val PERCENT = 100f
private const val START_ANGLE = 135f
private const val SWEEP_ANGLE = 270f

fun temperatureShare(celsius: Double): Float =
    ((celsius - GAUGE_MIN_CELSIUS) / (GAUGE_MAX_CELSIUS - GAUGE_MIN_CELSIUS)).toFloat().coerceIn(0f, 1f)

fun toneLabel(tone: TemperatureTone): Int = when (tone) {
    TemperatureTone.COLD -> R.string.dashboard_cold
    TemperatureTone.COOL -> R.string.dashboard_cool
    TemperatureTone.COMFORT -> R.string.dashboard_comfort
    TemperatureTone.WARM -> R.string.dashboard_warm
    TemperatureTone.HOT -> R.string.dashboard_hot
}

@Composable
fun DashboardSection(
    state: DashboardState,
    onOpenClimate: () -> Unit,
    onOpenHeating: () -> Unit,
    onAllLights: (Boolean) -> Unit = {},
    onRoom: (LightGroup, Boolean) -> Unit = { _, _ -> },
    layout: DashboardLayout = DashboardLayout(),
) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag(DASHBOARD_TAG),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
    ) {
        layout.visibleCards.forEach { card ->
            when (card) {
                DashboardCard.CLIMATE -> state.climates.filter { layout.isShown(it.key) }.forEach { ClimateCard(it, onOpenClimate) }
                DashboardCard.WINDOWS -> state.windows.filter { layout.isShown(it.key) }.takeIf { it.isNotEmpty() }?.let { WindowsCard(it) }
                DashboardCard.LIGHTS -> state.lights?.let { lights ->
                    val showAll = layout.isShown(DashboardItem.ALL_LIGHTS)
                    val rooms = lights.rooms.filter { layout.isShown(DashboardItem.room(it.group.id)) }
                    if (showAll || rooms.isNotEmpty()) LightsCard(lights.copy(rooms = rooms), showAll, onAllLights, onRoom)
                }
                DashboardCard.VALVE -> state.valve?.let { ValveTile(it, onOpenHeating, Modifier.fillMaxWidth()) }
            }
        }
    }
}

@Composable
private fun WindowsCard(windows: List<DashboardWindow>) {
    AppCard(modifier = Modifier.fillMaxWidth().testTag(DASHBOARD_WINDOWS_TAG)) {
        Column(modifier = Modifier.padding(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            Text(stringResource(R.string.dashboard_windows), style = MaterialTheme.typography.titleMedium)
            windows.forEach { window ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.md),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SensorWindow,
                        contentDescription = null,
                        tint = if (window.open == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(window.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(
                        text = when (window.open) {
                            true -> stringResource(R.string.state_open)
                            false -> stringResource(R.string.state_closed)
                            null -> stringResource(R.string.dashboard_unknown)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (window.open == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ClimateCard(climate: DashboardClimate, onClick: () -> Unit) {
    val colors = temperatureColors()
    AppCard(onClick = onClick, modifier = Modifier.fillMaxWidth().testTag(DASHBOARD_CLIMATE_TAG)) {
        Column(
            modifier = Modifier.padding(AppSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
        ) {
            Text(climate.name ?: stringResource(R.string.dashboard_thermostat_room), style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.lg, Alignment.CenterHorizontally),
            ) {
                climate.temperature?.let { celsius ->
                    Gauge(
                        share = temperatureShare(celsius),
                        color = colors.of(celsius),
                        value = stringResource(R.string.chart_celsius, celsius),
                        label = stringResource(toneLabel(TemperatureScale.tone(celsius))),
                        modifier = Modifier.weight(1f),
                    )
                }
                climate.humidity?.let { humidity ->
                    Gauge(
                        share = humidity / PERCENT,
                        color = MaterialTheme.colorScheme.primary,
                        value = stringResource(R.string.chart_percent, humidity),
                        label = stringResource(R.string.dashboard_humidity),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun Gauge(share: Float, color: Color, value: String, label: String, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val description = stringResource(R.string.chart_readout, label, value)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(
            modifier = Modifier
                .widthIn(max = 160.dp)
                .fillMaxWidth()
                .aspectRatio(1f)
                .semantics { contentDescription = description },
        ) {
            val stroke = Stroke(width = size.width * 0.09f, cap = StrokeCap.Round)
            val inset = Offset(stroke.width / 2, stroke.width / 2)
            val arc = Size(size.width - stroke.width, size.height - stroke.width)
            drawArc(track, START_ANGLE, SWEEP_ANGLE, useCenter = false, topLeft = inset, size = arc, style = stroke)
            drawArc(color, START_ANGLE, SWEEP_ANGLE * share.coerceIn(0f, 1f), useCenter = false, topLeft = inset, size = arc, style = stroke)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.headlineSmall)
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LightsCard(lights: DashboardLights, showAll: Boolean, onAll: (Boolean) -> Unit, onRoom: (LightGroup, Boolean) -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth().testTag(DASHBOARD_LIGHTS_TAG)) {
        Column(modifier = Modifier.padding(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            if (showAll) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.md),
                ) {
                    Icon(
                        imageVector = if (lights.on) Icons.Filled.Lightbulb else Icons.Outlined.Lightbulb,
                        contentDescription = null,
                        tint = if (lights.on) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        },
                        modifier = Modifier.size(48.dp),
                    )
                    Text(
                        stringResource(if (lights.on) R.string.dashboard_light_on else R.string.dashboard_light_off),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    val allDescription = stringResource(R.string.dashboard_all_lights)
                    Switch(
                        checked = lights.on,
                        onCheckedChange = onAll,
                        modifier = Modifier.testTag(DASHBOARD_ALL_LIGHTS_TAG).semantics { contentDescription = allDescription },
                    )
                }
            }
            if (lights.rooms.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                    lights.rooms.forEach { room ->
                        AppFilterChip(
                            selected = room.on,
                            onClick = { onRoom(room.group, !room.on) },
                            label = { Text(room.group.name) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ValveTile(valve: DashboardValve, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AppCard(onClick = onClick, modifier = modifier.testTag(DASHBOARD_VALVE_TAG)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(AppSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            Gauge(
                share = (valve.percent ?: 0) / PERCENT,
                color = MaterialTheme.colorScheme.primary,
                value = valve.percent?.let { stringResource(R.string.chart_percent, it) }
                    ?: stringResource(R.string.dashboard_unknown),
                label = stringResource(R.string.dashboard_valve),
                modifier = Modifier.fillMaxWidth(),
            )
            valve.targetCelsius?.let {
                Text(
                    stringResource(R.string.dashboard_target, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
