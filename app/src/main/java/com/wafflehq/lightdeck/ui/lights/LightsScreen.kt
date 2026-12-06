package com.wafflehq.lightdeck.ui.lights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.repository.HomeData
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.light.LightTarget
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.homeserver.shared.model.GroupKind
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.routine.TargetType
import com.wafflehq.lightdeck.ui.components.BusyIndicator
import com.wafflehq.lightdeck.ui.components.EmptyHint
import com.wafflehq.lightdeck.ui.components.ErrorBanner
import com.wafflehq.lightdeck.ui.components.PageScaffold
import com.wafflehq.lightdeck.ui.components.Shell
import com.wafflehq.lightdeck.ui.components.resolve
import com.wafflehq.lightdeck.ui.components.toComposeColor
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.components.AppColorDot
import com.wafflehq.lib.uicore.components.AppListItem
import com.wafflehq.lib.uicore.components.AppSectionCard
import com.wafflehq.lib.uicore.components.AppSwitch
import com.wafflehq.lib.uicore.theme.AppSpacing

object LightsTags {
    const val ROOT = "lights_root"
    fun group(id: String) = "lights_group_$id"
    fun groupSwitch(id: String) = "lights_group_switch_$id"
    fun light(id: String) = "lights_light_$id"
    fun lightSwitch(id: String) = "lights_light_switch_$id"
    fun scene(id: String) = "lights_scene_$id"
}

data class LightsActions(
    val onSend: (LightTarget, LightCommandDto) -> Unit = { _, _ -> },
    val onScene: (String) -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onOpenBridge: () -> Unit = {},
    val onDismissError: () -> Unit = {},
)

@Composable
fun LightsRoute(shell: Shell, onOpenBridge: () -> Unit, viewModel: LightsViewModel = hiltViewModel()) {
    val data by viewModel.data.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    LightsContent(shell, data, error, busy, LightsActions(viewModel::send, viewModel::recallScene, viewModel::refresh, onOpenBridge, viewModel::dismissError))
}

@Composable
fun LightsContent(shell: Shell, data: HomeData, error: UiText?, busy: Boolean, actions: LightsActions) {
    var selectedType by rememberSaveable { mutableStateOf<TargetType?>(null) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val snapshot = data.snapshot ?: HomeSnapshotDto()
    PageScaffold(title = stringResource(R.string.nav_lights), shell = shell, tag = LightsTags.ROOT) {
        BusyIndicator(busy)
        ErrorBanner(error, actions.onDismissError)
        if (data.status?.bridge?.configured == false) {
            EmptyHint(stringResource(R.string.lights_no_bridge), actionLabel = stringResource(R.string.home_setup_bridge), onAction = actions.onOpenBridge)
            return@PageScaffold
        }
        val groups = snapshot.groups.sortedBy { it.kind != GroupKind.HOME }
        if (groups.isNotEmpty()) {
            AppSectionCard(title = stringResource(R.string.lights_groups), icon = Icons.Outlined.MeetingRoom) {
                groups.forEach { group ->
                    val target = LightTarget.of(group, snapshot)
                    TargetRow(
                        target = target,
                        subtitle = UiText.Res(
                            when (group.kind) {
                                GroupKind.ROOM -> R.string.group_kind_room
                                GroupKind.ZONE -> R.string.group_kind_zone
                                GroupKind.HOME -> R.string.group_kind_home
                            },
                        ),
                        rowTag = LightsTags.group(group.id),
                        switchTag = LightsTags.groupSwitch(group.id),
                        onOpen = {
                            selectedType = TargetType.GROUP
                            selectedId = group.id
                        },
                        onSend = actions.onSend,
                    )
                }
            }
        }
        if (snapshot.lights.isNotEmpty()) {
            AppSectionCard(title = stringResource(R.string.lights_lights), icon = Icons.Outlined.Lightbulb) {
                snapshot.lights.forEach { light ->
                    val target = LightTarget.of(light)
                    TargetRow(
                        target = target,
                        subtitle = when {
                            !target.reachable -> UiText.Res(R.string.lights_unreachable)
                            light.on && light.brightness != null -> UiText.Res(R.string.lights_brightness_value, light.brightness?.toInt() ?: 0)
                            light.on -> UiText.Res(R.string.state_on)
                            else -> UiText.Res(R.string.state_off)
                        },
                        rowTag = LightsTags.light(light.id),
                        switchTag = LightsTags.lightSwitch(light.id),
                        onOpen = {
                            selectedType = TargetType.LIGHT
                            selectedId = light.id
                        },
                        onSend = actions.onSend,
                    )
                }
            }
        }
        if (snapshot.scenes.isNotEmpty()) {
            val refs = RoutineReferences(snapshot, null)
            AppSectionCard(title = stringResource(R.string.lights_scenes), icon = Icons.Outlined.Palette) {
                refs.scenes.forEach { scene ->
                    val active = snapshot.scenes.firstOrNull { it.id == scene.id }?.active == true
                    AppListItem(
                        headlineContent = { Text(scene.label.resolve()) },
                        supportingContent = if (active) ({ Text(stringResource(R.string.lights_scene_active)) }) else null,
                        trailingContent = {
                            AppButton(
                                text = stringResource(R.string.lights_scene_recall),
                                role = AppButtonRole.Primary,
                                variant = AppButtonVariant.Tonal,
                                onClick = { actions.onScene(scene.id) },
                                modifier = Modifier.testTag(LightsTags.scene(scene.id)),
                            )
                        },
                    )
                }
            }
        }
        if (data.snapshot != null && snapshot.lights.isEmpty() && snapshot.groups.isEmpty()) {
            EmptyHint(stringResource(R.string.lights_empty))
        }
    }
    val selected = when (selectedType) {
        TargetType.LIGHT -> snapshot.lights.firstOrNull { it.id == selectedId }?.let { LightTarget.of(it) }
        TargetType.GROUP -> snapshot.groups.firstOrNull { it.id == selectedId }?.let { LightTarget.of(it, snapshot) }
        null -> null
    }
    if (selected != null) {
        LightControlDialog(
            target = selected,
            onSend = { actions.onSend(selected, it) },
            onDismiss = {
                selectedType = null
                selectedId = null
            },
        )
    }
}

@Composable
private fun TargetRow(
    target: LightTarget,
    subtitle: UiText,
    rowTag: String,
    switchTag: String,
    onOpen: () -> Unit,
    onSend: (LightTarget, LightCommandDto) -> Unit,
) {
    AppCard(onClick = onOpen, modifier = Modifier.testTag(rowTag)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.md),
            modifier = Modifier.padding(AppSpacing.md),
        ) {
            AppColorDot(color = target.preview.toComposeColor())
            Column(modifier = Modifier.weight(1f)) {
                Text(target.name.resolve(), style = MaterialTheme.typography.titleMedium)
                Text(subtitle.resolve(), style = MaterialTheme.typography.bodySmall)
            }
            AppSwitch(
                checked = target.on,
                enabled = target.reachable,
                onCheckedChange = { onSend(target, LightCommandDto(on = it)) },
                modifier = Modifier.testTag(switchTag),
            )
        }
    }
}
