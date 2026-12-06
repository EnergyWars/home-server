package com.wafflehq.lightdeck.ui.group

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.model.Light
import com.wafflehq.lightdeck.domain.model.LightColor
import com.wafflehq.lightdeck.domain.model.LightEffect
import com.wafflehq.lightdeck.domain.model.Preset
import com.wafflehq.lightdeck.domain.model.Scene
import com.wafflehq.lightdeck.ui.components.BrightnessControl
import com.wafflehq.lightdeck.ui.components.ColorChooser
import com.wafflehq.lightdeck.ui.components.ColorTile
import com.wafflehq.lightdeck.ui.components.ErrorSnackbarEffect
import com.wafflehq.lightdeck.ui.components.FailedContent
import com.wafflehq.lightdeck.ui.components.LoadingContent
import com.wafflehq.lightdeck.ui.components.PowerToggleButton
import com.wafflehq.lightdeck.ui.components.SectionLabel
import com.wafflehq.lightdeck.ui.components.TileGrid
import com.wafflehq.lightdeck.ui.components.presetSummary
import com.wafflehq.lightdeck.ui.components.previewColor
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.button.AppIconButton
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.components.AppColorDot
import com.wafflehq.lib.uicore.components.AppEmptyState
import com.wafflehq.lib.uicore.components.AppSnackbarHost
import com.wafflehq.lib.uicore.components.DeleteConfirmationDialog
import com.wafflehq.lib.uicore.scaffold.AppScaffold
import com.wafflehq.lib.uicore.theme.AppSpacing

data class GroupActions(
    val onToggle: (Boolean) -> Unit = {},
    val onBrightness: (Float) -> Unit = {},
    val onColor: (LightColor) -> Unit = {},
    val onLightToggle: (Light, Boolean) -> Unit = { _, _ -> },
    val onLightBrightness: (Light, Float) -> Unit = { _, _ -> },
    val onLightColor: (Light, LightColor) -> Unit = { _, _ -> },
    val onLightEffect: (Light, LightEffect) -> Unit = { _, _ -> },
    val onPreset: (Preset) -> Unit = {},
    val onScene: (Scene) -> Unit = {},
    val onSavePreset: (Preset) -> Unit = {},
    val onDeletePreset: (Preset) -> Unit = {},
    val onMovePreset: (Preset, Int) -> Unit = { _, _ -> },
    val newPresetDraft: (Boolean) -> Preset,
    val onRetry: () -> Unit = {},
    val onSetup: () -> Unit = {},
)

@Composable
fun GroupRoute(
    onBack: () -> Unit,
    onOpenSetup: () -> Unit,
    viewModel: GroupViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, viewModel) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.autoRefresh() }
    }
    ErrorSnackbarEffect(viewModel.errors, snackbarHostState)
    GroupScreen(
        state = state,
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        actions = GroupActions(
            onToggle = viewModel::setOn,
            onBrightness = viewModel::setBrightness,
            onColor = viewModel::setColor,
            onLightToggle = viewModel::setLightOn,
            onLightBrightness = viewModel::setLightBrightness,
            onLightColor = viewModel::setLightColor,
            onLightEffect = viewModel::setLightEffect,
            onPreset = viewModel::applyPreset,
            onScene = viewModel::recallScene,
            onSavePreset = viewModel::savePreset,
            onDeletePreset = viewModel::deletePreset,
            onMovePreset = viewModel::movePreset,
            newPresetDraft = viewModel::newPresetDraft,
            onRetry = viewModel::refresh,
            onSetup = onOpenSetup,
        ),
    )
}

@Composable
fun GroupScreen(
    state: GroupUiState,
    onBack: () -> Unit,
    snackbarHostState: SnackbarHostState,
    actions: GroupActions,
) {
    val title = (state as? GroupUiState.Ready)?.group?.name ?: stringResource(R.string.group_title)
    AppScaffold(
        title = title,
        onBack = onBack,
        backDescription = stringResource(R.string.label_back),
        snackbarHost = { AppSnackbarHost(snackbarHostState) },
    ) { padding ->
        when (state) {
            GroupUiState.Loading -> LoadingContent(Modifier.padding(padding))
            GroupUiState.Missing -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                AppEmptyState(text = stringResource(R.string.group_missing))
            }
            is GroupUiState.Failed -> FailedContent(state.error, actions.onRetry, actions.onSetup, Modifier.padding(padding))
            is GroupUiState.Ready -> GroupContent(state, actions, padding)
        }
    }
}

@Composable
private fun GroupContent(state: GroupUiState.Ready, actions: GroupActions, padding: PaddingValues) {
    var editing by remember { mutableStateOf<Preset?>(null) }
    var deleting by remember { mutableStateOf<Preset?>(null) }
    var openLightId by rememberSaveable { mutableStateOf<String?>(null) }
    val group = state.group

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag(GROUP_LIST_TAG),
        contentPadding = PaddingValues(
            start = AppSpacing.lg,
            end = AppSpacing.lg,
            top = padding.calculateTopPadding() + AppSpacing.md,
            bottom = padding.calculateBottomPadding() + AppSpacing.xl,
        ),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.lg),
    ) {
        item(key = "control") {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
                    PowerToggleButton(isOn = group.isOn, onToggle = actions.onToggle)
                    BrightnessControl(brightness = group.brightness, onBrightnessChange = actions.onBrightness)
                    if (!state.choices.isEmpty) {
                        ColorChooser(selected = group.color, choices = state.choices, onSelect = actions.onColor)
                    }
                }
            }
        }
        item(key = "presets") {
            PresetSection(
                presets = state.presets,
                onApply = actions.onPreset,
                onEdit = { editing = it },
                onNew = { editing = actions.newPresetDraft(false) },
                onSaveCurrent = { editing = actions.newPresetDraft(true) },
            )
        }
        if (state.scenes.isNotEmpty()) {
            item(key = "scenes") {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                    SectionLabel(stringResource(R.string.label_scenes))
                    TileGrid(state.scenes) { scene, modifier ->
                        ColorTile(
                            title = scene.name,
                            subtitle = if (scene.isActive) stringResource(R.string.scene_active) else null,
                            color = scene.previewColor.previewColor(),
                            selected = scene.isActive,
                            onClick = { actions.onScene(scene) },
                            modifier = modifier,
                        )
                    }
                }
            }
        }
        item(key = "lights_label") { SectionLabel(stringResource(R.string.label_lights)) }
        items(state.lights, key = { it.id }) { light ->
            LightCard(
                light = light,
                onToggle = { actions.onLightToggle(light, it) },
                onBrightness = { actions.onLightBrightness(light, it) },
                onOpen = { openLightId = light.id },
            )
        }
    }

    editing?.let { preset ->
        val index = state.presets.indexOfFirst { it.id == preset.id }
        val existing = index >= 0
        PresetEditorDialog(
            initial = preset,
            choices = state.choices,
            actions = PresetEditorActions(
                onSave = {
                    actions.onSavePreset(it)
                    editing = null
                },
                onDismiss = { editing = null },
                onDelete = if (existing) {
                    {
                        deleting = preset
                        editing = null
                    }
                } else {
                    null
                },
                onMoveUp = if (existing && index > 0) {
                    { actions.onMovePreset(preset, -1) }
                } else {
                    null
                },
                onMoveDown = if (existing && index < state.presets.lastIndex) {
                    { actions.onMovePreset(preset, 1) }
                } else {
                    null
                },
            ),
        )
    }
    deleting?.let { preset ->
        DeleteConfirmationDialog(
            title = stringResource(R.string.preset_delete_title),
            message = stringResource(R.string.preset_delete_message, preset.name),
            onConfirm = {
                actions.onDeletePreset(preset)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
    state.lights.firstOrNull { it.id == openLightId }?.let { light ->
        LightControlDialog(
            light = light,
            onColor = { actions.onLightColor(light, it) },
            onEffect = { actions.onLightEffect(light, it) },
            onDismiss = { openLightId = null },
        )
    }
}

@Composable
private fun PresetSection(
    presets: List<Preset>,
    onApply: (Preset) -> Unit,
    onEdit: (Preset) -> Unit,
    onNew: () -> Unit,
    onSaveCurrent: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        SectionLabel(stringResource(R.string.label_presets))
        if (presets.isEmpty()) {
            Text(
                text = stringResource(R.string.preset_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = stringResource(R.string.preset_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TileGrid(presets) { preset, modifier ->
                ColorTile(
                    title = preset.name,
                    subtitle = presetSummary(preset.brightness.toFloat(), preset.color),
                    color = preset.color.previewColor(),
                    onClick = { onApply(preset) },
                    onLongClick = { onEdit(preset) },
                    modifier = modifier.testTag(PRESET_TILE_TAG + preset.id),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), modifier = Modifier.fillMaxWidth()) {
            AppButton(
                text = stringResource(R.string.action_new_preset),
                role = AppButtonRole.Primary,
                variant = AppButtonVariant.Tonal,
                leadingIcon = Icons.Outlined.Add,
                onClick = onNew,
                modifier = Modifier.weight(1f).testTag(NEW_PRESET_TAG),
            )
            AppButton(
                text = stringResource(R.string.action_save_current),
                role = AppButtonRole.Secondary,
                variant = AppButtonVariant.Tonal,
                leadingIcon = Icons.Outlined.SaveAlt,
                onClick = onSaveCurrent,
                modifier = Modifier.weight(1f).testTag(SAVE_CURRENT_TAG),
            )
        }
    }
}

@Composable
private fun LightCard(
    light: Light,
    onToggle: (Boolean) -> Unit,
    onBrightness: (Float) -> Unit,
    onOpen: () -> Unit,
) {
    val name = light.name.ifBlank { stringResource(R.string.light_unnamed) }
    AppCard(modifier = Modifier.fillMaxWidth().testTag(LIGHT_CARD_TAG + light.id)) {
        Column(Modifier.padding(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
                AppColorDot(
                    color = light.color.previewColor(),
                    size = 24.dp,
                    borderColor = MaterialTheme.colorScheme.outline,
                )
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.weight(1f),
                )
                val canCustomize = light.capabilities.supportsTemperature || light.capabilities.supportsColor ||
                    light.capabilities.effects.isNotEmpty()
                if (canCustomize) {
                    AppIconButton(
                        icon = Icons.Outlined.Palette,
                        contentDescription = stringResource(R.string.cd_light_colors, name),
                        role = AppButtonRole.Neutral,
                        onClick = onOpen,
                    )
                }
            }
            PowerToggleButton(isOn = light.isOn, onToggle = onToggle)
            if (light.capabilities.dimmable) {
                BrightnessControl(
                    brightness = light.brightness,
                    onBrightnessChange = onBrightness,
                    label = stringResource(R.string.label_brightness_of, name),
                    testTag = LIGHT_BRIGHTNESS_TAG + light.id,
                )
            }
        }
    }
}

const val GROUP_LIST_TAG = "group_list"
const val PRESET_TILE_TAG = "preset_tile_"
const val NEW_PRESET_TAG = "new_preset"
const val SAVE_CURRENT_TAG = "save_current"
const val LIGHT_CARD_TAG = "light_card_"
const val LIGHT_BRIGHTNESS_TAG = "light_brightness_"
