package com.wafflehq.lightdeck.ui.blesensors

import androidx.lifecycle.viewModelScope
import com.wafflehq.homeserver.core.sensor.SensorParsers
import com.wafflehq.homeserver.core.sensor.ShellySensorClock
import com.wafflehq.homeserver.core.valve.ClockTime
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.shared.model.SensorCandidateDto
import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorLimits
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.data.connection.ConnectionMode
import com.wafflehq.lightdeck.data.repository.HomeDataRepository
import com.wafflehq.lightdeck.data.sensor.SensorRegistry
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.data.trv.TrvRadio
import com.wafflehq.lightdeck.data.trv.TrvScanMode
import com.wafflehq.lightdeck.data.trv.toBle
import com.wafflehq.lightdeck.ui.components.ServerViewModel
import com.wafflehq.lightdeck.ui.heating.TrvFailure
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

data class BleSensorsState(
    val sensors: List<SensorDto>? = null,
    val candidates: List<SensorCandidateDto>? = null,
    val serverUnreachable: Boolean = false,
    val phoneFailure: TrvFailure? = null,
    val settingClock: String? = null,
    val clockResult: Boolean? = null,
)

@HiltViewModel
class BleSensorsViewModel @Inject constructor(
    private val api: HomeServerApi,
    private val repository: HomeDataRepository,
    private val registry: SensorRegistry,
    private val radio: TrvRadio,
    private val settings: SettingsRepository,
) : ServerViewModel() {

    internal var now: () -> ClockTime = { ClockTime.system() }

    private val state = MutableStateFlow(BleSensorsState())
    val uiState: StateFlow<BleSensorsState> = state.asStateFlow()

    private var known = emptyList<SensorDto>()
    private val heard = HashMap<String, SensorDto>()
    private val listenAttempt = MutableStateFlow(0)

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

    suspend fun listen() {
        if (settings.connectionMode.first() == ConnectionMode.SERVER) return
        listenAttempt.collectLatest {
            state.update { it.copy(phoneFailure = null) }
            try {
                radio.scan(TrvScanMode.MONITORING).collect { advertisement ->
                    val address = advertisement.address.uppercase()
                    val sensor = known.firstOrNull { it.address.equals(address, ignoreCase = true) } ?: return@collect
                    val frame = SensorParsers.parse(sensor.kind, advertisement.toBle()) ?: return@collect
                    val previous = heard[address] ?: sensor
                    heard[address] = previous.copy(
                        reading = previous.reading.mergedWith(frame.reading),
                        rssi = advertisement.rssi,
                        lastSeen = Instant.now().toString(),
                    )
                    publish()
                }
            } catch (error: ValveException) {
                state.update { it.copy(phoneFailure = TrvFailure(error.error, error.detail)) }
            }
        }
    }

    fun setClock(address: String) {
        if (state.value.settingClock != null) return
        state.update { it.copy(settingClock = address, clockResult = null) }
        viewModelScope.launch {
            val success = try {
                radio.bond(address)
                ShellySensorClock(radio).set(address, now())
                true
            } catch (_: ValveException) {
                false
            }
            state.update { it.copy(settingClock = null, clockResult = success) }
        }
    }

    fun retryListening() = listenAttempt.update { it + 1 }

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
        val mode = settings.connectionMode.first()
        var unreachable = false
        known = if (mode == ConnectionMode.DIRECT) {
            registry.all()
        } else {
            try {
                api.sensors().also { registry.replace(it) }
            } catch (error: ServerException) {
                if (mode == ConnectionMode.SERVER) throw error
                unreachable = true
                registry.all()
            }
        }
        state.update { it.copy(serverUnreachable = unreachable) }
        publish()
    }

    private fun publish() {
        val sensors = known.map { sensor ->
            val phone = heard[sensor.address.uppercase()] ?: return@map sensor
            sensor.copy(
                reading = sensor.reading.mergedWith(phone.reading),
                rssi = phone.rssi,
                lastSeen = phone.lastSeen,
                stale = false,
            )
        }
        state.update { it.copy(sensors = sensors) }
    }

    private companion object {
        const val REFRESH_MILLIS = 10_000L
    }
}
