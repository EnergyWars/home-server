package com.wafflehq.lightdeck.data.api

import com.wafflehq.homeserver.shared.alexa.AlexaConfigDto
import com.wafflehq.homeserver.shared.alexa.AlexaStateDto
import com.wafflehq.homeserver.shared.model.BridgeStatusDto
import com.wafflehq.homeserver.shared.model.DiscoveredBridgeDto
import com.wafflehq.homeserver.shared.model.EventPageDto
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.model.HeatingLockStatusDto
import com.wafflehq.homeserver.shared.model.SensorCandidateDto
import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorHistoryReportDto
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.homeserver.shared.model.HistoryResolution
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightHistoryReportDto
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.homeserver.shared.model.ServerSettingsDto
import com.wafflehq.homeserver.shared.model.ServerStatusDto
import com.wafflehq.homeserver.shared.model.ValveCandidateDto
import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.homeserver.shared.model.ValveHistoryReportDto
import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.routine.RoutineIssue
import com.wafflehq.homeserver.shared.routine.RoutineRunDto

class ServerException(val code: String, val details: List<String> = emptyList(), cause: Throwable? = null) :
    Exception(code, cause) {
    companion object {
        const val NOT_CONNECTED = "app_not_connected"
        const val NETWORK = "app_network"
        const val INVALID_RESPONSE = "app_invalid_response"
    }
}

interface HomeServerApi {
    suspend fun status(): ServerStatusDto
    suspend fun settings(): ServerSettingsDto
    suspend fun saveSettings(settings: ServerSettingsDto): ServerSettingsDto

    suspend fun bridge(): BridgeStatusDto
    suspend fun discoverBridges(): List<DiscoveredBridgeDto>
    suspend fun pairBridge(host: String): BridgeStatusDto
    suspend fun useAppKey(host: String, appKey: String): BridgeStatusDto
    suspend fun forgetBridge(): BridgeStatusDto
    suspend fun snapshot(): HomeSnapshotDto
    suspend fun setLight(id: String, command: LightCommandDto)
    suspend fun setGroup(id: String, command: LightCommandDto)
    suspend fun recallScene(id: String, brightness: Double? = null)
    suspend fun updateMotionSensor(id: String, settings: MotionSensorSettingsDto)

    suspend fun valves(): List<ValveDto>
    suspend fun scanValves(): List<ValveCandidateDto>
    suspend fun addValve(address: String, name: String): ValveDto
    suspend fun renameValve(address: String, name: String): ValveDto
    suspend fun removeValve(address: String)
    suspend fun refreshValve(address: String): ValveDto
    suspend fun setValveTarget(address: String, celsius: Double): ValveDto
    suspend fun setValveStage(address: String, stage: Int): ValveDto
    suspend fun startBoost(address: String, seconds: Int): ValveDto
    suspend fun stopBoost(address: String): ValveDto
    suspend fun readOffset(address: String): ValveDto
    suspend fun setOffset(address: String, offset: Double): ValveDto
    suspend fun calibrateValve(address: String): ValveDto

    suspend fun syncValveClock(address: String): ValveDto

    suspend fun sensors(): List<SensorDto>
    suspend fun scanSensors(): List<SensorCandidateDto>
    suspend fun addSensor(address: String, name: String, kind: SensorKind): SensorDto
    suspend fun renameSensor(address: String, name: String): SensorDto
    suspend fun removeSensor(address: String)
    suspend fun setExternalSensor(valveAddress: String, sensorAddress: String?): ValveDto

    suspend fun heatingLocks(): List<HeatingLockDto>
    suspend fun heatingLockStatus(): HeatingLockStatusDto
    suspend fun createHeatingLock(lock: HeatingLockDto): HeatingLockDto
    suspend fun updateHeatingLock(lock: HeatingLockDto): HeatingLockDto
    suspend fun deleteHeatingLock(id: String)

    suspend fun sensorHistory(from: Long, to: Long, resolution: HistoryResolution): SensorHistoryReportDto

    suspend fun alexa(): AlexaStateDto
    suspend fun saveAlexa(config: AlexaConfigDto): AlexaStateDto

    suspend fun variables(): List<VariableDto>
    suspend fun saveVariables(variables: List<VariableDto>): List<VariableDto>

    suspend fun routines(): List<RoutineDto>
    suspend fun routine(id: String): RoutineDto
    suspend fun createRoutine(routine: RoutineDto): RoutineDto
    suspend fun updateRoutine(routine: RoutineDto): RoutineDto
    suspend fun deleteRoutine(id: String)
    suspend fun validateRoutine(routine: RoutineDto): List<RoutineIssue>
    suspend fun runRoutine(id: String): RoutineRunDto

    suspend fun events(before: Long? = null, limit: Int = DEFAULT_PAGE, source: EventSource? = null): EventPageDto

    suspend fun lightHistory(from: Long, to: Long, resolution: HistoryResolution): LightHistoryReportDto
    suspend fun valveHistory(from: Long, to: Long, resolution: HistoryResolution): ValveHistoryReportDto

    companion object {
        const val DEFAULT_PAGE = 50
    }
}
