package com.wafflehq.lightdeck.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.outlined.Brightness5
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.model.LightCommand
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.components.AppCardRole
import com.wafflehq.lib.uicore.components.AppCardVariant
import com.wafflehq.lib.uicore.components.AppColorDot
import com.wafflehq.lib.uicore.components.AppSlider
import com.wafflehq.lib.uicore.theme.AppSpacing

object ControlDefaults {
    val BigButtonHeight = 64.dp
    val HugeButtonHeight = 76.dp
    val TileMinHeight = 76.dp
    val TileDotSize = 32.dp
}

@Composable
fun BigActionButton(
    text: String,
    icon: ImageVector,
    role: AppButtonRole,
    variant: AppButtonVariant,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = ControlDefaults.BigButtonHeight,
) {
    AppButton(
        text = text,
        role = role,
        variant = variant,
        onClick = onClick,
        enabled = enabled,
        leadingIcon = icon,
        iconSize = 26.dp,
        singleLine = true,
        textStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        contentPadding = PaddingValues(horizontal = AppSpacing.lg, vertical = AppSpacing.md),
        modifier = modifier.heightIn(min = height),
    )
}

@Composable
fun PowerToggleButton(
    isOn: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val stateText = stringResource(if (isOn) R.string.light_state_on else R.string.light_state_off)
    BigActionButton(
        text = stringResource(if (isOn) R.string.action_turn_off else R.string.action_turn_on),
        icon = if (isOn) Icons.Outlined.PowerSettingsNew else Icons.Outlined.Lightbulb,
        role = if (isOn) AppButtonRole.Primary else AppButtonRole.Neutral,
        variant = if (isOn) AppButtonVariant.Filled else AppButtonVariant.Tonal,
        onClick = { onToggle(!isOn) },
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .semantics { stateDescription = stateText },
    )
}

@Composable
fun BrightnessControl(
    brightness: Float,
    onBrightnessChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    label: String = stringResource(R.string.label_brightness),
    enabled: Boolean = true,
    testTag: String = BRIGHTNESS_TAG,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Outlined.Brightness5,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.size(AppSpacing.sm))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = brightnessLabel(brightness),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        AppSlider(
            value = brightness.coerceIn(LightCommand.MIN_BRIGHTNESS, LightCommand.MAX_BRIGHTNESS),
            onValueChange = onBrightnessChange,
            valueRange = LightCommand.MIN_BRIGHTNESS..LightCommand.MAX_BRIGHTNESS,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag(testTag)
                .semantics { contentDescription = label },
        )
    }
}

@Composable
fun ColorTile(
    title: String,
    subtitle: String?,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    AppCard(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.heightIn(min = ControlDefaults.TileMinHeight).widthIn(min = 120.dp),
        variant = if (selected) AppCardVariant.Filled else AppCardVariant.Outlined,
        role = if (selected) AppCardRole.Primary else AppCardRole.Neutral,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(AppSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.md),
        ) {
            AppColorDot(
                color = color,
                size = ControlDefaults.TileDotSize,
                borderColor = MaterialTheme.colorScheme.outline,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun <T> TileGrid(
    items: List<T>,
    modifier: Modifier = Modifier,
    columns: Int = 2,
    tile: @Composable (T, Modifier) -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        items.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), modifier = Modifier.fillMaxWidth()) {
                row.forEach { item -> tile(item, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier,
    )
}

const val BRIGHTNESS_TAG = "brightness_slider"

@Composable
fun CollapsibleLightCard(
    title: String,
    summary: String,
    isOn: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    toggleTag: String = "",
    content: @Composable ColumnScope.() -> Unit,
) {
    val stateText = stringResource(if (isOn) R.string.light_state_on else R.string.light_state_off)
    val toggleLabel = stringResource(R.string.cd_toggle_light, title)
    AppCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = ControlDefaults.BigButtonHeight)
                        .clickable(onClickLabel = stringResource(if (expanded) R.string.home_collapse else R.string.home_expand)) {
                            onExpandedChange(!expanded)
                        }
                        .testTag(toggleTag + "_expand"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.md),
                ) {
                    Icon(
                        imageVector = if (isOn) Icons.Filled.Lightbulb else Icons.Outlined.Lightbulb,
                        contentDescription = null,
                        tint = if (isOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(36.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (isOn) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = if (isOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = isOn,
                    onCheckedChange = onToggle,
                    modifier = Modifier
                        .testTag(toggleTag)
                        .semantics {
                            contentDescription = toggleLabel
                            stateDescription = stateText
                        },
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.md), content = content)
            }
        }
    }
}
