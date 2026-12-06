package com.wafflehq.lightdeck.ui.heating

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
    val searching: Boolean = false,
    val searched: Boolean = false,
    val candidates: List<TrvCandidate> = emptyList(),
    val pairingAddress: String? = null,
    val status: ValveStatusDto? = null,
    val pendingTarget: Double? = null,
    val temperatureOffset: Double? = null,
    val batteryPercent: Int? = null,
    val runningOperations: Int = 0,
    val failure: TrvFailure? = null,
    val scanFailure: TrvFailure? = null,
) {
    val device: TrvDevice? get() = selected?.device
    val shownFailure: TrvFailure? get() = failure ?: scanFailure
    val busy: Boolean get() = runningOperations > 0
    val shownTarget: Double? get() = pendingTarget ?: status?.targetCelsius
}

@HiltViewModel
class HeatingViewModel @Inject constructor(
    private val radio: TrvRadio,
    private val client: ThermostatClient,
    private val settings: TrvSettingsRepository,
    private val directory: ThermostatDirectory,
    private val api: HomeServerApi,
) : ViewModel() {

    private val state = MutableStateFlow(HeatingUiState())
    val uiState: StateFlow<HeatingUiState> = state.asStateFlow()

    private val scanAttempt = MutableStateFlow(0)
    private var searchJob: Job? = null
    private var targetDelayJob: Job? = null
    private var targetRevision = 0
    private var pairedStatus: Pair<String, ValveStatusDto>? = null

    init {
        viewModelScope.launch {
            directory.sources.collect { sources -> state.update { it.copy(usesServer = sources.server) } }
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
                            temperatureOffset = serverStatus?.temperatureOffset,
                            batteryPercent = serverStatus?.batteryPercent,
                            scanFailure = null,
                        )
                    }
                }
            }
        }
    }

    suspend fun watch() {
        var entering = true
        try {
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
                state.update { it.copy(batteryPercent = battery) }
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
            api.scanValves().map { TrvCandidate(it.address, it.name, it.rssi ?: 0, it.likelyValve) }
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

    fun refresh() {
        if (state.value.scanFailure != null) scanAttempt.update { it + 1 }
        readStatus()
    }

    fun warmer() = changeTarget(TrvTemperature::warmer)

    fun colder() = changeTarget(TrvTemperature::colder)

    fun toggleBoost() {
        val active = state.value.status?.boostActive ?: return
        execute { if (active) client.stopBoost(it) else client.startBoost(it, BOOST_SECONDS) }
    }

    fun loadCalibration() = executeCalibration { client.readCalibration(it) }

    fun setTemperatureOffset(celsius: Double) = executeCalibration { client.setTemperatureOffset(it, celsius) }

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

    private fun changeTarget(change: (Double) -> Double) {
        val current = state.value.shownTarget ?: return
        val target = change(current)
        state.update { it.copy(pendingTarget = target) }
        val revision = ++targetRevision
        targetDelayJob?.cancel()
        targetDelayJob = viewModelScope.launch {
            delay(TARGET_DEBOUNCE_MS)
            execute(sentRevision = revision) { client.setTarget(it, target) }
        }
    }

    private fun execute(sentRevision: Int? = null, operation: suspend (String) -> ValveStatusDto) =
        perform(sentRevision) { address ->
            val status = operation(address)
            return@perform { current: HeatingUiState -> current.copy(status = status) }
        }

    private fun executeCalibration(operation: suspend (String) -> ValveCalibration) =
        perform(sentRevision = null) { address ->
            val calibration = operation(address)
            return@perform { current: HeatingUiState ->
                current.copy(status = calibration.status, temperatureOffset = calibration.offsetCelsius)
            }
        }

    private fun perform(sentRevision: Int?, operation: suspend (String) -> (HeatingUiState) -> HeatingUiState) {
        val address = state.value.device?.address ?: return
        state.update { it.copy(runningOperations = it.runningOperations + 1) }
        viewModelScope.launch {
            try {
                val apply = operation(address)
                state.update { if (it.device?.address == address) apply(it).copy(failure = null) else it }
            } catch (error: ValveException) {
                if (state.value.device?.address == address) fail(error)
            } finally {
                state.update {
                    it.copy(
                        runningOperations = it.runningOperations - 1,
                        pendingTarget = if (sentRevision == targetRevision) null else it.pendingTarget,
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
        const val TARGET_DEBOUNCE_MS = 900L
        const val BOOST_SECONDS = 1_800
        const val MAX_NAME_LENGTH = 60
    }
}
