package com.wafflehq.lightdeck.ui.sensors

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wafflehq.lightdeck.data.repository.HomeRepository
import com.wafflehq.lightdeck.data.repository.HomeState
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.domain.model.DeviceBattery
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.model.LightLevelReading
import com.wafflehq.lightdeck.domain.model.MotionSensor
import com.wafflehq.lightdeck.domain.model.TemperatureReading
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.merge
import com.wafflehq.homeserver.shared.model.MotionSensorDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.lightdeck.data.repository.toHueError
import javax.inject.Inject

data class SensorDevice(
    val deviceId: String,
    val name: String,
    val motion: MotionSensor?,
    val temperature: TemperatureReading?,
    val lightLevel: LightLevelReading?,
    val battery: DeviceBattery?,
    val settings: MotionSensorDto? = null,
)

sealed interface SensorsUiState {
    data object Loading : SensorsUiState

    data object NotConfigured : SensorsUiState

    data class Failed(val error: HueError) : SensorsUiState

    data class Ready(val sensors: List<SensorDevice>, val batteries: List<DeviceBattery>) : SensorsUiState
}

@HiltViewModel
class SensorsViewModel @Inject constructor(
    private val home: HomeRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    val uiState: StateFlow<SensorsUiState> = home.state.map { state ->
        when (state) {
            HomeState.Loading -> SensorsUiState.Loading
            HomeState.NotConfigured -> SensorsUiState.NotConfigured
            is HomeState.Failed -> SensorsUiState.Failed(state.error)
            is HomeState.Ready -> {
                val snapshot = state.snapshot
                val motionByDevice = snapshot.motionSensors.associateBy { it.deviceId }
                val temperatureByDevice = snapshot.temperatures.associateBy { it.deviceId }
                val lightByDevice = snapshot.lightLevels.associateBy { it.deviceId }
                val batteryByDevice = snapshot.batteries.associateBy { it.deviceId }
                val detailsById = snapshot.details.motionSensors.associateBy { it.id }
                val sensorDevices = (motionByDevice.keys + temperatureByDevice.keys + lightByDevice.keys).distinct()
                SensorsUiState.Ready(
                    sensors = sensorDevices.map { id ->
                        SensorDevice(
                            deviceId = id,
                            name = motionByDevice[id]?.name ?: temperatureByDevice[id]?.name ?: lightByDevice[id]?.name.orEmpty(),
                            motion = motionByDevice[id],
                            temperature = temperatureByDevice[id],
                            lightLevel = lightByDevice[id],
                            battery = batteryByDevice[id],
                            settings = motionByDevice[id]?.let { detailsById[it.id] },
                        )
                    },
                    batteries = snapshot.batteries.filter { it.deviceId !in sensorDevices },
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), SensorsUiState.Loading)

    private val updateErrors = MutableSharedFlow<HueError>(extraBufferCapacity = 1)

    val errors: Flow<HueError> = merge(home.errors, updateErrors)

    fun setMotionEnabled(sensor: MotionSensor, enabled: Boolean) = home.setMotionEnabled(sensor.id, enabled)

    fun updateMotionSensor(id: String, update: MotionSensorSettingsDto) {
        viewModelScope.launch {
            try {
                home.updateMotionSensor(id, update)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                updateErrors.emit(error.toHueError())
            }
        }
    }

    suspend fun autoRefresh() = home.autoRefresh(settings.pollIntervalSeconds)

    fun refresh() {
        viewModelScope.launch { home.refresh() }
    }

    private companion object {
        const val STOP_TIMEOUT = 5_000L
    }
}
