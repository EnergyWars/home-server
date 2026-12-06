package com.wafflehq.lightdeck.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wafflehq.lightdeck.data.repository.BridgePairing
import com.wafflehq.lightdeck.data.repository.HomeRepository
import com.wafflehq.lightdeck.data.repository.HomeState
import com.wafflehq.lightdeck.data.settings.BridgeSettingsRepository
import com.wafflehq.lightdeck.domain.model.HueError
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class BridgeStatus { CONNECTED, OFFLINE, CONNECTING, ERROR }

data class BridgeSettingsUiState(
    val configured: Boolean = false,
    val host: String = "",
    val name: String? = null,
    val bridgeId: String? = null,
    val pinned: Boolean = false,
    val status: BridgeStatus = BridgeStatus.CONNECTING,
    val error: HueError? = null,
)

@HiltViewModel
class BridgeSettingsViewModel @Inject constructor(
    bridgeSettings: BridgeSettingsRepository,
    home: HomeRepository,
    private val pairing: BridgePairing,
) : ViewModel() {

    val uiState: StateFlow<BridgeSettingsUiState> = combine(bridgeSettings.connection, home.state) { connection, state ->
        if (connection == null) {
            BridgeSettingsUiState(configured = false)
        } else {
            BridgeSettingsUiState(
                configured = true,
                host = connection.host,
                name = connection.bridgeName,
                bridgeId = connection.bridgeId,
                pinned = connection.certificatePin != null,
                status = when (state) {
                    is HomeState.Ready -> if (state.offline) BridgeStatus.OFFLINE else BridgeStatus.CONNECTED
                    is HomeState.Failed -> BridgeStatus.ERROR
                    else -> BridgeStatus.CONNECTING
                },
                error = (state as? HomeState.Failed)?.error,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), BridgeSettingsUiState())

    fun disconnect() {
        viewModelScope.launch { pairing.disconnect() }
    }

    private companion object {
        const val STOP_TIMEOUT = 5_000L
    }
}
