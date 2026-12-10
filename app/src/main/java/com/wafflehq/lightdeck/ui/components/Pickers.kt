package com.wafflehq.lightdeck.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.light.RgbColor
import com.wafflehq.lightdeck.domain.routine.RefOption
import com.wafflehq.homeserver.shared.routine.Weekday
import com.wafflehq.lib.uicore.components.AppColorDot
import com.wafflehq.lib.uicore.components.AppSwitch
import com.wafflehq.lib.uicore.components.AppTextField
import com.wafflehq.lib.uicore.components.AppWeekdayChipRow
import com.wafflehq.lib.uicore.menu.AppDropdownField
import com.wafflehq.lib.uicore.menu.AppDropdownMenuItem
import com.wafflehq.lib.uicore.theme.AppSpacing
import java.time.DayOfWeek

@Composable
fun <T> ChoiceField(
    label: String,
    options: List<T>,
    selected: T?,
    optionLabel: (T) -> UiText,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    tag: String? = null,
) {
    val labels = options.map { optionLabel(it).resolve() }
    val index = options.indexOf(selected)
    AppDropdownField(
        value = labels.getOrElse(index) { "" },
        label = { Text(label) },
        modifier = modifier.fillMaxWidth().let { if (tag != null) it.testTag(tag) else it },
    ) { dismiss ->
        options.forEachIndexed { position, option ->
            AppDropdownMenuItem(
                text = { Text(labels[position]) },
                selected = position == index,
                onClick = {
                    onSelect(option)
                    dismiss()
                },
            )
        }
    }
}

@Composable
fun RefChoiceField(
    label: String,
    options: List<RefOption>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    tag: String? = null,
) {
    ChoiceField(
        label = label,
        options = options,
        selected = options.firstOrNull { it.id.equals(selectedId, ignoreCase = true) },
        optionLabel = { it.label },
        onSelect = { onSelect(it.id) },
        modifier = modifier,
        tag = tag,
    )
}

@Composable
fun NumberField(
    label: String,
    value: Number?,
    onValue: (Double?) -> Unit,
    modifier: Modifier = Modifier,
    decimal: Boolean = true,
    tag: String? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val format = { number: Number? -> number?.let { if (decimal) it.toString() else it.toLong().toString() }.orEmpty() }
    var text by remember { mutableStateOf(format(value)) }
    LaunchedEffect(value) {
        if (parseNumber(text) != value?.toDouble()) text = format(value)
    }
    AppTextField(
        value = text,
        onValueChange = { input ->
            text = input
            onValue(parseNumber(input))
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        trailingIcon = trailingIcon,
        modifier = modifier.fillMaxWidth().let { if (tag != null) it.testTag(tag) else it },
    )
}

internal fun parseNumber(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

@Composable
fun TextInput(label: String, value: String, onValue: (String) -> Unit, modifier: Modifier = Modifier, tag: String? = null) {
    AppTextField(
        value = value,
        onValueChange = onValue,
        label = { Text(label) },
        singleLine = true,
        modifier = modifier.fillMaxWidth().let { if (tag != null) it.testTag(tag) else it },
    )
}

@Composable
fun SwitchLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, tag: String? = null) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        AppSwitch(checked = checked, onCheckedChange = onChange, modifier = if (tag != null) Modifier.testTag(tag) else Modifier)
    }
}

@Composable
fun WeekdayPicker(selected: Set<Weekday>, onChange: (Set<Weekday>) -> Unit, modifier: Modifier = Modifier) {
    AppWeekdayChipRow(
        selected = selected.map { DayOfWeek.of(it.ordinal + 1) }.toSet(),
        onToggle = { day ->
            val weekday = Weekday.fromIsoNumber(day.value)
            onChange(if (weekday in selected) selected - weekday else selected + weekday)
        },
        modifier = modifier,
    )
}

fun RgbColor.toComposeColor(): Color = Color(red, green, blue)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorSwatches(colors: List<RgbColor>, labels: List<String>, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        colors.forEachIndexed { index, color ->
            AppColorDot(
                color = color.toComposeColor(),
                borderColor = MaterialTheme.colorScheme.outline,
                onClick = { onPick(index) },
                onClickLabel = labels.getOrElse(index) { "" },
                modifier = Modifier.testTag("swatch_$index"),
            )
        }
    }
}

@Composable
fun LabeledColumn(content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) { content() }
}

@Composable
fun CommitSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    enabled: Boolean = true,
) {
    var current by remember(value) { mutableStateOf(value.coerceIn(range)) }
    com.wafflehq.lib.uicore.components.AppSlider(
        value = current,
        onValueChange = { current = it },
        onValueChangeFinished = { onCommit(current) },
        valueRange = range,
        steps = steps,
        enabled = enabled,
        modifier = modifier.fillMaxWidth(),
    )
}
