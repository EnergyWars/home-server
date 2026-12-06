package com.wafflehq.lightdeck.ui.lights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.light.LightColorMath
import com.wafflehq.lightdeck.domain.light.LightOptions
import com.wafflehq.lightdeck.domain.light.LightTarget
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.PowerUpDto
import com.wafflehq.lightdeck.ui.components.ChoiceField
import com.wafflehq.lightdeck.ui.components.ColorSwatches
import com.wafflehq.lightdeck.ui.components.CommitSlider
import com.wafflehq.lightdeck.ui.components.NumberField
import com.wafflehq.lightdeck.ui.components.SwitchLine
import com.wafflehq.lightdeck.ui.components.resolve
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.components.AppDialog
import com.wafflehq.lib.uicore.components.AppFilterChip
import com.wafflehq.lib.uicore.theme.AppSpacing

object LightControlTags {
    const val DIALOG = "light_control"
    const val POWER = "light_control_power"
    const val BRIGHTNESS = "light_control_brightness"
    const val TEMPERATURE = "light_control_temperature"
    const val EFFECT = "light_control_effect"
    const val TIMED = "light_control_timed"
    const val TIMED_MINUTES = "light_control_timed_minutes"
    const val TIMED_START = "light_control_timed_start"
    const val ALERT = "light_control_alert"
    const val SIGNAL = "light_control_signal"
    const val SIGNAL_START = "light_control_signal_start"
    const val POWER_UP = "light_control_power_up"
    const val DYNAMICS = "light_control_dynamics"
    const val CLOSE = "light_control_close"
    fun gradient(index: Int) = "light_control_gradient_$index"
}

private const val MILLIS_PER_SECOND = 1_000L
private const val MILLIS_PER_MINUTE = 60_000L
private const val MAX_GRADIENT_POINTS = 5

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LightControlDialog(target: LightTarget, onSend: (LightCommandDto) -> Unit, onDismiss: () -> Unit) {
    val caps = target.capabilities
    AppDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(LightControlTags.DIALOG),
        title = { Text(target.name.resolve()) },
        confirmButton = {
            AppButton(
                text = stringResource(R.string.label_close),
                role = AppButtonRole.Primary,
                variant = AppButtonVariant.Text,
                onClick = onDismiss,
                modifier = Modifier.testTag(LightControlTags.CLOSE),
            )
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
            ) {
                SwitchLine(stringResource(R.string.light_power), target.on, { onSend(LightCommandDto(on = it)) }, tag = LightControlTags.POWER)
                if (caps.dimming) {
                    Label(stringResource(R.string.light_brightness))
                    CommitSlider(
                        value = target.brightness?.toFloat() ?: 100f,
                        range = 1f..100f,
                        onCommit = { onSend(LightCommandDto(on = true, brightness = it.toDouble())) },
                        modifier = Modifier.testTag(LightControlTags.BRIGHTNESS),
                    )
                }
                if (caps.colorTemperature) {
                    val range = LightTarget.mirekRange(caps)
                    Label(stringResource(R.string.light_temperature, LightColorMath.mirekToKelvin(target.mirek ?: LightColorMath.DEFAULT_MIREK)))
                    CommitSlider(
                        value = (target.mirek ?: LightColorMath.DEFAULT_MIREK).toFloat(),
                        range = range.first.toFloat()..range.last.toFloat(),
                        onCommit = { onSend(LightCommandDto(on = true, mirek = it.toInt())) },
                        modifier = Modifier.testTag(LightControlTags.TEMPERATURE),
                    )
                }
                if (caps.color) {
                    Label(stringResource(R.string.light_color))
                    val labels = LightOptions.swatchHues.map { stringResource(R.string.light_color_hue, it.toInt()) }
                    ColorSwatches(
                        colors = LightOptions.swatchHues.map { LightColorMath.hueToRgb(it) },
                        labels = labels,
                        onPick = { onSend(LightCommandDto(on = true, xy = LightColorMath.hueToXy(LightOptions.swatchHues[it]))) },
                    )
                }
                val gradientPoints = caps.gradientPointsMax
                if (gradientPoints != null && gradientPoints >= 2) {
                    Label(stringResource(R.string.light_gradient))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                        LightOptions.gradientPalettes.forEachIndexed { index, palette ->
                            AppFilterChip(
                                selected = false,
                                onClick = {
                                    onSend(LightCommandDto(on = true, gradient = palette.points(gradientPoints.coerceAtMost(MAX_GRADIENT_POINTS))))
                                },
                                label = { Text(stringResource(palette.nameRes)) },
                                modifier = Modifier.testTag(LightControlTags.gradient(index)),
                            )
                        }
                    }
                }
                if (caps.effects.isNotEmpty()) {
                    ChoiceField(
                        label = stringResource(R.string.light_effect),
                        options = caps.effects,
                        selected = target.effect ?: LightOptions.NO_EFFECT,
                        optionLabel = LightOptions::effectLabel,
                        onSelect = { onSend(LightCommandDto(on = true, effect = it)) },
                        tag = LightControlTags.EFFECT,
                    )
                }
                if (caps.dynamics) {
                    Label(stringResource(R.string.light_dynamics))
                    CommitSlider(
                        value = 0.5f,
                        range = 0f..1f,
                        onCommit = { onSend(LightCommandDto(dynamicsSpeed = it.toDouble())) },
                        modifier = Modifier.testTag(LightControlTags.DYNAMICS),
                    )
                }
                val timedEffects = caps.timedEffects.filter { it != LightOptions.NO_EFFECT }
                if (timedEffects.isNotEmpty()) TimedEffectControls(timedEffects, onSend)
                if (LightOptions.ALERT_BREATHE in caps.alerts) {
                    AppButton(
                        text = stringResource(R.string.light_alert),
                        role = AppButtonRole.Secondary,
                        variant = AppButtonVariant.Tonal,
                        onClick = { onSend(LightCommandDto(alert = LightOptions.ALERT_BREATHE)) },
                        modifier = Modifier.fillMaxWidth().testTag(LightControlTags.ALERT),
                    )
                }
                val signals = caps.signals.filter { it != LightOptions.NO_SIGNAL }
                if (signals.isNotEmpty()) SignalControls(signals, onSend)
                if (caps.powerUp) {
                    ChoiceField(
                        label = stringResource(R.string.light_power_up),
                        options = LightOptions.powerUpPresets,
                        selected = target.powerUpPreset,
                        optionLabel = LightOptions::powerUpLabel,
                        onSelect = { onSend(LightCommandDto(powerUp = PowerUpDto(preset = it))) },
                        tag = LightControlTags.POWER_UP,
                    )
                }
            }
        },
    )
}

@Composable
private fun TimedEffectControls(effects: List<String>, onSend: (LightCommandDto) -> Unit) {
    var effect by remember { mutableStateOf(effects.first()) }
    var minutes by remember { mutableStateOf<Double?>(LightOptions.DEFAULT_TIMED_MINUTES.toDouble()) }
    ChoiceField(
        label = stringResource(R.string.light_timed_effect),
        options = effects,
        selected = effect,
        optionLabel = LightOptions::effectLabel,
        onSelect = { effect = it },
        tag = LightControlTags.TIMED,
    )
    NumberField(stringResource(R.string.light_timed_minutes), minutes, { minutes = it }, decimal = false, tag = LightControlTags.TIMED_MINUTES)
    AppButton(
        text = stringResource(R.string.light_timed_start),
        role = AppButtonRole.Secondary,
        variant = AppButtonVariant.Tonal,
        enabled = (minutes ?: 0.0) > 0,
        onClick = {
            onSend(LightCommandDto(timedEffect = effect, timedEffectDurationMs = ((minutes ?: 0.0) * MILLIS_PER_MINUTE).toLong()))
        },
        modifier = Modifier.fillMaxWidth().testTag(LightControlTags.TIMED_START),
    )
}

@Composable
private fun SignalControls(signals: List<String>, onSend: (LightCommandDto) -> Unit) {
    var signal by remember { mutableStateOf(signals.first()) }
    ChoiceField(
        label = stringResource(R.string.light_signal),
        options = signals,
        selected = signal,
        optionLabel = LightOptions::signalLabel,
        onSelect = { signal = it },
        tag = LightControlTags.SIGNAL,
    )
    AppButton(
        text = stringResource(R.string.light_signal_start),
        role = AppButtonRole.Secondary,
        variant = AppButtonVariant.Tonal,
        onClick = { onSend(LightCommandDto(signal = signal, signalDurationMs = LightOptions.DEFAULT_SIGNAL_SECONDS * MILLIS_PER_SECOND)) },
        modifier = Modifier.fillMaxWidth().testTag(LightControlTags.SIGNAL_START),
    )
}

@Composable
private fun Label(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelLarge)
}

