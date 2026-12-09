package com.wafflehq.lightdeck.ui.heating

import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.lightdeck.data.trv.HeatingLocks
import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.homeserver.shared.model.HeatingMode
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveCalibration
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.data.trv.Thermostat
import com.wafflehq.lightdeck.data.trv.ThermostatClient
import com.wafflehq.lightdeck.data.trv.ThermostatDirectory
import com.wafflehq.lightdeck.data.trv.toValveException
import com.wafflehq.lightdeck.data.trv.TrvRadio
import com.wafflehq.lightdeck.data.trv.TrvScanMode
import com.wafflehq.lightdeck.data.trv.TrvSettingsRepository
import com.wafflehq.homeserver.core.valve.BthomeBatteryParser
import com.wafflehq.lightdeck.domain.trv.TrvCandidate
import com.wafflehq.lightdeck.domain.trv.TrvCandidates
import com.wafflehq.lightdeck.domain.trv.TrvDevice
import com.wafflehq.lightdeck.domain.trv.TrvTemperature
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

data class TrvFailure(val error: ValveError, val detail: String? = null)

data class HeatingUiState(
    val loading: Boolean = true,
    val thermostats: List<Thermostat> = emptyList(),
    val selected: Thermostat? = null,
    val usesServer: Boolean = false,
    val usesPhone: Boolean = true,
    val searching: Boolean = false,
    val searched: Boolean = false,
    val candidates: List<TrvCandidate> = emptyList(),
    val pairingAddress: String? = null,
    val status: ValveStatusDto? = null,
    val pendingTarget: Double? = null,
    val temperatureOffset: Double? = null,
    val batteryPercent: Int? = null,
    val runningOperations: Int = 0,
    val valveCalibrationStarted: Boolean = false,
    val clockSynced: Boolean = false,
    val pendingStage: HeatingStage? = null,
    val comfortTarget: Double? = null,
    val failure: TrvFailure? = null,
    val scanFailure: TrvFailure? = null,
    val lockedBy: List<String> = emptyList(),
    val roomSensors: List<SensorDto> = emptyList(),
    val contactSensors: List<SensorDto> = emptyList(),
) {
    val locked: Boolean get() = lockedBy.isNotEmpty()
    val canPairPhone: Boolean get() = usesPhone && selected?.onServer == true && !selected.onPhone
    val externalSensor: String? get() = selected?.serverValve?.externalSensor
    val effectiveCelsius: Double? get() = selected?.serverValve?.externalCelsius ?: status?.currentCelsius
    val device: TrvDevice? get() = selected?.device
    val shownFailure: TrvFailure? get() = failure ?: scanFailure
    val busy: Boolean get() = runningOperations > 0
    val shownTarget: Double? get() = pendingTarget ?: status?.targetCelsius
    val mode: HeatingMode?
        get() = when {
            pendingStage != null -> HeatingMode.STAGE
            pendingTarget != null -> HeatingMode.TEMPERATURE
            else -> status?.mode
        }
    val shownStage: HeatingStage? get() = pendingStage ?: status?.stage.takeIf { pendingTarget == null }
}

@HiltViewModel
class HeatingViewModel @Inject constructor(
    private val radio: TrvRadio,
    private val client: ThermostatClient,
    private val settings: TrvSettingsRepository,
    private val directory: ThermostatDirectory,
    private val api: HomeServerApi,
    private val locks: HeatingLocks,
) : ViewModel() {

    private val state = MutableStateFlow(HeatingUiState())
    val uiState: StateFlow<HeatingUiState> = state.asStateFlow()

    private val scanAttempt = MutableStateFlow(0)
    private var searchJob: Job? = null
    private var targetDelayJob: Job? = null
    private var valveFollowUpJob: Job? = null
    private var minimumResetPending = false
    private var targetRevision = 0
    private var pairedStatus: Pair<String, ValveStatusDto>? = null

    init {
        viewModelScope.launch {
            directory.sources.collect { sources ->
                state.update { it.copy(usesServer = sources.server, usesPhone = sources.phone) }
                loadRoomSensors(sources.server)
            }
        }
        viewModelScope.launch {
            directory.refresh()
            combine(directory.thermostats, directory.selected) { list, selected -> list to selected }.collect { (list, selected) ->
                val serverStatus = selected?.serverValve
                state.update {
                    if (it.device?.address == selected?.device?.address) {
                        it.copy(
                            loading = false,
                            thermostats = list,
                            selected = selected,
                            status = it.status ?: serverStatus?.status,
                            batteryPercent = serverStatus?.batteryPercent ?: it.batteryPercent,
                        )
                    } else {
                        it.copy(
                            loading = false,
                            thermostats = list,
                            selected = selected,
                            status = serverStatus?.status ?: pairedStatus?.takeIf { it.first == selected?.device?.address }?.second,
                            pendingTarget = null,
                            pendingStage = null,
                            comfortTarget = null,
                            temperatureOffset = serverStatus?.temperatureOffset,
                            batteryPercent = serverStatus?.batteryPercent,
                            valveCalibrationStarted = false,
                            clockSynced = false,
                            scanFailure = null,
                            lockedBy = serverStatus?.lockedBy.orEmpty(),
                        )
                    }
                }
                selected?.let {
                    restoreMemory(it)
                    refreshLocks(it.device.address)
                }
            }
        }
    }

    private suspend fun restoreMemory(thermostat: Thermostat) {
        val address = thermostat.device.address
        val serverBattery = thermostat.serverValve?.batteryPercent
        if (serverBattery != null && serverBattery != client.lastBattery(address)) {
            client.reportBattery(address, serverBattery)
        }
        val battery = client.lastBattery(address)
        val comfort = client.comfortTarget(address)
        state.update {
            if (it.device?.address != address) it else it.copy(batteryPercent = it.batteryPercent ?: battery, comfortTarget = comfort)
        }
    }

    private suspend fun refreshLocks(address: String) {
        val active = locks.active(address)
        state.update { if (it.device?.address == address) it.copy(lockedBy = active) else it }
    }

    private suspend fun loadRoomSensors(usesServer: Boolean) {
        val sensors = try {
            if (usesServer) api.sensors() else emptyList()
        } catch (_: ServerException) {
            emptyList()
        }
        state.update {
            it.copy(
                roomSensors = sensors.filter { sensor -> sensor.kind == SensorKind.CLIMATE },
                contactSensors = sensors.filter { sensor -> sensor.kind == SensorKind.CONTACT },
            )
        }
    }

    suspend fun keepClimateFresh() {
        while (true) {
            delay(CLIMATE_REFRESH_MS)
            refreshClimate()
        }
    }

    suspend fun refreshClimate() {
        if (!state.value.usesServer) return
        loadRoomSensors(true)
        if (!directory.refresh()) return
        val selected = directory.selectedNow() ?: return
        if (selected.onPhone || state.value.busy) return
        val status = selected.serverValve?.status ?: return
        state.update { if (it.device?.address == selected.device.address) it.copy(status = status) else it }
    }

    fun setExternalSensor(sensorAddress: String?) {
        perform(sentRevision = null) { address ->
            directory.update(serverCall { api.setExternalSensor(address, sensorAddress) })
            return@perform { current: HeatingUiState -> current }
        }
    }

    suspend fun watch() {
        var entering = true
        try {
            loadRoomSensors(state.value.usesServer)
            state.map { it.device?.address }.distinctUntilChanged().collectLatest { address ->
                if (address == null) {
                    entering = false
                    return@collectLatest
                }
                if (entering || state.value.status == null) readStatus()
                entering = false
                if (state.value.selected?.onPhone == true) scanAttempt.collectLatest { listenForBattery(address) }
            }
        } finally {
            stopSearch()
        }
    }

    private suspend fun listenForBattery(address: String) {
        state.update { it.copy(scanFailure = null) }
        try {
            radio.scan(TrvScanMode.MONITORING).collect { advertisement ->
                if (advertisement.address != address) return@collect
                val battery = advertisement.bthomeData?.let(BthomeBatteryParser::batteryPercent) ?: return@collect
                if (battery == state.value.batteryPercent) return@collect
                state.update { it.copy(batteryPercent = battery) }
                client.reportBattery(address, battery)
            }
        } catch (error: ValveException) {
            state.update { it.copy(scanFailure = TrvFailure(error.error, error.detail)) }
        }
    }

    fun select(address: String) {
        viewModelScope.launch { directory.select(address) }
    }

    fun startSearch() {
        searchJob?.cancel()
        state.update { it.copy(searching = true, searched = false, candidates = emptyList(), failure = null) }
        searchJob = viewModelScope.launch {
            if (state.value.usesServer && searchOnServer()) return@launch
            val completed = try {
                withTimeoutOrNull(SEARCH_DURATION_MS) {
                    radio.scan(TrvScanMode.DISCOVERY).collect { advertisement ->
                        state.update { it.copy(candidates = TrvCandidates.merge(it.candidates, advertisement)) }
                    }
                }
                true
            } catch (error: ValveException) {
                fail(error)
                false
            }
            state.update { it.copy(searching = false, searched = completed) }
        }
    }

    private suspend fun searchOnServer(): Boolean {
        val candidates = try {
            api.scanValves().map { TrvCandidate(it.address, it.name, it.rssi, it.likelyValve) }
        } catch (error: ServerException) {
            if (directory.sources.first().phone && error.code == ServerException.NETWORK) return false
            fail(error.toValveException())
            state.update { it.copy(searching = false) }
            return true
        }
        state.update {
            it.copy(searching = false, searched = true, candidates = candidates.sortedByDescending(TrvCandidate::isThermostat))
        }
        return true
    }

    fun stopSearch() {
        searchJob?.cancel()
        state.update { it.copy(searching = false) }
    }

    fun pair(candidate: TrvCandidate) {
        if (state.value.pairingAddress != null) return
        stopSearch()
        state.update { it.copy(pairingAddress = candidate.address, failure = null) }
        viewModelScope.launch {
            val name = (candidate.name ?: candidate.address).take(MAX_NAME_LENGTH)
            try {
                if (state.value.usesServer) {
                    directory.update(serverCall { api.addValve(candidate.address, name) })
                } else {
                    radio.bond(candidate.address)
                    pairedStatus = candidate.address to client.verifyOnPhone(candidate.address)
                    settings.save(TrvDevice(candidate.address, name))
                }
                directory.select(candidate.address)
                state.update { it.copy(candidates = emptyList(), searched = false) }
                client.deviceChanged()
            } catch (error: ValveException) {
                fail(error)
            } finally {
                state.update { it.copy(pairingAddress = null) }
            }
        }
    }

    fun pairPhone() {
        val device = state.value.takeIf { it.canPairPhone && it.pairingAddress == null }?.device ?: return
        state.update { it.copy(pairingAddress = device.address, failure = null) }
        viewModelScope.launch {
            try {
                withTimeoutOrNull(SEARCH_DURATION_MS) {
                    radio.scan(TrvScanMode.DISCOVERY).first { it.address.equals(device.address, ignoreCase = true) }
                } ?: throw ValveException(ValveError.UNREACHABLE)
                radio.bond(device.address)
                client.verifyOnPhone(device.address)
                settings.save(device)
                client.deviceChanged()
                scanAttempt.update { it + 1 }
            } catch (error: ValveException) {
                fail(error)
            } finally {
                state.update { it.copy(pairingAddress = null) }
            }
        }
    }

    fun refresh() {
        if (state.value.scanFailure != null) scanAttempt.update { it + 1 }
        readStatus()
    }

    fun warmer() = changeTarget(TrvTemperature::warmer) { state.value.comfortTarget ?: TrvTemperature.DEFAULT_CELSIUS }

    fun colder() = changeTarget(TrvTemperature::colder) { TrvTemperature.MIN_CELSIUS }

    fun selectStage(stage: HeatingStage) {
        if (state.value.device == null) return
        targetDelayJob?.cancel()
        valveFollowUpJob?.cancel()
        minimumResetPending = false
        state.update { it.copy(pendingStage = stage, pendingTarget = null) }
        val command = execute(sentRevision = ++targetRevision) { client.setStage(it, stage) } ?: return
        follow(command) { stage.isReachedBy(it) }
    }

    private fun follow(command: Job, arrived: (Int) -> Boolean) {
        valveFollowUpJob = viewModelScope.launch {
            command.join()
            followValve(arrived)
        }
    }

    private suspend fun followValve(arrived: (Int) -> Boolean) {
        val address = state.value.device?.address ?: return
        for (pause in VALVE_FOLLOW_UP_DELAYS_MS) {
            if (state.value.failure != null) return
            delay(pause)
            if (state.value.device?.address != address) return
            readStatus()?.join()
            val position = state.value.status?.valvePercent ?: continue
            if (arrived(position)) return
        }
    }

    fun toggleBoost() {
        val active = state.value.status?.boostActive ?: return
        execute { if (active) client.stopBoost(it) else client.startBoost(it, BOOST_SECONDS) }
    }

    fun loadCalibration() = executeCalibration { client.readCalibration(it) }

    fun setTemperatureOffset(celsius: Double) = executeCalibration { client.setTemperatureOffset(it, celsius) }

    fun calibrateValve() {
        state.update { it.copy(valveCalibrationStarted = false) }
        perform(sentRevision = null) { address ->
            val status = client.calibrateValve(address)
            return@perform { current: HeatingUiState -> current.copy(status = status, valveCalibrationStarted = true) }
        }
    }

    fun syncClock() {
        state.update { it.copy(clockSynced = false) }
        perform(sentRevision = null) { address ->
            val status = client.syncClock(address)
            return@perform { current: HeatingUiState -> current.copy(status = status, clockSynced = true) }
        }
    }

    private fun readStatus() = execute { client.readStatus(it) }

    fun rename(name: String) {
        val thermostat = state.value.selected ?: return
        val trimmed = name.trim().take(MAX_NAME_LENGTH).ifEmpty { return }
        viewModelScope.launch {
            try {
                if (thermostat.onServer) directory.update(serverCall { api.renameValve(thermostat.device.address, trimmed) })
                if (thermostat.onPhone) settings.save(thermostat.device.copy(name = trimmed))
                client.deviceChanged()
            } catch (error: ValveException) {
                fail(error)
            }
        }
    }

    fun remove() {
        val thermostat = state.value.selected ?: return
        targetDelayJob?.cancel()
        state.update { it.copy(failure = null) }
        viewModelScope.launch {
            try {
                if (thermostat.onServer) {
                    serverCall { api.removeValve(thermostat.device.address) }
                    directory.drop(thermostat.device.address)
                }
                if (thermostat.onPhone) settings.clear()
                client.forget()
            } catch (error: ValveException) {
                fail(error)
            }
        }
    }

    private suspend fun <T> serverCall(call: suspend () -> T): T = try {
        call()
    } catch (error: ServerException) {
        throw error.toValveException()
    }

    fun permissionDenied() {
        state.update { it.copy(failure = TrvFailure(ValveError.PERMISSION_MISSING)) }
    }

    private fun changeTarget(change: (Double) -> Double, leaveModeTo: () -> Double) {
        val mode = state.value.mode
        val target = if (mode == null || mode == HeatingMode.TEMPERATURE) {
            change(state.value.shownTarget ?: return)
        } else {
            leaveModeTo()
        }
        if (mode != null && mode != HeatingMode.TEMPERATURE) minimumResetPending = true
        state.update { it.copy(pendingTarget = target, pendingStage = null) }
        val revision = ++targetRevision
        targetDelayJob?.cancel()
        valveFollowUpJob?.cancel()
        targetDelayJob = viewModelScope.launch {
            delay(TARGET_DEBOUNCE_MS)
            val command = execute(sentRevision = revision) { client.setTarget(it, target) } ?: return@launch
            if (!minimumResetPending) return@launch
            command.join()
            minimumResetPending = false
            val previous = state.value.status?.valvePercent
            follow(command) { it != previous }
        }
    }

    private fun execute(sentRevision: Int? = null, operation: suspend (String) -> ValveStatusDto) =
        perform(sentRevision) { address ->
            val status = operation(address)
            return@perform { current: HeatingUiState -> current.copy(status = status) }
        }

    private fun executeCalibration(operation: suspend (String) -> ValveCalibration) {
        perform(sentRevision = null) { address ->
            val calibration = operation(address)
            return@perform { current: HeatingUiState ->
                current.copy(status = calibration.status, temperatureOffset = calibration.offsetCelsius)
            }
        }
    }

    private fun perform(sentRevision: Int?, operation: suspend (String) -> (HeatingUiState) -> HeatingUiState): Job? {
        val address = state.value.device?.address ?: return null
        state.update { it.copy(runningOperations = it.runningOperations + 1) }
        return viewModelScope.launch {
            try {
                val apply = operation(address)
                val comfort = client.comfortTarget(address)
                state.update {
                    if (it.device?.address == address) apply(it).copy(failure = null, comfortTarget = comfort) else it
                }
            } catch (error: ValveException) {
                if (state.value.device?.address == address) fail(error)
            } finally {
                viewModelScope.launch { refreshLocks(address) }
                state.update {
                    it.copy(
                        runningOperations = it.runningOperations - 1,
                        pendingTarget = if (sentRevision == targetRevision) null else it.pendingTarget,
                        pendingStage = if (sentRevision == targetRevision) null else it.pendingStage,
                    )
                }
            }
        }
    }

    private fun fail(error: ValveException) {
        state.update { it.copy(failure = TrvFailure(error.error, error.detail)) }
    }

    companion object {
        const val SEARCH_DURATION_MS = 30_000L
        const val CLIMATE_REFRESH_MS = 30_000L
        const val TARGET_DEBOUNCE_MS = 900L
        val VALVE_FOLLOW_UP_DELAYS_MS = listOf(3_000L, 7_000L, 15_000L, 30_000L)
        const val BOOST_SECONDS = 1_800
        const val MAX_NAME_LENGTH = 60
    }
}
