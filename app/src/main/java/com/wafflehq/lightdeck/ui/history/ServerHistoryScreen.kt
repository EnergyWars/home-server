package com.wafflehq.lightdeck.ui.history

import com.wafflehq.homeserver.shared.model.SensorHistoryReportDto
import com.wafflehq.homeserver.shared.model.SensorKind
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wafflehq.homeserver.shared.model.HistoryResolution
import com.wafflehq.homeserver.shared.model.LightHistoryDto
import com.wafflehq.homeserver.shared.model.LightHistoryReportDto
import com.wafflehq.homeserver.shared.model.ValveHistoryDto
import com.wafflehq.homeserver.shared.model.ValveHistoryReportDto
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.ui.components.BusyIndicator
import com.wafflehq.lightdeck.ui.components.EmptyHint
import com.wafflehq.lightdeck.ui.components.ErrorBanner
import com.wafflehq.lightdeck.ui.components.PageScaffold
import com.wafflehq.lightdeck.ui.components.Shell
import com.wafflehq.lightdeck.ui.statistics.BarChart
import com.wafflehq.lightdeck.ui.statistics.LineChart
import com.wafflehq.lightdeck.ui.statistics.ShareBar
import com.wafflehq.lightdeck.ui.statistics.StatisticsRange
import com.wafflehq.lightdeck.ui.statistics.formatDuration
import com.wafflehq.lightdeck.ui.theme.temperatureColors
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.components.AppFilterChip
import com.wafflehq.lib.uicore.theme.AppSpacing
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object ServerHistoryTags {
    const val ROOT = "server_history_root"
    const val LIGHTS_EMPTY = "server_history_lights_empty"
    const val VALVES_EMPTY = "server_history_valves_empty"
    const val USAGE = "server_history_usage"
    fun range(range: StatisticsRange) = "server_history_range_${range.name}"
    fun light(id: String) = "server_history_light_$id"
    fun valve(address: String) = "server_history_valve_$address"
}

data class ServerHistoryActions(
    val onRange: (StatisticsRange) -> Unit = {},
    val onDismissError: () -> Unit = {},
)

@Composable
fun ServerHistoryRoute(shell: Shell, viewModel: ServerHistoryViewModel = hiltViewModel()) {
    val state by viewModel.history.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    ServerHistoryContent(shell, state, error, busy, ServerHistoryActions(viewModel::selectRange, viewModel::dismissError))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServerHistoryContent(
    shell: Shell,
    state: ServerHistoryState,
    error: UiText?,
    busy: Boolean,
    actions: ServerHistoryActions,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    PageScaffold(title = stringResource(R.string.nav_history), shell = shell, tag = ServerHistoryTags.ROOT) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            StatisticsRange.entries.forEach { range ->
                AppFilterChip(
                    selected = state.range == range,
                    onClick = { actions.onRange(range) },
                    label = { Text(stringResource(rangeLabel(range))) },
                    modifier = Modifier.testTag(ServerHistoryTags.range(range)),
                )
            }
        }
        BusyIndicator(busy)
        ErrorBanner(error, actions.onDismissError)
        state.lights?.let { report ->
            LightTotalsCard(report)
            if (report.lights.isNotEmpty()) LightUsageCard(report, zone)
        }
        state.valves?.let { report -> ValveCard(report, zone) }
        state.sensors?.takeIf { it.sensors.isNotEmpty() }?.let { report -> SensorHistoryCard(report, zone) }
    }
}

@Composable
private fun HistoryCard(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AppCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
            Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold))
            content()
        }
    }
}

@Composable
private fun HintText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun LightTotalsCard(report: LightHistoryReportDto) {
    HistoryCard(stringResource(R.string.history_lights_title)) {
        if (report.lights.isEmpty()) {
            EmptyHint(stringResource(R.string.history_lights_empty), modifier = Modifier.testTag(ServerHistoryTags.LIGHTS_EMPTY))
        } else {
            HintText(stringResource(R.string.history_total, formatDuration(report.totalOnMillis)))
            val max = report.lights.maxOf { it.onMillis }.coerceAtLeast(1L)
            report.lights.forEach { light -> LightBar(light, light.onMillis.toFloat() / max) }
        }
    }
}

@Composable
private fun LightBar(light: LightHistoryDto, fraction: Float) {
    val duration = formatDuration(light.onMillis)
    Column(modifier = Modifier.testTag(ServerHistoryTags.light(light.lightId)), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(light.name, style = MaterialTheme.typography.titleSmall)
            Text(duration, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
        }
        ShareBar(fraction = fraction, description = stringResource(R.string.statistics_chart_description, light.name) + " " + duration)
        HintText(stringResource(R.string.history_switch_ons, light.switchOns))
    }
}

@Composable
private fun LightUsageCard(report: LightHistoryReportDto, zone: ZoneId) {
    val title = stringResource(if (report.resolution == HistoryResolution.HOUR) R.string.history_usage_hourly else R.string.history_usage_daily)
    HistoryCard(title, modifier = Modifier.testTag(ServerHistoryTags.USAGE)) {
        BarChart(
            values = report.bucketTotals(),
            description = stringResource(R.string.statistics_chart_description, title),
            startLabel = bucketLabel(report.bucketStarts.firstOrNull(), report.resolution, zone),
            endLabel = bucketLabel(report.bucketStarts.lastOrNull(), report.resolution, zone),
            labels = report.bucketStarts.map { bucketLabel(it, report.resolution, zone) },
            valueText = { formatDuration(it) },
        )
    }
}

@Composable
private fun ValveCard(report: ValveHistoryReportDto, zone: ZoneId) {
    HistoryCard(stringResource(R.string.history_valves_title)) {
        if (report.valves.isEmpty()) {
            EmptyHint(stringResource(R.string.history_valves_empty), modifier = Modifier.testTag(ServerHistoryTags.VALVES_EMPTY))
        } else {
            HintText(stringResource(R.string.history_valves_hint))
            report.valves.forEach { valve -> ValveChart(valve, report, zone) }
        }
    }
}

@Composable
private fun ValveChart(valve: ValveHistoryDto, report: ValveHistoryReportDto, zone: ZoneId) {
    Column(modifier = Modifier.testTag(ServerHistoryTags.valve(valve.address)), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        Text(valve.name, style = MaterialTheme.typography.titleSmall)
        val average = valve.averagePercent
        if (average == null) {
            HintText(stringResource(R.string.history_valve_no_data))
        } else {
            HintText(stringResource(R.string.history_valve_summary, average.roundToInt(), valve.maxPercent ?: 0, valve.samples))
            BarChart(
                values = valve.bucketAveragePercent.map { it?.roundToLong() ?: 0L },
                description = stringResource(R.string.statistics_chart_description, valve.name),
                startLabel = bucketLabel(report.bucketStarts.firstOrNull(), report.resolution, zone),
                endLabel = bucketLabel(report.bucketStarts.lastOrNull(), report.resolution, zone),
                maxValue = FULL_PERCENT,
                labels = report.bucketStarts.map { bucketLabel(it, report.resolution, zone) },
                valueText = { stringResource(R.string.chart_percent, it.toInt()) },
            )
        }
    }
}

@Composable
private fun SensorHistoryCard(report: SensorHistoryReportDto, zone: ZoneId) {
    HistoryCard(stringResource(R.string.history_sensors_title)) {
        report.sensors.forEach { sensor ->
            Column(modifier = Modifier.testTag("history_sensor_${sensor.address}"), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                Text(sensor.name, style = MaterialTheme.typography.titleSmall)
                val labels = report.bucketStarts.map { bucketLabel(it, report.resolution, zone) }
                if (sensor.kind == SensorKind.CONTACT) {
                    HintText(
                        stringResource(R.string.history_sensor_open_summary, sensor.openings, formatDuration(sensor.bucketOpenMillis.sum())),
                    )
                    BarChart(
                        values = sensor.bucketOpenMillis,
                        description = stringResource(R.string.statistics_chart_description, sensor.name),
                        startLabel = labels.firstOrNull().orEmpty(),
                        endLabel = labels.lastOrNull().orEmpty(),
                        labels = labels,
                        valueText = { formatDuration(it) },
                    )
                } else {
                    val colors = temperatureColors()
                    ClimateSeries(sensor.name, sensor.bucketTemperature, R.string.history_sensor_temperature, R.string.chart_celsius, labels) {
                        colors.of(it)
                    }
                    ClimateSeries(sensor.name, sensor.bucketHumidity, R.string.history_sensor_humidity, R.string.chart_humidity, labels)
                }
            }
        }
    }
}

@Composable
private fun ClimateSeries(
    name: String,
    values: List<Double?>,
    summaryRes: Int,
    valueRes: Int,
    labels: List<String>,
    colorOf: ((Double) -> Color)? = null,
) {
    val known = values.filterNotNull()
    if (known.isEmpty()) {
        HintText(stringResource(R.string.history_valve_no_data))
        return
    }
    val summary = stringResource(summaryRes, known.min(), known.average(), known.max())
    HintText(summary)
    LineChart(
        values = values,
        labels = labels,
        description = stringResource(R.string.statistics_chart_description, name) + " " + summary,
        valueText = { stringResource(valueRes, it) },
        colorOf = colorOf,
    )
}

fun rangeLabel(range: StatisticsRange): Int = when (range) {
    StatisticsRange.DAY -> R.string.statistics_range_day
    StatisticsRange.WEEK -> R.string.statistics_range_week
    StatisticsRange.MONTH -> R.string.statistics_range_month
}

fun bucketLabel(start: Long?, resolution: HistoryResolution, zone: ZoneId): String {
    if (start == null) return ""
    val formatter = if (resolution == HistoryResolution.HOUR) {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    } else {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
    }
    return formatter.format(Instant.ofEpochMilli(start).atZone(zone))
}

private const val FULL_PERCENT = 100L
