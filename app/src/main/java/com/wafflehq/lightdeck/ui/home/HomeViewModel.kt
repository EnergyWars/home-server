package com.wafflehq.lightdeck.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wafflehq.lightdeck.data.repository.HomeRepository
import com.wafflehq.lightdeck.data.repository.HomeState
import com.wafflehq.lightdeck.data.repository.PresetRepository
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.data.widget.DashboardWidgetHost
import com.wafflehq.lightdeck.domain.dashboard.DashboardLayout
import com.wafflehq.lightdeck.domain.group.GroupRole
import com.wafflehq.lightdeck.domain.group.orderedForDisplay
import com.wafflehq.lightdeck.domain.group.role
import com.wafflehq.lightdeck.domain.model.ControlTarget
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.model.LightCommand
import com.wafflehq.lightdeck.domain.model.LightGroup
import com.wafflehq.lightdeck.domain.model.Preset
import com.wafflehq.lightdeck.domain.model.Scene
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class GroupCard(
    val group: LightGroup,
    val lightCount: Int,
    val lightsOn: Int,
    val presets: List<Preset>,
    val scenes: List<Scene>,
)

sealed interface HomeUiState {
    data object Loading : HomeUiState

    data object NotConfigured : HomeUiState

    data class Failed(val error: HueError) : HomeUiState

    data class Ready(
        val groups: List<GroupCard>,
        val allLightsPosition: Int,
        val anyOn: Boolean,
        val refreshing: Boolean,
        val offline: Boolean,
    ) : HomeUiState
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val home: HomeRepository,
    presets: PresetRepository,
    private val settings: SettingsRepository,
    private val dashboardWidgets: DashboardWidgetHost,
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = combine(home.state, presets.presetsByGroup) { state, presetMap ->
        when (state) {
            HomeState.Loading -> HomeUiState.Loading
            HomeState.NotConfigured -> HomeUiState.NotConfigured
            is HomeState.Failed -> HomeUiState.Failed(state.error)
            is HomeState.Ready -> HomeUiState.Ready(
                groups = state.snapshot.groups.orderedForDisplay().map { group ->
                    GroupCard(
                        group = group,
                        lightCount = group.lightIds.size,
                        lightsOn = group.lightIds.count { state.snapshot.light(it)?.isOn == true },
                        presets = presetMap[group.id].orEmpty(),
                        scenes = state.snapshot.scenesOf(group.id),
                    )
                },
                allLightsPosition = state.snapshot.groups.count { it.role == GroupRole.CEILING || it.role == GroupRole.DESK },
                anyOn = state.snapshot.anyOn,
                refreshing = state.refreshing,
                offline = state.offline,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), HomeUiState.Loading)

    val dashboardLayout: StateFlow<DashboardLayout> = settings.dashboardLayout
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), DashboardLayout())

    fun updateDashboardLayout(layout: DashboardLayout) {
        viewModelScope.launch {
            settings.setDashboardLayout(layout)
            dashboardWidgets.refresh()
        }
    }

    val errors: Flow<HueError> = home.errors

    private val snapshot: HomeSnapshot?
        get() = (home.state.value as? HomeState.Ready)?.snapshot

    fun setAllOn(on: Boolean) {
        val current = snapshot ?: return
        val homeId = current.homeGroupedLightId
        if (homeId != null) {
            home.control(ControlTarget.Group(homeId), LightCommand(on = on))
        } else {
            current.groups.forEach { home.control(ControlTarget.Group(it.groupedLightId), LightCommand(on = on)) }
        }
    }

    fun setGroupOn(group: LightGroup, on: Boolean) {
        home.control(ControlTarget.Group(group.groupedLightId), LightCommand(on = on))
    }

    fun setGroupBrightness(group: LightGroup, brightness: Float) {
        home.control(ControlTarget.Group(group.groupedLightId), LightCommand(on = true, brightness = brightness))
    }

    fun applyPreset(preset: Preset) {
        val group = snapshot?.group(preset.groupId) ?: return
        home.control(ControlTarget.Group(group.groupedLightId), preset.toCommand())
    }

    fun recallScene(scene: Scene) = home.recallScene(scene.id)

    fun refresh() {
        viewModelScope.launch { home.refresh() }
    }

    suspend fun autoRefresh() = home.autoRefresh(settings.pollIntervalSeconds)

    private companion object {
        const val STOP_TIMEOUT = 5_000L
    }
}
