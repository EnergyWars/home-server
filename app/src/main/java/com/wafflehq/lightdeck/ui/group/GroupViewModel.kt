package com.wafflehq.lightdeck.ui.group

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wafflehq.lightdeck.data.repository.HomeRepository
import com.wafflehq.lightdeck.data.repository.HomeState
import com.wafflehq.lightdeck.data.repository.PresetRepository
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.domain.model.ControlTarget
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.model.Light
import com.wafflehq.lightdeck.domain.model.LightColor
import com.wafflehq.lightdeck.domain.model.LightCommand
import com.wafflehq.lightdeck.domain.model.LightEffect
import com.wafflehq.lightdeck.domain.model.LightGroup
import com.wafflehq.lightdeck.domain.model.Preset
import com.wafflehq.lightdeck.domain.model.Scene
import com.wafflehq.lightdeck.ui.components.ColorChoices
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

sealed interface GroupUiState {
    data object Loading : GroupUiState

    data object Missing : GroupUiState

    data class Failed(val error: HueError) : GroupUiState

    data class Ready(
        val group: LightGroup,
        val lights: List<Light>,
        val presets: List<Preset>,
        val scenes: List<Scene>,
        val choices: ColorChoices,
    ) : GroupUiState
}

@HiltViewModel
class GroupViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val home: HomeRepository,
    private val presets: PresetRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val groupId: String = checkNotNull(savedStateHandle[GROUP_ID_ARG])

    val uiState: StateFlow<GroupUiState> = combine(home.state, presets.presetsByGroup) { state, presetMap ->
        when (state) {
            HomeState.Loading -> GroupUiState.Loading
            HomeState.NotConfigured -> GroupUiState.Missing
            is HomeState.Failed -> GroupUiState.Failed(state.error)
            is HomeState.Ready -> {
                val group = state.snapshot.group(groupId)
                if (group == null) {
                    GroupUiState.Missing
                } else {
                    val lights = state.snapshot.lightsOf(group)
                    GroupUiState.Ready(
                        group = group,
                        lights = lights,
                        presets = presetMap[groupId].orEmpty(),
                        scenes = state.snapshot.scenesOf(groupId),
                        choices = choicesOf(lights),
                    )
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), GroupUiState.Loading)

    val errors: Flow<HueError> = home.errors

    private val group: LightGroup?
        get() = (home.state.value as? HomeState.Ready)?.snapshot?.group(groupId)

    suspend fun autoRefresh() = home.autoRefresh(settings.pollIntervalSeconds)

    fun refresh() {
        viewModelScope.launch { home.refresh() }
    }

    fun setOn(on: Boolean) = controlGroup(LightCommand(on = on))

    fun setBrightness(brightness: Float) = controlGroup(LightCommand(on = true, brightness = brightness))

    fun setColor(color: LightColor) = controlGroup(LightCommand(on = true, color = color))

    fun setLightOn(light: Light, on: Boolean) =
        home.control(ControlTarget.SingleLight(light.id), LightCommand(on = on))

    fun setLightBrightness(light: Light, brightness: Float) =
        home.control(ControlTarget.SingleLight(light.id), LightCommand(on = true, brightness = brightness))

    fun setLightColor(light: Light, color: LightColor) =
        home.control(ControlTarget.SingleLight(light.id), LightCommand(on = true, color = color))

    fun setLightEffect(light: Light, effect: LightEffect) =
        home.control(ControlTarget.SingleLight(light.id), LightCommand(on = true, effect = effect))

    fun applyPreset(preset: Preset) = controlGroup(preset.toCommand())

    fun recallScene(scene: Scene) = home.recallScene(scene.id)

    fun savePreset(preset: Preset) {
        viewModelScope.launch { presets.save(preset.copy(groupId = groupId)) }
    }

    fun deletePreset(preset: Preset) {
        viewModelScope.launch { presets.delete(preset.id) }
    }

    fun movePreset(preset: Preset, offset: Int) {
        viewModelScope.launch { presets.move(preset.id, offset) }
    }

    fun newPresetDraft(fromCurrent: Boolean): Preset {
        val current = group
        return Preset(
            id = Preset.NEW_ID,
            name = "",
            groupId = groupId,
            brightness = if (fromCurrent && current != null) current.brightness.roundToInt().coerceIn(1, 100) else DEFAULT_BRIGHTNESS,
            color = if (fromCurrent) current?.color else null,
            sortOrder = 0,
        )
    }

    private fun controlGroup(command: LightCommand) {
        val current = group ?: return
        home.control(ControlTarget.Group(current.groupedLightId), command)
    }

    companion object {
        const val GROUP_ID_ARG = "groupId"
        private const val STOP_TIMEOUT = 5_000L
        private const val DEFAULT_BRIGHTNESS = 100

        fun choicesOf(lights: List<Light>): ColorChoices {
            val ranges = lights.mapNotNull { it.capabilities.mirekRange }
            val range = if (ranges.isEmpty()) null else ranges.minOf { it.first }..ranges.maxOf { it.last }
            return ColorChoices(mirekRange = range, supportsColor = lights.any { it.capabilities.supportsColor })
        }
    }
}
