package com.wafflehq.lightdeck.ui.group

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.model.Light
import com.wafflehq.lightdeck.domain.model.LightColor
import com.wafflehq.lightdeck.domain.model.LightEffect
import com.wafflehq.lightdeck.ui.components.ColorChoices
import com.wafflehq.lightdeck.ui.components.ColorChooser
import com.wafflehq.lightdeck.ui.components.SectionLabel
import com.wafflehq.lightdeck.ui.components.TileGrid
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.components.AppDialog
import com.wafflehq.lib.uicore.components.AppFilterChip
import com.wafflehq.lib.uicore.theme.AppSpacing

@Composable
fun LightControlDialog(
    light: Light,
    onColor: (LightColor) -> Unit,
    onEffect: (LightEffect) -> Unit,
    onDismiss: () -> Unit,
) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(light.name.ifBlank { stringResource(R.string.light_unnamed) }) },
        confirmButton = {
            AppButton(
                text = stringResource(R.string.label_close),
                role = AppButtonRole.Primary,
                variant = AppButtonVariant.Text,
                onClick = onDismiss,
                modifier = Modifier.testTag(LIGHT_DIALOG_CLOSE_TAG),
            )
        },
        text = { LightControlContent(light, onColor, onEffect) },
    )
}

@Composable
private fun LightControlContent(
    light: Light,
    onColor: (LightColor) -> Unit,
    onEffect: (LightEffect) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .testTag(LIGHT_DIALOG_TAG),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
    ) {
        ColorChooser(
            selected = light.color,
            choices = ColorChoices(light.capabilities.mirekRange, light.capabilities.supportsColor),
            onSelect = onColor,
        )
        val effects = light.capabilities.effects
        if (effects.isNotEmpty()) {
            SectionLabel(stringResource(R.string.label_effects))
            TileGrid(effects, columns = EFFECT_COLUMNS) { effect, modifier ->
                AppFilterChip(
                    selected = light.effect == effect,
                    onClick = { onEffect(effect) },
                    label = { Text(stringResource(effect.labelRes())) },
                    modifier = modifier.testTag(EFFECT_TAG + effect.name),
                )
            }
        }
    }
}

fun LightEffect.labelRes(): Int = when (this) {
    LightEffect.NONE -> R.string.effect_none
    LightEffect.CANDLE -> R.string.effect_candle
    LightEffect.FIRE -> R.string.effect_fire
    LightEffect.PRISM -> R.string.effect_prism
    LightEffect.SPARKLE -> R.string.effect_sparkle
    LightEffect.OPAL -> R.string.effect_opal
    LightEffect.GLISTEN -> R.string.effect_glisten
    LightEffect.UNDERWATER -> R.string.effect_underwater
    LightEffect.COSMOS -> R.string.effect_cosmos
    LightEffect.SUNBEAM -> R.string.effect_sunbeam
    LightEffect.ENCHANT -> R.string.effect_enchant
}

private const val EFFECT_COLUMNS = 3
const val LIGHT_DIALOG_TAG = "light_dialog"
const val LIGHT_DIALOG_CLOSE_TAG = "light_dialog_close"
const val EFFECT_TAG = "effect_"
