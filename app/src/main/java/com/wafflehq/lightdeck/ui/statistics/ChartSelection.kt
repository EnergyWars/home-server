package com.wafflehq.lightdeck.ui.statistics

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.wafflehq.lightdeck.R
import kotlin.math.roundToInt

const val CHART_READOUT_TAG = "chart_readout"

fun slotIndex(x: Float, width: Float, count: Int): Int? =
    if (count <= 0 || width <= 0f) null else (x / width * count).toInt().coerceIn(0, count - 1)

fun pointIndex(x: Float, width: Float, count: Int): Int? =
    if (count <= 0 || width <= 0f) null else (x / width * (count - 1)).roundToInt().coerceIn(0, count - 1)

fun Modifier.chartSelection(key: Any, onPosition: (x: Float, width: Float) -> Unit): Modifier = this
    .pointerInput(key) { detectTapGestures { onPosition(it.x, size.width.toFloat()) } }
    .pointerInput(key) { detectHorizontalDragGestures { change, _ -> onPosition(change.position.x, size.width.toFloat()) } }

@Composable
fun ChartReadout(text: String?) {
    Text(
        text = text ?: stringResource(R.string.chart_hint),
        style = if (text == null) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleSmall,
        color = if (text == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag(CHART_READOUT_TAG),
    )
}
