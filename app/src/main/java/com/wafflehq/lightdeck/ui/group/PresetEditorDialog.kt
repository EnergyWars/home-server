package com.wafflehq.lightdeck.ui.group

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.model.LightColor
import com.wafflehq.lightdeck.domain.model.Preset
import com.wafflehq.lightdeck.domain.preset.PresetNameError
import com.wafflehq.lightdeck.domain.preset.PresetValidator
import com.wafflehq.lightdeck.ui.components.BrightnessControl
import com.wafflehq.lightdeck.ui.components.ColorChoices
import com.wafflehq.lightdeck.ui.components.ColorChooser
import com.wafflehq.lightdeck.ui.components.ColorPalette
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.button.AppIconButton
import com.wafflehq.lib.uicore.components.AppDialog
import com.wafflehq.lib.uicore.components.AppPillSelector
import com.wafflehq.lib.uicore.components.AppTextField
import com.wafflehq.lib.uicore.theme.AppSpacing
import kotlin.math.roundToInt

enum class PresetColorMode(val labelRes: Int) {
    KEEP(R.string.preset_color_keep),
    WHITE(R.string.color_mode_white),
    COLOR(R.string.color_mode_color),
}

data class PresetEditorActions(
    val onSave: (Preset) -> Unit,
    val onDismiss: () -> Unit,
    val onDelete: (() -> Unit)? = null,
    val onMoveUp: (() -> Unit)? = null,
    val onMoveDown: (() -> Unit)? = null,
)

@Composable
fun PresetEditorDialog(
    initial: Preset,
    choices: ColorChoices,
    actions: PresetEditorActions,
) {
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var brightness by rememberSaveable { mutableFloatStateOf(initial.brightness.toFloat()) }
    var color by remember { mutableStateOf(initial.color) }
    var mode by rememberSaveable { mutableStateOf(modeOf(initial.color)) }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    val nameError = PresetValidator.validateName(name)
    val modes = buildList {
        add(PresetColorMode.KEEP)
        if (choices.mirekRange != null) add(PresetColorMode.WHITE)
        if (choices.supportsColor) add(PresetColorMode.COLOR)
    }

    AppDialog(
        onDismissRequest = actions.onDismiss,
        title = {
            Text(stringResource(if (initial.id == Preset.NEW_ID) R.string.preset_new_title else R.string.preset_edit_title))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
            ) {
                AppTextField(
                    value = name,
                    onValueChange = { name = it.take(PresetValidator.MAX_NAME_LENGTH + 1) },
                    label = { Text(stringResource(R.string.preset_name)) },
                    singleLine = true,
                    isError = showErrors && nameError != null,
                    supportingText = if (showErrors && nameError != null) {
                        { Text(stringResource(nameError.messageRes())) }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth().testTag(PRESET_NAME_TAG),
                )
                BrightnessControl(
                    brightness = brightness,
                    onBrightnessChange = { brightness = it },
                    testTag = PRESET_BRIGHTNESS_TAG,
                )
                if (modes.size > 1) {
                    AppPillSelector(
                        options = modes,
                        selected = mode,
                        onSelect = { selectedMode ->
                            mode = selectedMode
                            color = defaultColorFor(selectedMode, choices, color)
                        },
                        label = { stringResource(it.labelRes) },
                        testTag = { PRESET_MODE_TAG + it.name },
                    )
                }
                if (mode != PresetColorMode.KEEP) {
                    ColorChooser(
                        selected = color,
                        choices = if (mode == PresetColorMode.WHITE) {
                            choices.copy(supportsColor = false)
                        } else {
                            choices.copy(mirekRange = null)
                        },
                        onSelect = { color = it },
                    )
                }
                PresetOrderRow(actions)
            }
        },
        confirmButton = {
            AppButton(
                text = stringResource(R.string.action_save),
                role = AppButtonRole.Primary,
                onClick = {
                    if (nameError != null) {
                        showErrors = true
                    } else {
                        actions.onSave(
                            initial.copy(
                                name = name.trim(),
                                brightness = PresetValidator.clampBrightness(brightness.roundToInt()),
                                color = if (mode == PresetColorMode.KEEP) null else color,
                            )
                        )
                    }
                },
                modifier = Modifier.testTag(PRESET_SAVE_TAG),
            )
        },
        dismissButton = {
            AppButton(
                text = stringResource(R.string.action_cancel),
                role = AppButtonRole.Neutral,
                variant = AppButtonVariant.Text,
                onClick = actions.onDismiss,
            )
        },
    )
}

@Composable
private fun PresetOrderRow(actions: PresetEditorActions) {
    if (actions.onDelete == null && actions.onMoveUp == null && actions.onMoveDown == null) return
    Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        actions.onMoveUp?.let {
            AppIconButton(
                icon = Icons.Outlined.ArrowUpward,
                contentDescription = stringResource(R.string.action_move_up),
                role = AppButtonRole.Neutral,
                onClick = it,
            )
        }
        actions.onMoveDown?.let {
            AppIconButton(
                icon = Icons.Outlined.ArrowDownward,
                contentDescription = stringResource(R.string.action_move_down),
                role = AppButtonRole.Neutral,
                onClick = it,
            )
        }
        actions.onDelete?.let {
            AppIconButton(
                icon = Icons.Outlined.Delete,
                contentDescription = stringResource(R.string.action_delete),
                role = AppButtonRole.Error,
                onClick = it,
            )
        }
    }
}

private fun modeOf(color: LightColor?): PresetColorMode = when (color) {
    is LightColor.Temperature -> PresetColorMode.WHITE
    is LightColor.Xy -> PresetColorMode.COLOR
    null -> PresetColorMode.KEEP
}

internal fun defaultColorFor(mode: PresetColorMode, choices: ColorChoices, current: LightColor?): LightColor? =
    when (mode) {
        PresetColorMode.KEEP -> current
        PresetColorMode.WHITE -> current as? LightColor.Temperature
            ?: choices.mirekRange?.let { ColorPalette.temperatures(it).first() }
        PresetColorMode.COLOR -> current as? LightColor.Xy ?: ColorPalette.colors().first()
    }

fun PresetNameError.messageRes(): Int = when (this) {
    PresetNameError.EMPTY -> R.string.preset_error_empty
    PresetNameError.TOO_LONG -> R.string.preset_error_too_long
}

const val PRESET_NAME_TAG = "preset_name"
const val PRESET_BRIGHTNESS_TAG = "preset_brightness"
const val PRESET_SAVE_TAG = "preset_save"
const val PRESET_MODE_TAG = "preset_mode_"
