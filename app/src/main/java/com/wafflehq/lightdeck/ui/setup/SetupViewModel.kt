package com.wafflehq.lightdeck.ui.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.lightdeck.data.repository.BridgePairing
import com.wafflehq.lightdeck.data.repository.toHueError
import com.wafflehq.lightdeck.domain.BridgeHostValidator
import com.wafflehq.lightdeck.domain.model.BridgeInfo
import com.wafflehq.lightdeck.domain.model.DiscoveredBridge
import com.wafflehq.lightdeck.domain.model.HueError
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SetupStep { ENTER_HOST, CHECKING, LINK_BUTTON, PAIRING, DONE }

data class SetupUiState(
    val host: String = "",
    val hostInvalid: Boolean = false,
    val discovering: Boolean = false,
    val discoverySearched: Boolean = false,
    val discovered: List<DiscoveredBridge> = emptyList(),
    val step: SetupStep = SetupStep.ENTER_HOST,
    val bridge: BridgeInfo? = null,
    val error: HueError? = null,
    val appKey: String = "",
    val secondsLeft: Int = 0,
)

@HiltViewModel
class SetupViewModel @Inject constructor(private val pairing: BridgePairing) : ViewModel() {

    private val _state = MutableStateFlow(SetupUiState())
    val state: StateFlow<SetupUiState> = _state.asStateFlow()

    private var pairingJob: Job? = null

    fun onHostChange(host: String) {
        _state.update { it.copy(host = host.take(MAX_HOST_INPUT), hostInvalid = false, error = null) }
    }

    fun onAppKeyChange(appKey: String) {
        _state.update { it.copy(appKey = appKey.take(MAX_KEY_INPUT), error = null) }
    }

    fun discover() {
        if (_state.value.discovering) return
        _state.update { it.copy(discovering = true, error = null) }
        viewModelScope.launch {
            try {
                val bridges = pairing.discover()
                _state.update { current ->
                    current.copy(
                        discovering = false,
                        discoverySearched = true,
                        discovered = bridges,
                        host = if (current.host.isBlank() && bridges.size == 1) bridges.single().host else current.host,
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _state.update { it.copy(discovering = false, discoverySearched = true, error = error.toHueError()) }
            }
        }
    }

    fun selectBridge(bridge: DiscoveredBridge) {
        _state.update { it.copy(host = bridge.host, hostInvalid = false, error = null) }
        checkHost()
    }

    fun checkHost() {
        val host = BridgeHostValidator.normalize(_state.value.host)
        if (host == null) {
            _state.update { it.copy(hostInvalid = true) }
            return
        }
        _state.update { it.copy(host = host, step = SetupStep.CHECKING, error = null) }
        viewModelScope.launch {
            try {
                val info = pairing.inspect(host)
                _state.update { it.copy(step = SetupStep.LINK_BUTTON, bridge = info) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _state.update { it.copy(step = SetupStep.ENTER_HOST, error = error.toHueError()) }
            }
        }
    }

    fun startPairing() {
        val bridge = _state.value.bridge ?: return
        pairingJob?.cancel()
        _state.update { it.copy(step = SetupStep.PAIRING, error = null, secondsLeft = PAIRING_SECONDS) }
        pairingJob = viewModelScope.launch {
            for (remaining in PAIRING_SECONDS downTo 1) {
                _state.update { it.copy(secondsLeft = remaining) }
                try {
                    pairing.pair(bridge)
                    _state.update { it.copy(step = SetupStep.DONE, secondsLeft = 0) }
                    return@launch
                } catch (_: HueException.LinkButtonNotPressed) {
                    delay(ATTEMPT_INTERVAL_MILLIS)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    _state.update { it.copy(step = SetupStep.LINK_BUTTON, error = error.toHueError(), secondsLeft = 0) }
                    return@launch
                }
            }
            _state.update { it.copy(step = SetupStep.LINK_BUTTON, error = HueError.LINK_BUTTON, secondsLeft = 0) }
        }
    }

    fun cancelPairing() {
        pairingJob?.cancel()
        _state.update { it.copy(step = SetupStep.LINK_BUTTON, secondsLeft = 0) }
    }

    fun connectWithKey() {
        val current = _state.value
        val bridge = current.bridge ?: return
        if (current.appKey.isBlank()) return
        _state.update { it.copy(step = SetupStep.CHECKING, error = null) }
        viewModelScope.launch {
            try {
                pairing.connectWithKey(bridge, current.appKey)
                _state.update { it.copy(step = SetupStep.DONE) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _state.update { it.copy(step = SetupStep.LINK_BUTTON, error = error.toHueError()) }
            }
        }
    }

    fun back() {
        pairingJob?.cancel()
        _state.update { it.copy(step = SetupStep.ENTER_HOST, bridge = null, error = null, secondsLeft = 0, appKey = "") }
    }

    companion object {
        const val PAIRING_SECONDS = 30
        const val ATTEMPT_INTERVAL_MILLIS = 1_000L
        private const val MAX_HOST_INPUT = 255
        private const val MAX_KEY_INPUT = 128
    }
}
