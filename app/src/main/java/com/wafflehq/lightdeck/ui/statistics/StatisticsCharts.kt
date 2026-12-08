package com.wafflehq.lightdeck.ui.statistics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wafflehq.lightdeck.domain.history.LevelBucket
import com.wafflehq.lightdeck.domain.history.LightStatistics
import com.wafflehq.lib.uicore.theme.AppSpacing

private const val MIN_ALPHA = 0.3f

@Composable
fun TimelineBar(
    light: LightStatistics,
    from: Long,
    to: Long,
    description: String,
    modifier: Modifier = Modifier,
) {
    val on = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .semantics { contentDescription = description },
    ) {
        drawRoundRect(track, size = size, cornerRadius = CornerRadius(8.dp.toPx()))
        val span = (to - from).coerceAtLeast(1).toFloat()
        light.segments.filter { it.level > 0 }.forEach { segment ->
            val left = (segment.start - from) / span * size.width
            val width = (segment.duration / span * size.width).coerceAtLeast(1.dp.toPx())
            drawRect(levelColor(on, segment.level), Offset(left, 0f), Size(width, size.height))
        }
    }
}

private fun levelColor(base: Color, level: Int): Color = base.copy(alpha = MIN_ALPHA + (1f - MIN_ALPHA) * level / 100f)

@Composable
fun bucketColor(bucket: LevelBucket): Color {
    val primary = MaterialTheme.colorScheme.primary
    return when (bucket) {
        LevelBucket.OFF -> MaterialTheme.colorScheme.surfaceVariant
        LevelBucket.DIM -> levelColor(primary, 12)
        LevelBucket.SOFT -> levelColor(primary, 38)
        LevelBucket.BRIGHT -> levelColor(primary, 63)
        LevelBucket.FULL -> levelColor(primary, 100)
    }
}

@Composable
fun BucketBar(buckets: Map<LevelBucket, Long>, description: String, modifier: Modifier = Modifier) {
    val colors = LevelBucket.entries.associateWith { bucketColor(it) }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(20.dp)
            .semantics { contentDescription = description },
    ) {
        val total = buckets.values.sum().coerceAtLeast(1).toFloat()
        var x = 0f
        LevelBucket.entries.forEach { bucket ->
            val width = (buckets[bucket] ?: 0L) / total * size.width
            if (width > 0f) drawRect(colors.getValue(bucket), Offset(x, 0f), Size(width, size.height))
            x += width
        }
    }
}

@Composable
fun BucketLegend(modifier: Modifier = Modifier, label: @Composable (LevelBucket) -> String) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
        LevelBucket.entries.forEach { bucket ->
            Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                val color = bucketColor(bucket)
                Canvas(modifier = Modifier.size(12.dp)) { drawRect(color) }
                Text(label(bucket), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun BarChart(
    values: List<Long>,
    description: String,
    startLabel: String,
    endLabel: String,
    modifier: Modifier = Modifier,
    maxValue: Long? = null,
) {
    val bar = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .semantics { contentDescription = description },
        ) {
            val max = (maxValue ?: values.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()
            val slot = size.width / values.size.coerceAtLeast(1)
            val gap = slot * 0.2f
            values.forEachIndexed { index, value ->
                val barHeight = value.coerceAtMost(max.toLong()) / max * size.height
                drawRect(track, Offset(index * slot + gap / 2, size.height - 2.dp.toPx()), Size(slot - gap, 2.dp.toPx()))
                if (barHeight > 0f) drawRect(bar, Offset(index * slot + gap / 2, size.height - barHeight), Size(slot - gap, barHeight))
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(startLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(endLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ShareBar(fraction: Float, description: String, modifier: Modifier = Modifier) {
    val bar = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(12.dp)
            .semantics { contentDescription = description },
    ) {
        drawRoundRect(track, size = size, cornerRadius = CornerRadius(6.dp.toPx()))
        drawRoundRect(bar, size = Size(size.width * fraction.coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(6.dp.toPx()))
    }
}
