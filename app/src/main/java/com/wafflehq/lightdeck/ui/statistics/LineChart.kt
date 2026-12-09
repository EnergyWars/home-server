package com.wafflehq.lightdeck.ui.statistics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wafflehq.lightdeck.R
import com.wafflehq.lib.uicore.theme.AppSpacing

data class LineScale(val bottom: Double, val top: Double) {
    fun fraction(value: Double): Float = ((value - bottom) / (top - bottom)).toFloat()

    companion object {
        private const val PADDING_SHARE = 0.1
        private const val MIN_PADDING = 0.5

        fun of(values: List<Double?>): LineScale? {
            val known = values.filterNotNull()
            if (known.isEmpty()) return null
            val padding = maxOf((known.max() - known.min()) * PADDING_SHARE, MIN_PADDING)
            return LineScale(known.min() - padding, known.max() + padding)
        }
    }
}

@Composable
fun LineChart(
    values: List<Double?>,
    labels: List<String>,
    description: String,
    valueText: @Composable (Double) -> String,
    modifier: Modifier = Modifier,
    colorOf: ((Double) -> Color)? = null,
) {
    val scale = LineScale.of(values) ?: return
    var selected by remember(values) { mutableStateOf<Int?>(null) }
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.surfaceVariant
    val marker = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surface
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        ChartReadout(
            selected?.let { index ->
                val value = values.getOrNull(index)?.let { valueText(it) } ?: stringResource(R.string.chart_no_value)
                stringResource(R.string.chart_readout, labels.getOrElse(index) { "" }, value)
            },
        )
        Text(valueText(scale.top), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .semantics { contentDescription = description }
                .chartSelection(values) { x, width -> selected = pointIndex(x, width, values.size) },
        ) {
            val step = size.width / (values.size - 1).coerceAtLeast(1)
            fun point(index: Int, value: Double) =
                Offset(if (values.size == 1) size.width / 2 else index * step, size.height * (1f - scale.fraction(value)))
            listOf(0f, size.height / 2, size.height).forEach { y ->
                drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            values.forEachIndexed { index, value ->
                if (value == null) return@forEachIndexed
                val color = colorOf?.invoke(value) ?: line
                val next = values.getOrNull(index + 1)
                if (next != null) {
                    drawLine(color, point(index, value), point(index + 1, next), 3.dp.toPx(), StrokeCap.Round)
                } else if (values.getOrNull(index - 1) == null) {
                    drawCircle(color, 4.dp.toPx(), point(index, value))
                }
            }
            selected?.let { index ->
                val x = if (values.size == 1) size.width / 2 else index * step
                drawLine(marker, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                values.getOrNull(index)?.let { value ->
                    drawCircle(surface, 7.dp.toPx(), point(index, value))
                    drawCircle(colorOf?.invoke(value) ?: line, 5.dp.toPx(), point(index, value))
                }
            }
        }
        Text(valueText(scale.bottom), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(labels.firstOrNull().orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(labels.lastOrNull().orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
