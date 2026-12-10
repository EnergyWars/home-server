package com.wafflehq.lightdeck.testutil

import com.wafflehq.homeserver.shared.alexa.AlexaConfigDto
import com.wafflehq.homeserver.shared.alexa.AlexaStateDto
import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.model.HeatingLockStatusDto
import com.wafflehq.homeserver.shared.model.SensorCandidateDto
import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorHistoryReportDto
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.homeserver.shared.model.BridgeStatusDto
import com.wafflehq.homeserver.shared.model.DiscoveredBridgeDto
import com.wafflehq.homeserver.shared.model.EventPageDto
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.homeserver.shared.model.HistoryResolution
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightHistoryReportDto
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.homeserver.shared.model.ServerSettingsDto
import com.wafflehq.homeserver.shared.model.ServerStatusDto
import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.homeserver.shared.model.ValveCandidateDto
import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.homeserver.shared.model.ValveHistoryReportDto
import com.wafflehq.homeserver.shared.model.ValveIssue
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.routine.RoutineIssue
import com.wafflehq.homeserver.shared.routine.RoutineRunDto

class FakeHomeServerApi : HomeServerApi {
    val calls = mutableListOf<String>()
    val failures = mutableMapOf<String, Exception>()

    var status: ServerStatusDto = ServerTestData.status
    var serverSettings: ServerSettingsDto = ServerTestData.settings
    var bridgeStatus: BridgeStatusDto = ServerTestData.status.bridge
    var discovered: List<DiscoveredBridgeDto> = listOf(DiscoveredBridgeDto("001788fffe000000", "192.0.2.10"))
    var snapshot: HomeSnapshotDto = ServerTestData.snapshot
    var valveList: List<ValveDto> = listOf(ServerTestData.valve)
    var candidates: List<ValveCandidateDto> = listOf(ServerTestData.candidate)
    var routineList: List<RoutineDto> = listOf(ServerTestData.routine)
    var issues: List<RoutineIssue> = emptyList()
    var runResult: RoutineRunDto = RoutineRunDto(routineId = "r1", started = true)
    var onRunRoutine: (String) -> Unit = {}
    var eventPages: MutableList<EventPageDto> = mutableListOf(EventPageDto(ServerTestData.events))
    val lightCommands = mutableListOf<Pair<String, LightCommandDto>>()
    val groupCommands = mutableListOf<Pair<String, LightCommandDto>>()
    val sensorUpdates = mutableListOf<Pair<String, MotionSensorSettingsDto>>()
    val savedRoutines = mutableListOf<RoutineDto>()
    val eventQueries = mutableListOf<Triple<Long?, Int, EventSource?>>()
    var lightReport: LightHistoryReportDto = ServerTestData.lightHistory
    var valveReport: ValveHistoryReportDto = ServerTestData.valveHistory
    val historyQueries = mutableListOf<Triple<Long, Long, HistoryResolution>>()
    var sensorList: List<SensorDto> = emptyList()
    var sensorError: ServerException? = null
    var sensorCandidates: List<SensorCandidateDto> = listOf(ServerTestData.sensorCandidate)
    var lockList: List<HeatingLockDto> = emptyList()
    var activeLockIds: Set<String> = emptySet()
    var sensorReport: SensorHistoryReportDto = ServerTestData.sensorHistory
    val savedLocks = mutableListOf<HeatingLockDto>()
    var alexaState = AlexaStateDto(AlexaConfigDto(), listening = true, port = 80, bridgeId = "02AABBFFFECCDDEE")
    val savedAlexa = mutableListOf<AlexaConfigDto>()
    var variableList: List<VariableDto> = emptyList()
    val savedVariables = mutableListOf<List<VariableDto>>()

    private fun record(name: String, vararg args: Any?) {
        calls += if (args.isEmpty()) name else "$name(${args.joinToString(",")})"
        failures[name]?.let { throw it }
    }

    private fun valve(address: String) = valveList.first { it.address == address }

    override suspend fun status() = status.also { record("status") }
    override suspend fun settings() = serverSettings.also { record("settings") }
    override suspend fun saveSettings(settings: ServerSettingsDto): ServerSettingsDto {
        record("saveSettings", settings)
        serverSettings = settings
        return settings
    }

    override suspend fun bridge() = bridgeStatus.also { record("bridge") }
    override suspend fun discoverBridges() = discovered.also { record("discoverBridges") }
    override suspend fun pairBridge(host: String) = bridgeStatus.also { record("pairBridge", host) }
    override suspend fun useAppKey(host: String, appKey: String) = bridgeStatus.also { record("useAppKey", host, appKey) }
    override suspend fun forgetBridge(): BridgeStatusDto {
        record("forgetBridge")
        bridgeStatus = BridgeStatusDto(configured = false)
        return bridgeStatus
    }

    override suspend fun snapshot() = snapshot.also { record("snapshot") }
    override suspend fun setLight(id: String, command: LightCommandDto) {
        record("setLight", id)
        lightCommands += id to command
    }

    override suspend fun setGroup(id: String, command: LightCommandDto) {
        record("setGroup", id)
        groupCommands += id to command
    }

    override suspend fun recallScene(id: String, brightness: Double?) = record("recallScene", id)
    override suspend fun updateMotionSensor(id: String, settings: MotionSensorSettingsDto) {
        record("updateMotionSensor", id)
        sensorUpdates += id to settings
    }

    override suspend fun valves() = valveList.also { record("valves") }
    override suspend fun scanValves() = candidates.also { record("scanValves") }
    override suspend fun addValve(address: String, name: String): ValveDto {
        record("addValve", address, name)
        return ValveDto(address, name).also { valveList = valveList + it }
    }

    override suspend fun renameValve(address: String, name: String): ValveDto {
        record("renameValve", address, name)
        return valve(address).copy(name = name)
    }

    override suspend fun removeValve(address: String) {
        record("removeValve", address)
        valveList = valveList.filterNot { it.address == address }
    }

    override suspend fun refreshValve(address: String) = valve(address).also { record("refreshValve", address) }
    override suspend fun setValveTarget(address: String, celsius: Double): ValveDto {
        record("setValveTarget", address, celsius)
        return valve(address).let { it.copy(status = it.status?.copy(targetCelsius = celsius)) }
    }

    override suspend fun setValveStage(address: String, stage: Int): ValveDto {
        record("setValveStage", address, stage)
        val percent = HeatingStage.ofLevel(stage)?.valvePercent
        return valve(address).let { it.copy(status = it.status?.copy(targetCelsius = 4.0, minValvePercent = percent)) }
    }

    override suspend fun startBoost(address: String, seconds: Int): ValveDto {
        record("startBoost", address, seconds)
        return valve(address).let { it.copy(status = it.status?.copy(boostActive = true)) }
    }

    override suspend fun stopBoost(address: String): ValveDto {
        record("stopBoost", address)
        return valve(address).let { it.copy(status = it.status?.copy(boostActive = false)) }
    }

    override suspend fun readOffset(address: String) = valve(address).also { record("readOffset", address) }
    override suspend fun setOffset(address: String, offset: Double): ValveDto {
        record("setOffset", address, offset)
        return valve(address).copy(temperatureOffset = offset)
    }

    override suspend fun syncValveClock(address: String) = valve(address).also { record("syncValveClock", address) }

    override suspend fun calibrateValve(address: String): ValveDto {
        record("calibrateValve", address)
        return valve(address).let { dto -> dto.copy(status = dto.status?.let { it.copy(issues = it.issues - ValveIssue.NOT_CALIBRATED) }) }
    }

    override suspend fun sensors(): List<SensorDto> {
        sensorError?.let { throw it }
        return sensorList.also { record("sensors") }
    }
    override suspend fun scanSensors() = sensorCandidates.also { record("scanSensors") }
    override suspend fun addSensor(address: String, name: String, kind: SensorKind): SensorDto {
        record("addSensor", address, name, kind)
        return SensorDto(address, name, kind).also { sensorList = sensorList + it }
    }

    override suspend fun renameSensor(address: String, name: String): SensorDto {
        record("renameSensor", address, name)
        sensorList = sensorList.map { if (it.address == address) it.copy(name = name) else it }
        return sensorList.first { it.address == address }
    }

    override suspend fun removeSensor(address: String) {
        record("removeSensor", address)
        sensorList = sensorList.filterNot { it.address == address }
    }

    override suspend fun setExternalSensor(valveAddress: String, sensorAddress: String?): ValveDto {
        record("setExternalSensor", valveAddress, sensorAddress)
        return valve(valveAddress).copy(externalSensor = sensorAddress)
    }

    override suspend fun heatingLocks() = lockList.also { record("heatingLocks") }
    override suspend fun heatingLockStatus(): HeatingLockStatusDto {
        record("heatingLockStatus")
        return HeatingLockStatusDto(lockList.filter { it.id in activeLockIds })
    }

    override suspend fun createHeatingLock(lock: HeatingLockDto): HeatingLockDto {
        record("createHeatingLock")
        savedLocks += lock
        return lock.copy(id = "created").also { lockList = lockList + it }
    }

    override suspend fun updateHeatingLock(lock: HeatingLockDto): HeatingLockDto {
        record("updateHeatingLock", lock.id)
        savedLocks += lock
        lockList = lockList.map { if (it.id == lock.id) lock else it }
        return lock
    }

    override suspend fun deleteHeatingLock(id: String) {
        record("deleteHeatingLock", id)
        lockList = lockList.filterNot { it.id == id }
    }

    override suspend fun alexa() = alexaState.also { record("alexa") }

    override suspend fun saveAlexa(config: AlexaConfigDto): AlexaStateDto {
        record("saveAlexa")
        savedAlexa += config
        var next = alexaState.config.devices.maxOfOrNull { it.id } ?: 0
        val devices = config.devices.map { if (it.id > 0) it else it.copy(id = ++next) }
        return alexaState.copy(config = config.copy(devices = devices)).also { alexaState = it }
    }

    override suspend fun variables() = variableList.also { record("variables") }

    override suspend fun saveVariables(variables: List<VariableDto>): List<VariableDto> {
        record("saveVariables")
        savedVariables += variables
        return variables.map { it.copy(name = it.name.trim()) }.also { variableList = it }
    }

    override suspend fun sensorHistory(from: Long, to: Long, resolution: HistoryResolution): SensorHistoryReportDto {
        record("sensorHistory", resolution)
        return sensorReport
    }

    override suspend fun routines() = routineList.also { record("routines") }
    override suspend fun routine(id: String) = routineList.first { it.id == id }.also { record("routine", id) }
    override suspend fun createRoutine(routine: RoutineDto): RoutineDto {
        record("createRoutine")
        savedRoutines += routine
        return routine.copy(id = "created")
    }

    override suspend fun updateRoutine(routine: RoutineDto): RoutineDto {
        record("updateRoutine", routine.id)
        savedRoutines += routine
        return routine
    }

    override suspend fun deleteRoutine(id: String) {
        record("deleteRoutine", id)
        routineList = routineList.filterNot { it.id == id }
    }

    override suspend fun validateRoutine(routine: RoutineDto) = issues.also { record("validateRoutine") }
    override suspend fun runRoutine(id: String) = runResult.also {
        record("runRoutine", id)
        onRunRoutine(id)
    }

    override suspend fun events(before: Long?, limit: Int, source: EventSource?): EventPageDto {
        record("events", before, source)
        eventQueries += Triple(before, limit, source)
        return if (eventPages.size > 1) eventPages.removeAt(0) else eventPages.first()
    }

    override suspend fun lightHistory(from: Long, to: Long, resolution: HistoryResolution): LightHistoryReportDto {
        record("lightHistory", resolution)
        historyQueries += Triple(from, to, resolution)
        return lightReport
    }

    override suspend fun valveHistory(from: Long, to: Long, resolution: HistoryResolution): ValveHistoryReportDto {
        record("valveHistory", resolution)
        return valveReport
    }
}
