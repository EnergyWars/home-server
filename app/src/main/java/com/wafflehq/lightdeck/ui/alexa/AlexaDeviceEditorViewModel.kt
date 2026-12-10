package com.wafflehq.lightdeck.ui.alexa

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.wafflehq.homeserver.shared.alexa.AlexaActionDto
import com.wafflehq.homeserver.shared.alexa.AlexaCommand
import com.wafflehq.homeserver.shared.alexa.AlexaDeviceDto
import com.wafflehq.homeserver.shared.alexa.AlexaLimits
import com.wafflehq.homeserver.shared.alexa.AlexaValidator
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.repository.HomeDataRepository
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.lightdeck.ui.components.ServerViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

data class AlexaEditorState(
    val device: AlexaDeviceDto = AlexaDeviceDto(name = ""),
    val loaded: Boolean = false,
    val saved: Boolean = false,
)

@HiltViewModel
class AlexaDeviceEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val api: HomeServerApi,
    private val repository: HomeDataRepository,
) : ServerViewModel() {

    private val deviceId: Int? = savedStateHandle.get<String>(ARG_ID)?.toIntOrNull()

    private val state = MutableStateFlow(AlexaEditorState())
    val editor: StateFlow<AlexaEditorState> = state.asStateFlow()

    val references: StateFlow<RoutineReferences> = repository.data
        .map { RoutineReferences(it.snapshot, it.valves, it.sensors) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, RoutineReferences(null, null))

    val isNew: Boolean get() = deviceId == null

    init {
        launchCall {
            if (repository.data.value.status == null) repository.tryRefreshAll()
            if (deviceId == null) {
                state.update { it.copy(loaded = true) }
            } else {
                val device = api.alexa().config.devices.firstOrNull { it.id == deviceId }
                if (device == null) showError(UiText.Res(R.string.error_not_found)) else state.value = AlexaEditorState(device, loaded = true)
            }
        }
    }

    fun setName(name: String) = edit { it.copy(name = name.take(AlexaLimits.MAX_NAME_LENGTH)) }

    fun putAction(command: AlexaCommand, index: Int?, action: AlexaActionDto) = edit { device ->
        val actions = device.actions(command)
        val updated = if (index == null || index !in actions.indices) {
            actions + action
        } else {
            actions.toMutableList().also { it[index] = action }
        }
        device.withActions(command, updated)
    }

    fun removeAction(command: AlexaCommand, index: Int) = edit { device ->
        device.withActions(command, device.actions(command).filterIndexed { position, _ -> position != index })
    }

    fun save() = launchCall {
        val device = state.value.device.copy(name = state.value.device.name.trim())
        val config = api.alexa().config
        val devices = if (deviceId == null) {
            config.devices + device
        } else {
            config.devices.map { if (it.id == deviceId) device.copy(id = deviceId) else it }
        }
        val updated = config.copy(devices = devices)
        if (AlexaValidator.validate(updated).isNotEmpty()) {
            showError(UiText.Res(R.string.alexa_invalid))
            return@launchCall
        }
        api.saveAlexa(updated)
        state.update { it.copy(saved = true) }
    }

    private fun edit(transform: (AlexaDeviceDto) -> AlexaDeviceDto) {
        state.update { it.copy(device = transform(it.device)) }
    }

    companion object {
        const val ARG_ID = "alexaDeviceId"
        const val NEW_ID = "new"
    }
}
