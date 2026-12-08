package com.wafflehq.lightdeck.ui.blesensors

import com.wafflehq.homeserver.shared.model.SensorCandidateDto
import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorLimits
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.data.repository.HomeDataRepository
import com.wafflehq.lightdeck.ui.components.ServerViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

data class BleSensorsState(
    val sensors: List<SensorDto>? = null,
    val candidates: List<SensorCandidateDto>? = null,
)

@HiltViewModel
class BleSensorsViewModel @Inject constructor(
    private val api: HomeServerApi,
    private val repository: HomeDataRepository,
) : ServerViewModel() {

    private val state = MutableStateFlow(BleSensorsState())
    val uiState: StateFlow<BleSensorsState> = state.asStateFlow()

    fun refresh() = launchCall { load() }

    suspend fun watch() {
        while (true) {
            delay(REFRESH_MILLIS)
            try {
                load()
            } catch (_: ServerException) {
                continue
            }
        }
    }

    fun scan() = launchCall {
        val candidates = api.scanSensors()
        state.update { it.copy(candidates = candidates) }
    }

    fun add(candidate: SensorCandidateDto, name: String) = launchCall {
        api.addSensor(candidate.address, name.trim().take(SensorLimits.MAX_NAME_LENGTH), candidate.kind)
        state.update { current -> current.copy(candidates = current.candidates?.filterNot { it.address == candidate.address }) }
        changed()
    }

    fun rename(address: String, name: String) {
        if (name.isBlank()) return
        launchCall {
            api.renameSensor(address, name.trim().take(SensorLimits.MAX_NAME_LENGTH))
            changed()
        }
    }

    fun remove(address: String) = launchCall {
        api.removeSensor(address)
        changed()
    }

    private suspend fun changed() {
        load()
        repository.refreshSensors()
    }

    private suspend fun load() {
        val sensors = api.sensors()
        state.update { it.copy(sensors = sensors) }
    }

    private companion object {
        const val REFRESH_MILLIS = 10_000L
    }
}
