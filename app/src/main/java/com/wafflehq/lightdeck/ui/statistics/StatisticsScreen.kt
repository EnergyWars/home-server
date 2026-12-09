package com.wafflehq.lightdeck.ui.statistics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.history.ChangeSource
import com.wafflehq.lightdeck.domain.history.LevelBucket
import com.wafflehq.lightdeck.domain.history.LightEvent
import com.wafflehq.lightdeck.domain.history.LightSession
import com.wafflehq.lightdeck.domain.history.LightStatistics
import com.wafflehq.lightdeck.domain.history.Statistics
import com.wafflehq.lightdeck.ui.components.AppHeaderScaffold
import com.wafflehq.lightdeck.ui.components.HeaderItem
import com.wafflehq.lightdeck.ui.components.LoadingContent
import com.wafflehq.lightdeck.ui.components.SectionLabel
import com.wafflehq.lightdeck.ui.navigation.BackHistoryEffect
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.components.AppEmptyState
import com.wafflehq.lib.uicore.theme.AppSpacing
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

const val STATISTICS_LIST_TAG = "statistics_list"
const val STATISTICS_RANGE_TAG = "statistics_range_"
const val STATISTICS_EMPTY_TAG = "statistics_empty"

@Composable
fun StatisticsRoute(
    onOpenMenu: () -> Unit,
    onNavigateHome: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: StatisticsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    StatisticsScreen(state, viewModel::selectRange, onOpenMenu, onNavigateHome, onOpenSettings)
}

@Composable
fun StatisticsScreen(
    state: StatisticsUiState,
    onSelectRange: (StatisticsRange) -> Unit,
    onOpenMenu: () -> Unit,
    onNavigateHome: () -> Unit,
    onOpenSettings: () -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    BackHistoryEffect(state.range != StatisticsRange.DAY) { onSelectRange(StatisticsRange.DAY) }
    AppHeaderScaffold(
        title = stringResource(R.string.statistics_title),
        activeItem = HeaderItem.None,
        onOpenMenu = onOpenMenu,
        onNavigateHome = onNavigateHome,
        onOpenSettings = onOpenSettings,
    ) { padding ->
        val statistics = state.statistics
        if (statistics == null) {
            LoadingContent(Modifier.padding(padding))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag(STATISTICS_LIST_TAG),
                contentPadding = PaddingValues(
                    start = AppSpacing.lg,
                    end = AppSpacing.lg,
                    top = padding.calculateTopPadding() + AppSpacing.md,
                    bottom = padding.calculateBottomPadding() + AppSpacing.xl,
                ),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.lg),
            ) {
                item(key = "ranges") { RangeSelector(state.range, onSelectRange) }
                if (statistics.isEmpty) {
                    item(key = "empty") {
                        AppEmptyState(text = stringResource(R.string.statistics_empty), modifier = Modifier.testTag(STATISTICS_EMPTY_TAG))
                    }
                } else {
                    item(key = "summary") { SummaryCard(statistics) }
                    item(key = "timeline") { TimelineCard(statistics, state.range, zone) }
                    item(key = "sources") { SourcesCard(statistics) }
                    item(key = "usage") { UsageCard(statistics, state.range, zone) }
                    items(statistics.lights, key = { it.lightId }) { light -> LightCard(light, zone) }
                    item(key = "recent") { RecentCard(statistics, zone) }
                }
            }
        }
    }
}

@Composable
private fun RangeSelector(selected: StatisticsRange, onSelect: (StatisticsRange) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), modifier = Modifier.fillMaxWidth()) {
        StatisticsRange.entries.forEach { range ->
            FilterChip(
                selected = range == selected,
                onClick = { onSelect(range) },
                label = {
                    Text(
                        stringResource(
                            when (range) {
                                StatisticsRange.DAY -> R.string.statistics_range_day
                                StatisticsRange.WEEK -> R.string.statistics_range_week
                                StatisticsRange.MONTH -> R.string.statistics_range_month
                            },
                        ),
                    )
                },
                modifier = Modifier.testTag(STATISTICS_RANGE_TAG + range.name),
            )
        }
    }
}

@Composable
private fun StatCard(title: String, content: @Composable () -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
            Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold))
            content()
        }
    }
}

@Composable
private fun SummaryCard(statistics: Statistics) {
    StatCard(stringResource(R.string.statistics_summary)) {
        LabeledValue(stringResource(R.string.statistics_total_on), formatDuration(statistics.totalOnMillis))
        LabeledValue(stringResource(R.string.statistics_switch_ons), statistics.lights.sumOf { it.switchOnCount }.toString())
    }
}

@Composable
private fun LabeledValue(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
    }
}

@Composable
private fun TimelineCard(statistics: Statistics, range: StatisticsRange, zone: ZoneId) {
    StatCard(stringResource(R.string.statistics_timeline)) {
        Text(
            stringResource(R.string.statistics_timeline_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        statistics.lights.forEach { light ->
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                Text(light.name, style = MaterialTheme.typography.titleSmall)
                TimelineBar(
                    light = light,
                    from = statistics.from,
                    to = statistics.to,
                    description = stringResource(R.string.statistics_chart_description, light.name) + " " + onTimeText(light),
                    readout = { time, level ->
                        stringResource(
                            R.string.chart_readout,
                            dateTimeLabel(time, zone),
                            level?.let { stringResource(R.string.chart_percent, it) } ?: stringResource(R.string.chart_no_value),
                        )
                    },
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val style = MaterialTheme.typography.labelSmall
            Text(axisLabel(statistics.from, range, zone), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(axisLabel(statistics.to, range, zone), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun UsageCard(statistics: Statistics, range: StatisticsRange, zone: ZoneId) {
    if (range == StatisticsRange.DAY) {
        val hourly = statistics.hourlyOnMillis
        StatCard(stringResource(R.string.statistics_hourly_title)) {
            BarChart(
                values = hourly,
                description = stringResource(R.string.statistics_chart_description, stringResource(R.string.statistics_hourly_title)),
                startLabel = hourLabel(0),
                endLabel = hourLabel(HOURS_END),
                labels = hourly.indices.map { hourLabel(it) },
                valueText = { formatDuration(it) },
            )
        }
    } else {
        StatCard(stringResource(R.string.statistics_daily_title)) {
            BarChart(
                values = statistics.daily.map { it.onMillis },
                description = stringResource(R.string.statistics_chart_description, stringResource(R.string.statistics_daily_title)),
                startLabel = statistics.daily.firstOrNull()?.let { dayLabel(it.dayStart, zone) }.orEmpty(),
                endLabel = statistics.daily.lastOrNull()?.let { dayLabel(it.dayStart, zone) }.orEmpty(),
                labels = statistics.daily.map { dayLabel(it.dayStart, zone) },
                valueText = { formatDuration(it) },
            )
        }
    }
}

@Composable
private fun LightCard(light: LightStatistics, zone: ZoneId) {
    StatCard(light.name) {
        Text(onTimeText(light), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Text(
            stringResource(R.string.statistics_off_time, formatDuration(light.offMillis)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        light.averageLevel?.let { average ->
            Text(
                stringResource(R.string.statistics_average, average.toInt()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            stringResource(R.string.statistics_switch_count, light.switchOnCount),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SectionLabel(stringResource(R.string.statistics_brightness_title))
        BucketBar(
            buckets = light.bucketMillis,
            description = stringResource(R.string.statistics_chart_description, stringResource(R.string.statistics_brightness_title)),
            readout = { bucket, millis -> stringResource(R.string.chart_readout, bucketLabel(bucket), formatDuration(millis)) },
        )
        BucketLegend { bucketLabel(it) }
        if (light.sessions.isNotEmpty()) {
            SectionLabel(stringResource(R.string.statistics_sessions_title))
            light.sessions.take(SESSION_LIMIT).forEach { SessionRow(it, zone) }
        }
    }
}

@Composable
private fun SessionRow(session: LightSession, zone: ZoneId) {
    val start = dateTimeLabel(session.start, zone)
    val duration = formatDuration(session.durationMillis)
    Column {
        Text(
            if (session.end == null) stringResource(R.string.statistics_session_ongoing, start)
            else stringResource(R.string.statistics_session_range, start, timeLabel(session.end, zone)),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            if (session.turnedOffBy == null) {
                stringResource(R.string.statistics_session_detail_ongoing, duration, sourceLabel(session.turnedOnBy))
            } else {
                stringResource(R.string.statistics_session_detail, duration, sourceLabel(session.turnedOnBy), sourceLabel(session.turnedOffBy))
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SourcesCard(statistics: Statistics) {
    val counts = statistics.switchOnBySource
    StatCard(stringResource(R.string.statistics_sources_title)) {
        val max = (counts.values.maxOrNull() ?: 0).coerceAtLeast(1)
        ChangeSource.entries.filter { (counts[it] ?: 0) > 0 }.forEach { source ->
            val count = counts.getValue(source)
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                LabeledValue(sourceLabel(source), count.toString())
                ShareBar(fraction = count.toFloat() / max, description = sourceLabel(source))
            }
        }
        Text(
            stringResource(R.string.statistics_sources_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RecentCard(statistics: Statistics, zone: ZoneId) {
    StatCard(stringResource(R.string.statistics_recent_title)) {
        statistics.recentChanges.forEach { event ->
            Column {
                Text(eventText(event), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(R.string.statistics_event_detail, dateTimeLabel(event.timestamp, zone), sourceLabel(event.source)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun eventText(event: LightEvent): String =
    if (event.isOn) stringResource(R.string.statistics_event_on, event.lightName, event.level)
    else stringResource(R.string.statistics_event_off, event.lightName)

@Composable
private fun onTimeText(light: LightStatistics): String =
    stringResource(R.string.statistics_on_time, formatDuration(light.onMillis), (light.onShare * PERCENT).toInt())

@Composable
fun formatDuration(millis: Long): String {
    val minutes = millis / MILLIS_PER_MINUTE
    return when {
        minutes >= MINUTES_PER_HOUR -> stringResource(R.string.duration_hours_minutes, minutes / MINUTES_PER_HOUR, minutes % MINUTES_PER_HOUR)
        minutes > 0 -> stringResource(R.string.duration_minutes, minutes)
        else -> stringResource(R.string.duration_none)
    }
}

@Composable
private fun bucketLabel(bucket: LevelBucket): String = stringResource(
    when (bucket) {
        LevelBucket.OFF -> R.string.bucket_off
        LevelBucket.DIM -> R.string.bucket_dim
        LevelBucket.SOFT -> R.string.bucket_soft
        LevelBucket.BRIGHT -> R.string.bucket_bright
        LevelBucket.FULL -> R.string.bucket_full
    },
)

@Composable
fun sourceLabel(source: ChangeSource): String = stringResource(
    when (source) {
        ChangeSource.APP -> R.string.source_app
        ChangeSource.WIDGET -> R.string.source_widget
        ChangeSource.SWITCH -> R.string.source_switch
        ChangeSource.MOTION -> R.string.source_motion
        ChangeSource.EXTERNAL -> R.string.source_external
        ChangeSource.UNKNOWN -> R.string.source_unknown
    },
)

private fun axisLabel(millis: Long, range: StatisticsRange, zone: ZoneId): String =
    if (range == StatisticsRange.DAY) timeLabel(millis, zone) else dayLabel(millis, zone)

private fun hourLabel(hour: Int): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(java.time.LocalTime.of(hour, 0))

private fun timeLabel(millis: Long, zone: ZoneId): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(Instant.ofEpochMilli(millis).atZone(zone))

private fun dayLabel(millis: Long, zone: ZoneId): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).format(Instant.ofEpochMilli(millis).atZone(zone))

private fun dateTimeLabel(millis: Long, zone: ZoneId): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).format(Instant.ofEpochMilli(millis).atZone(zone))

private const val SESSION_LIMIT = 30
private const val PERCENT = 100
private const val MILLIS_PER_MINUTE = 60_000L
private const val MINUTES_PER_HOUR = 60L
private const val HOURS_END = 23
