package com.wafflehq.lightdeck.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.button.AppIconButton
import com.wafflehq.lib.uicore.components.AppDialog
import com.wafflehq.lib.uicore.theme.AppSpacing
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.dashboard.DashboardCard
import com.wafflehq.lightdeck.domain.dashboard.DashboardItem
import com.wafflehq.lightdeck.domain.dashboard.DashboardLayout

object DashboardEditTags {
    const val DONE = "dashboard_edit_done"
    fun up(card: DashboardCard) = "dashboard_edit_up_${card.name}"
    fun down(card: DashboardCard) = "dashboard_edit_down_${card.name}"
    fun visible(card: DashboardCard) = "dashboard_edit_visible_${card.name}"
    fun item(key: String) = "dashboard_edit_item_$key"
}

@Composable
private fun optionLabel(option: DashboardOption): String = option.name ?: stringResource(
    if (option.key == DashboardItem.ALL_LIGHTS) R.string.dashboard_all_lights else R.string.dashboard_thermostat_room,
)

fun dashboardCardLabel(card: DashboardCard): Int = when (card) {
    DashboardCard.CLIMATE -> R.string.dashboard_card_climate
    DashboardCard.WINDOWS -> R.string.dashboard_card_windows
    DashboardCard.LIGHTS -> R.string.dashboard_card_lights
    DashboardCard.VALVE -> R.string.dashboard_card_valve
}

@Composable
fun DashboardEditDialog(
    layout: DashboardLayout,
    state: DashboardState,
    onChange: (DashboardLayout) -> Unit,
    onDismiss: () -> Unit,
) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dashboard_edit_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
            ) {
                layout.entries.forEachIndexed { index, entry ->
                    val label = stringResource(dashboardCardLabel(entry.card))
                    val moveUp = stringResource(R.string.dashboard_move_up, label)
                    val moveDown = stringResource(R.string.dashboard_move_down, label)
                    val toggle = stringResource(R.string.dashboard_toggle_visible, label)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                    ) {
                        Switch(
                            checked = entry.visible,
                            onCheckedChange = { onChange(layout.withVisibility(entry.card, it)) },
                            modifier = Modifier.testTag(DashboardEditTags.visible(entry.card)).semantics { contentDescription = toggle },
                        )
                        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        AppIconButton(
                            icon = Icons.Outlined.KeyboardArrowUp,
                            contentDescription = moveUp,
                            role = AppButtonRole.Neutral,
                            onClick = { onChange(layout.moveUp(entry.card)) },
                            enabled = index > 0,
                            modifier = Modifier.testTag(DashboardEditTags.up(entry.card)),
                        )
                        AppIconButton(
                            icon = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = moveDown,
                            role = AppButtonRole.Neutral,
                            onClick = { onChange(layout.moveDown(entry.card)) },
                            enabled = index < layout.entries.lastIndex,
                            modifier = Modifier.testTag(DashboardEditTags.down(entry.card)),
                        )
                    }
                    state.options(entry.card).forEach { option ->
                        val optionLabel = optionLabel(option)
                        val shown = layout.isShown(option.key)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = AppSpacing.xl),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                        ) {
                            Checkbox(
                                checked = shown,
                                onCheckedChange = { onChange(layout.withItem(option.key, it)) },
                                enabled = entry.visible,
                                modifier = Modifier.testTag(DashboardEditTags.item(option.key)),
                            )
                            Text(
                                optionLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (entry.visible) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            AppButton(
                text = stringResource(R.string.dashboard_edit_done),
                role = AppButtonRole.Primary,
                variant = AppButtonVariant.Tonal,
                onClick = onDismiss,
                modifier = Modifier.testTag(DashboardEditTags.DONE),
            )
        },
    )
}
