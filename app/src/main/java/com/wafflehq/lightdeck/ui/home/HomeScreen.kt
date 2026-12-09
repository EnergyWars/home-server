package com.wafflehq.lightdeck.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.model.LightGroup
import com.wafflehq.lightdeck.domain.model.Preset
import com.wafflehq.lightdeck.domain.model.Scene
import com.wafflehq.lightdeck.ui.components.AppHeaderScaffold
import com.wafflehq.lightdeck.ui.components.BigActionButton
import com.wafflehq.lightdeck.ui.components.BrightnessControl
import com.wafflehq.lightdeck.ui.components.ColorTile
import com.wafflehq.lightdeck.ui.components.CollapsibleLightCard
import com.wafflehq.lightdeck.ui.components.ControlDefaults
import com.wafflehq.lightdeck.ui.components.ErrorSnackbarEffect
import com.wafflehq.lightdeck.ui.components.FailedContent
import com.wafflehq.lightdeck.ui.components.HeaderItem
import com.wafflehq.lightdeck.ui.components.LoadingContent
import com.wafflehq.lightdeck.ui.components.NotConfiguredContent
import com.wafflehq.lightdeck.ui.components.SectionLabel
import com.wafflehq.lightdeck.ui.navigation.BackHistoryEffect
import com.wafflehq.lightdeck.ui.components.TileGrid
import com.wafflehq.lightdeck.ui.heating.HeatingSection
import com.wafflehq.lightdeck.ui.heating.HeatingViewModel
import com.wafflehq.lightdeck.ui.heating.rememberHeatingActions
import com.wafflehq.lightdeck.ui.components.brightnessLabel
import com.wafflehq.lightdeck.ui.components.presetSummary
import com.wafflehq.lightdeck.ui.components.previewColor
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.button.AppIconButton
import com.wafflehq.lib.uicore.components.AppBanner
import com.wafflehq.lib.uicore.components.AppBannerRole
import com.wafflehq.lib.uicore.components.AppEmptyState
import com.wafflehq.lib.uicore.components.AppSnackbarHost
import com.wafflehq.lib.uicore.theme.AppSpacing

data class HomeActions(
    val onAllOn: (Boolean) -> Unit = {},
    val onToggleGroup: (LightGroup, Boolean) -> Unit = { _, _ -> },
    val onBrightness: (LightGroup, Float) -> Unit = { _, _ -> },
    val onPreset: (Preset) -> Unit = {},
    val onScene: (Scene) -> Unit = {},
    val onOpenGroup: (LightGroup) -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onSetup: () -> Unit = {},
)

@Composable
fun HomeRoute(
    onOpenMenu: () -> Unit,
    onNavigateHome: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGroup: (String) -> Unit,
    onOpenSetup: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
    heatingViewModel: HeatingViewModel = hiltViewModel(),
    onOpenHeating: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
) {
    val heatingState by heatingViewModel.uiState.collectAsStateWithLifecycle()
    val heatingActions = rememberHeatingActions(heatingViewModel)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val dashboardLayout by viewModel.dashboardLayout.collectAsStateWithLifecycle()
    var editingDashboard by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, viewModel) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.autoRefresh() }
    }
    LaunchedEffect(lifecycleOwner, heatingViewModel) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { heatingViewModel.keepClimateFresh() }
    }
    ErrorSnackbarEffect(viewModel.errors, snackbarHostState)
    if (editingDashboard) {
        DashboardEditDialog(
            layout = dashboardLayout,
            state = DashboardState.of(state, heatingState),
            onChange = viewModel::updateDashboardLayout,
            onDismiss = { editingDashboard = false },
        )
    }
    HomeScreen(
        state = state,
        actions = HomeActions(
            onAllOn = viewModel::setAllOn,
            onToggleGroup = viewModel::setGroupOn,
            onBrightness = viewModel::setGroupBrightness,
            onPreset = viewModel::applyPreset,
            onScene = viewModel::recallScene,
            onOpenGroup = { onOpenGroup(it.id) },
            onRefresh = viewModel::refresh,
            onSetup = onOpenSetup,
        ),
        snackbarHostState = snackbarHostState,
        onOpenMenu = onOpenMenu,
        onNavigateHome = onNavigateHome,
        onOpenSettings = onOpenSettings,
        onEditDashboard = { editingDashboard = true },
        heating = { HeatingSection(heatingState, heatingActions, onOpenHeating) },
        dashboard = {
            DashboardSection(
                state = DashboardState.of(state, heatingState),
                onOpenClimate = onOpenHistory,
                onOpenHeating = onOpenHeating,
                onAllLights = viewModel::setAllOn,
                onRoom = viewModel::setGroupOn,
                layout = dashboardLayout,
            )
        },
    )
}

@Composable
fun HomeScreen(
    state: HomeUiState,
    actions: HomeActions,
    snackbarHostState: SnackbarHostState,
    onOpenMenu: () -> Unit,
    onNavigateHome: () -> Unit,
    onOpenSettings: () -> Unit,
    onEditDashboard: () -> Unit = {},
    heating: @Composable () -> Unit = {},
    dashboard: @Composable () -> Unit = {},
) {
    AppHeaderScaffold(
        title = stringResource(R.string.header_home),
        activeItem = HeaderItem.Home,
        onOpenMenu = onOpenMenu,
        onNavigateHome = onNavigateHome,
        onOpenSettings = onOpenSettings,
        snackbarHost = { AppSnackbarHost(snackbarHostState) },
        actions = {
            AppIconButton(
                icon = Icons.Outlined.Tune,
                contentDescription = stringResource(R.string.dashboard_edit),
                role = AppButtonRole.Neutral,
                onClick = onEditDashboard,
                modifier = Modifier.testTag(EDIT_DASHBOARD_TAG),
            )
            if (state is HomeUiState.Ready) {
                AppIconButton(
                    icon = Icons.Outlined.Refresh,
                    contentDescription = stringResource(R.string.cd_refresh),
                    role = AppButtonRole.Neutral,
                    onClick = actions.onRefresh,
                    enabled = !state.refreshing,
                )
            }
        },
    ) { padding ->
        HomeContent(state, actions, padding, heating, dashboard)
    }
}

@Composable
private fun HomeContent(
    state: HomeUiState,
    actions: HomeActions,
    padding: PaddingValues,
    heating: @Composable () -> Unit,
    dashboard: @Composable () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag(HOME_LIST_TAG),
        contentPadding = PaddingValues(
            start = AppSpacing.lg,
            end = AppSpacing.lg,
            top = padding.calculateTopPadding() + AppSpacing.md,
            bottom = padding.calculateBottomPadding() + AppSpacing.xl,
        ),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.lg),
    ) {
        item(key = "dashboard") { dashboard() }
        item(key = "lights_label") { SectionLabel(stringResource(R.string.home_section_lights)) }
        when (state) {
            HomeUiState.Loading -> item(key = "loading") { LoadingContent() }
            HomeUiState.NotConfigured -> item(key = "not_configured") { NotConfiguredContent(actions.onSetup) }
            is HomeUiState.Failed -> item(key = "failed") { FailedContent(state.error, actions.onRefresh, actions.onSetup) }
            is HomeUiState.Ready -> lightItems(state, actions)
        }
        item(key = "heating") { heating() }
    }
}

private fun LazyListScope.lightItems(state: HomeUiState.Ready, actions: HomeActions) {
    if (state.offline) {
        item(key = "offline") {
            AppBanner(text = stringResource(R.string.banner_offline), role = AppBannerRole.Warning)
        }
    }
    if (state.groups.isEmpty()) {
        item(key = "empty") { AppEmptyState(text = stringResource(R.string.home_no_groups)) }
    }
    val position = state.allLightsPosition.coerceIn(0, state.groups.size)
    items(state.groups.take(position), key = { it.group.id }) { card -> GroupControlCard(card, actions) }
    item(key = "all") { AllLightsCard(anyOn = state.anyOn, onAllOn = actions.onAllOn) }
    items(state.groups.drop(position), key = { it.group.id }) { card -> GroupControlCard(card, actions) }
}

@Composable
private fun AllLightsCard(anyOn: Boolean, onAllOn: (Boolean) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    BackHistoryEffect(expanded) { expanded = false }
    val name = stringResource(R.string.home_all_lights)
    CollapsibleLightCard(
        title = name,
        summary = stringResource(if (anyOn) R.string.home_some_on else R.string.home_all_off),
        isOn = anyOn,
        expanded = expanded,
        onExpandedChange = { expanded = it },
        onToggle = onAllOn,
        modifier = Modifier.testTag(ALL_CARD_TAG),
        toggleTag = ALL_SWITCH_TAG,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
            BigActionButton(
                text = stringResource(R.string.action_all_on),
                icon = Icons.Outlined.Lightbulb,
                role = AppButtonRole.Primary,
                variant = AppButtonVariant.Filled,
                onClick = { onAllOn(true) },
                height = ControlDefaults.HugeButtonHeight,
                modifier = Modifier.weight(1f).testTag(ALL_ON_TAG),
            )
            BigActionButton(
                text = stringResource(R.string.action_all_off),
                icon = Icons.Outlined.PowerSettingsNew,
                role = AppButtonRole.Neutral,
                variant = AppButtonVariant.Tonal,
                onClick = { onAllOn(false) },
                height = ControlDefaults.HugeButtonHeight,
                modifier = Modifier.weight(1f).testTag(ALL_OFF_TAG),
            )
        }
    }
}

@Composable
private fun GroupControlCard(card: GroupCard, actions: HomeActions) {
    val group = card.group
    var expanded by rememberSaveable(group.id) { mutableStateOf(false) }
    BackHistoryEffect(expanded) { expanded = false }
    val state = if (group.isOn) brightnessLabel(group.brightness) else stringResource(R.string.light_state_off)
    CollapsibleLightCard(
        title = group.name,
        summary = stringResource(
            R.string.summary_separator,
            if (card.lightCount > 1 && group.isOn) {
                stringResource(R.string.home_lights_on_of, card.lightsOn, card.lightCount)
            } else {
                pluralStringResource(R.plurals.light_count, card.lightCount, card.lightCount)
            },
            state,
        ),
        isOn = group.isOn,
        expanded = expanded,
        onExpandedChange = { expanded = it },
        onToggle = { actions.onToggleGroup(group, it) },
        modifier = Modifier.testTag(GROUP_CARD_TAG + group.id),
        toggleTag = GROUP_SWITCH_TAG + group.id,
    ) {
        BrightnessControl(
            brightness = group.brightness,
            onBrightnessChange = { actions.onBrightness(group, it) },
            label = stringResource(R.string.label_brightness_of, group.name),
            testTag = BRIGHTNESS_TAG_PREFIX + group.id,
        )
        if (card.presets.isNotEmpty()) {
            SectionLabel(stringResource(R.string.label_presets))
            TileGrid(card.presets) { preset, modifier ->
                ColorTile(
                    title = preset.name,
                    subtitle = presetSummary(preset.brightness.toFloat(), preset.color),
                    color = preset.color.previewColor(),
                    onClick = { actions.onPreset(preset) },
                    modifier = modifier,
                )
            }
        }
        if (card.scenes.isNotEmpty()) {
            SectionLabel(stringResource(R.string.label_scenes))
            TileGrid(card.scenes) { scene, modifier ->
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
        BigActionButton(
            text = stringResource(R.string.home_open_details),
            icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            role = AppButtonRole.Neutral,
            variant = AppButtonVariant.Tonal,
            onClick = { actions.onOpenGroup(group) },
            modifier = Modifier.fillMaxWidth().testTag(OPEN_GROUP_TAG + group.id),
        )
    }
}

const val EDIT_DASHBOARD_TAG = "edit_dashboard"
const val HOME_LIST_TAG = "home_list"
const val ALL_CARD_TAG = "all_card"
const val ALL_SWITCH_TAG = "all_switch"
const val ALL_ON_TAG = "all_on"
const val ALL_OFF_TAG = "all_off"
const val GROUP_CARD_TAG = "group_card_"
const val GROUP_SWITCH_TAG = "group_switch_"
const val OPEN_GROUP_TAG = "open_group_"
const val BRIGHTNESS_TAG_PREFIX = "brightness_"
