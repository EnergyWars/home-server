package com.wafflehq.lightdeck.ui.settings

import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.repository.HomeDataRepository
import com.wafflehq.homeserver.shared.model.BridgeStatusDto
import com.wafflehq.homeserver.shared.model.DiscoveredBridgeDto
import com.wafflehq.lightdeck.ui.components.ServerViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

data class BridgeState(
    val status: BridgeStatusDto? = null,
    val discovered: List<DiscoveredBridgeDto>? = null,
    val host: String = "",
    val appKey: String = "",
)

@HiltViewModel
class BridgeViewModel @Inject constructor(
    private val api: HomeServerApi,
    private val repository: HomeDataRepository,
) : ServerViewModel() {

    private val state = MutableStateFlow(BridgeState())
    val bridge: StateFlow<BridgeState> = state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() = launchCall {
        val status = api.bridge()
        state.value = state.value.copy(status = status, host = state.value.host.ifEmpty { status.host.orEmpty() })
    }

    fun setHost(host: String) {
        state.value = state.value.copy(host = host)
    }

    fun setAppKey(key: String) {
        state.value = state.value.copy(appKey = key)
    }

    fun discover() = launchCall {
        val found = api.discoverBridges()
        state.value = state.value.copy(discovered = found, host = state.value.host.ifEmpty { found.firstOrNull()?.host.orEmpty() })
    }

    fun pair() = launchCall {
        val status = api.pairBridge(state.value.host.trim())
        state.value = state.value.copy(status = status)
        repository.tryRefreshAll()
    }

    fun useAppKey() = launchCall {
        val status = api.useAppKey(state.value.host.trim(), state.value.appKey.trim())
        state.value = state.value.copy(status = status, appKey = "")
        repository.tryRefreshAll()
    }

    fun forget() = launchCall {
        state.value = state.value.copy(status = api.forgetBridge())
        repository.tryRefreshAll()
    }
}
