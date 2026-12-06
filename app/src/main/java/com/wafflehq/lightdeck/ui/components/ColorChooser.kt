package com.wafflehq.lightdeck.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.color.LightColorMath
import com.wafflehq.lightdeck.domain.model.LightColor
import com.wafflehq.lib.uicore.components.AppColorDot
import com.wafflehq.lib.uicore.components.AppSlider
import com.wafflehq.lib.uicore.theme.AppSpacing
import kotlin.math.abs

object ColorPalette {
    val temperatureKelvins = listOf(2200, 2700, 3000, 4000, 5000, 6500)
    val hues = (0 until 360 step 30).map { it.toFloat() }

    fun temperatures(range: IntRange): List<LightColor.Temperature> =
        temperatureKelvins.map { LightColor.Temperature.fromKelvin(it) }
            .map { LightColor.Temperature(it.mirek.coerceIn(range.first, range.last)) }
            .distinct()

    fun colors(): List<LightColor.Xy> = hues.map { LightColorMath.rgbToXy(LightColorMath.hueToRgb(it)) }
}

data class ColorChoices(
    val mirekRange: IntRange?,
    val supportsColor: Boolean,
) {
    val isEmpty: Boolean get() = mirekRange == null && !supportsColor
}

@Composable
fun ColorChooser(
    selected: LightColor?,
    choices: ColorChoices,
    onSelect: (LightColor) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
        val range = choices.mirekRange
        if (range != null) {
            SectionLabel(stringResource(R.string.label_white_tones))
            SwatchRow(
                colors = ColorPalette.temperatures(range),
                selected = selected,
                labelFor = { stringResource(R.string.value_kelvin, (it as LightColor.Temperature).kelvin) },
                onSelect = onSelect,
                tagPrefix = TEMPERATURE_SWATCH_TAG,
            )
            TemperatureSlider(
                mirek = (selected as? LightColor.Temperature)?.mirek ?: LightColorMath.DEFAULT_MIREK,
                range = range,
                onChange = onSelect,
            )
        }
        if (choices.supportsColor) {
            SectionLabel(stringResource(R.string.label_colors))
            ColorPalette.colors().chunked(SWATCHES_PER_ROW).forEachIndexed { rowIndex, row ->
                SwatchRow(
                    colors = row,
                    selected = selected,
                    labelFor = { null },
                    onSelect = onSelect,
                    tagPrefix = COLOR_SWATCH_TAG,
                    indexOffset = rowIndex * SWATCHES_PER_ROW,
                )
            }
        }
    }
}

@Composable
private fun SwatchRow(
    colors: List<LightColor>,
    selected: LightColor?,
    labelFor: @Composable (LightColor) -> String?,
    onSelect: (LightColor) -> Unit,
    tagPrefix: String,
    indexOffset: Int = 0,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        colors.forEachIndexed { index, color ->
            val isSelected = color.isCloseTo(selected)
            val label = labelFor(color)
            val description = label ?: stringResource(R.string.cd_color_swatch, indexOffset + index + 1)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                AppColorDot(
                    color = color.previewColor(),
                    size = SWATCH_SIZE,
                    borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    borderWidth = if (isSelected) 3.dp else 1.dp,
                    onClick = { onSelect(color) },
                    onClickLabel = description,
                    modifier = Modifier
                        .testTag("$tagPrefix${indexOffset + index}")
                        .semantics { contentDescription = description },
                )
                if (label != null) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun TemperatureSlider(mirek: Int, range: IntRange, onChange: (LightColor) -> Unit) {
    val minKelvin = LightColor.Temperature.MIREK_FACTOR / range.last
    val maxKelvin = LightColor.Temperature.MIREK_FACTOR / range.first
    val kelvin = (LightColor.Temperature.MIREK_FACTOR / mirek).coerceIn(minKelvin, maxKelvin)
    val label = stringResource(R.string.label_color_temperature)
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.value_kelvin, kelvin),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            )
        }
        AppSlider(
            value = kelvin.toFloat(),
            onValueChange = { value ->
                val target = LightColor.Temperature.MIREK_FACTOR / value.toInt().coerceAtLeast(1)
                onChange(LightColor.Temperature(target.coerceIn(range.first, range.last)))
            },
            valueRange = minKelvin.toFloat()..maxKelvin.toFloat(),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag(TEMPERATURE_SLIDER_TAG)
                .semantics { contentDescription = label },
        )
    }
}

internal fun LightColor.isCloseTo(other: LightColor?): Boolean = when {
    this is LightColor.Temperature && other is LightColor.Temperature -> abs(mirek - other.mirek) <= MIREK_TOLERANCE
    this is LightColor.Xy && other is LightColor.Xy -> abs(x - other.x) < XY_TOLERANCE && abs(y - other.y) < XY_TOLERANCE
    else -> false
}

private val SWATCH_SIZE = 44.dp
private const val SWATCHES_PER_ROW = 6
private const val MIREK_TOLERANCE = 4
private const val XY_TOLERANCE = 0.01
const val TEMPERATURE_SWATCH_TAG = "temperature_swatch_"
const val COLOR_SWATCH_TAG = "color_swatch_"
const val TEMPERATURE_SLIDER_TAG = "temperature_slider"
