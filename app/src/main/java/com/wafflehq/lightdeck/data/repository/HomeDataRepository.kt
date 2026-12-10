package com.wafflehq.lightdeck.data.repository

import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.ServerStatusDto
import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.data.sensor.SensorRegistry
import com.wafflehq.lightdeck.data.trv.ThermostatDirectory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class HomeData(
    val status: ServerStatusDto? = null,
    val snapshot: HomeSnapshotDto? = null,
    val valves: List<ValveDto>? = null,
    val sensors: List<SensorDto> = emptyList(),
    val variables: List<VariableDto> = emptyList(),
)

class HomeDataRepository(
    private val home: HomeRepository,
    private val directory: ThermostatDirectory,
    private val api: HomeServerApi,
    scope: CoroutineScope,
    private val registry: SensorRegistry,
) {
    private val status = MutableStateFlow<ServerStatusDto?>(null)

    private val sensors = MutableStateFlow<List<SensorDto>>(emptyList())

    private val variables = MutableStateFlow<List<VariableDto>>(emptyList())

    val data: StateFlow<HomeData> = combine(
        home.state, directory.thermostats, status, sensors, variables,
    ) { state, thermostats, status, sensors, variables ->
        HomeData(
            status = status,
            snapshot = (state as? HomeState.Ready)?.snapshot?.details,
            valves = thermostats.mapNotNull { it.serverValve },
            sensors = sensors,
            variables = variables,
        )
    }.stateIn(scope, SharingStarted.Eagerly, HomeData())

    suspend fun refreshAll() {
        status.value = try {
            api.status()
        } catch (_: ServerException) {
            null
        }
        refreshSensors()
        refreshVariables()
        home.refresh(userInitiated = true)
        directory.refresh()
    }

    suspend fun refreshSensors() {
        sensors.value = try {
            if (status.value == null) emptyList() else api.sensors().also { registry.replace(it) }
        } catch (_: ServerException) {
            emptyList()
        }
    }

    suspend fun refreshVariables() {
        variables.value = try {
            if (status.value == null) emptyList() else api.variables()
        } catch (_: ServerException) {
            emptyList()
        }
    }

    fun setVariables(list: List<VariableDto>) {
        variables.value = list
    }

    suspend fun tryRefreshAll(): Boolean {
        refreshAll()
        return home.state.value is HomeState.Ready
    }

    suspend fun setLight(id: String, command: LightCommandDto) = home.setLight(id, command)

    suspend fun setGroup(id: String, command: LightCommandDto) = home.setGroup(id, command)

    suspend fun recallScene(id: String, brightness: Double? = null) = home.recallScene(id, brightness)

    suspend fun updateMotionSensor(id: String, settings: MotionSensorSettingsDto) = home.updateMotionSensor(id, settings)

    fun clear() {
        status.value = null
        sensors.value = emptyList()
        variables.value = emptyList()
    }
}
