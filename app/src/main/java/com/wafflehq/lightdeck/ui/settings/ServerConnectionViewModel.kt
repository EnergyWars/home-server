package com.wafflehq.lightdeck.ui.settings

import androidx.lifecycle.viewModelScope
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.api.ServerProbe
import com.wafflehq.lightdeck.data.connection.ServerConnection
import com.wafflehq.lightdeck.data.connection.ServerConnectionStore
import com.wafflehq.lightdeck.data.connection.ServerUrls
import com.wafflehq.lightdeck.data.repository.HomeDataRepository
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.homeserver.shared.model.ServerStatusDto
import com.wafflehq.lightdeck.ui.components.ServerViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ConnectionForm(
    val url: String = "",
    val token: String = "",
    val hasStoredToken: Boolean = false,
    val status: ServerStatusDto? = null,
    val saved: Boolean = false,
)

@HiltViewModel
class ServerConnectionViewModel @Inject constructor(
    private val store: ServerConnectionStore,
    private val probe: ServerProbe,
    private val repository: HomeDataRepository,
) : ServerViewModel() {

    private val formState = MutableStateFlow(ConnectionForm())
    val form: StateFlow<ConnectionForm> = formState.asStateFlow()

    init {
        viewModelScope.launch {
            val current = store.current()
            formState.value = ConnectionForm(
                url = current?.baseUrl?.toString() ?: store.savedUrl.first(),
                hasStoredToken = current != null,
            )
        }
    }

    fun setUrl(url: String) {
        formState.value = formState.value.copy(url = url, status = null, saved = false)
    }

    fun setToken(token: String) {
        formState.value = formState.value.copy(token = token, status = null, saved = false)
    }

    fun connect() {
        val form = formState.value
        val url = ServerUrls.normalize(form.url)
        if (url == null) {
            showError(UiText.Res(R.string.connection_url_invalid))
            return
        }
        launchCall {
            val token = form.token.trim().ifEmpty { store.current()?.token.orEmpty() }
            if (!ServerUrls.isValidToken(token)) {
                showError(UiText.Res(R.string.connection_token_invalid))
                return@launchCall
            }
            val connection = ServerConnection(url, token)
            val status = probe.status(connection)
            store.save(connection)
            formState.value = form.copy(url = url.toString(), token = "", hasStoredToken = true, status = status, saved = true)
            repository.tryRefreshAll()
        }
    }

    fun disconnect() = launchCall {
        store.clear()
        repository.clear()
        formState.value = ConnectionForm()
    }
}
