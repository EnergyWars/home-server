package com.wafflehq.lightdeck.ui.alexa

import com.wafflehq.homeserver.shared.alexa.AlexaConfigDto
import com.wafflehq.homeserver.shared.alexa.AlexaDeviceDto
import com.wafflehq.homeserver.shared.alexa.AlexaLimits
import com.wafflehq.homeserver.shared.alexa.AlexaStateDto
import com.wafflehq.homeserver.shared.alexa.AlexaSuggestions
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.repository.HomeData
import com.wafflehq.lightdeck.data.repository.HomeDataRepository
import com.wafflehq.lightdeck.ui.components.ServerViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

data class AlexaUiState(val alexa: AlexaStateDto? = null, val generated: Int? = null)

@HiltViewModel
class AlexaViewModel @Inject constructor(
    private val api: HomeServerApi,
    private val repository: HomeDataRepository,
) : ServerViewModel() {

    private val state = MutableStateFlow(AlexaUiState())
    val uiState: StateFlow<AlexaUiState> = state.asStateFlow()
    val data: StateFlow<HomeData> = repository.data

    fun refresh() = launchCall {
        state.value = AlexaUiState(api.alexa())
        if (repository.data.value.status == null) repository.tryRefreshAll()
    }

    fun setEnabled(enabled: Boolean) = change { it.copy(enabled = enabled) }

    fun delete(device: AlexaDeviceDto) = change { config -> config.copy(devices = config.devices.filterNot { it.id == device.id }) }

    fun generate() {
        val snapshot = repository.data.value.snapshot
        val valves = repository.data.value.valves.orEmpty()
        var added = 0
        change { config ->
            val missing = AlexaSuggestions.missing(snapshot ?: HomeSnapshotDto(), valves, config.devices)
                .take((AlexaLimits.MAX_DEVICES - config.devices.size).coerceAtLeast(0))
            added = missing.size
            config.copy(devices = config.devices + missing)
        }.invokeOnCompletion { state.value = state.value.copy(generated = added) }
    }

    private fun change(transform: (AlexaConfigDto) -> AlexaConfigDto) = launchCall(showBusy = false) {
        val config = (state.value.alexa ?: api.alexa()).config
        val updated = transform(config)
        state.value = AlexaUiState(if (updated == config) state.value.alexa ?: api.alexa() else api.saveAlexa(updated))
    }
}
