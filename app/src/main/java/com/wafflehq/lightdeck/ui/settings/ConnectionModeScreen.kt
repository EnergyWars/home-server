package com.wafflehq.lightdeck.ui.settings

import com.wafflehq.lib.navigation.settings.SettingsGroupDivider
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.wafflehq.lib.navigation.settings.SettingsDropdownField
import com.wafflehq.lib.navigation.settings.SettingsGroup
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.connection.ConnectionMode
import com.wafflehq.lightdeck.data.connection.ControlRoute
import com.wafflehq.lightdeck.data.connection.RouteState
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ConnectionModeViewModel @Inject constructor(
    private val settings: SettingsRepository,
    routeState: RouteState,
) : ViewModel() {
    val mode: StateFlow<ConnectionMode> = settings.connectionMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ConnectionMode.AUTO)

    val route: StateFlow<ControlRoute?> = routeState.route

    val pollIntervalSeconds: StateFlow<Int> = settings.pollIntervalSeconds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SettingsRepository.POLL_INTERVAL_DEFAULT)

    fun selectPollInterval(seconds: Int) {
        viewModelScope.launch { settings.setPollIntervalSeconds(seconds) }
    }

    fun select(mode: ConnectionMode) {
        viewModelScope.launch { settings.setConnectionMode(mode) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

@Composable
fun ConnectionSettingsRoute(
    onBack: () -> Unit,
    modeViewModel: ConnectionModeViewModel = hiltViewModel(),
    serverViewModel: ServerConnectionViewModel = hiltViewModel(),
) {
    val mode by modeViewModel.mode.collectAsStateWithLifecycle()
    val route by modeViewModel.route.collectAsStateWithLifecycle()
    val pollInterval by modeViewModel.pollIntervalSeconds.collectAsStateWithLifecycle()
    val form by serverViewModel.form.collectAsStateWithLifecycle()
    val error by serverViewModel.error.collectAsStateWithLifecycle()
    val busy by serverViewModel.busy.collectAsStateWithLifecycle()
    SubPage(stringResource(R.string.settings_connection_title), onBack) {
        ConnectionModeSection(mode, route, pollInterval, modeViewModel::select, modeViewModel::selectPollInterval)
        ServerConnectionSection(
            form, error, busy,
            ConnectionActions(
                serverViewModel::setUrl, serverViewModel::setToken, serverViewModel::connect,
                serverViewModel::disconnect, serverViewModel::dismissError,
            ),
        )
    }
}

@Composable
fun ConnectionModeSection(
    mode: ConnectionMode,
    route: ControlRoute?,
    pollInterval: Int,
    onSelect: (ConnectionMode) -> Unit,
    onSelectPollInterval: (Int) -> Unit,
) {
    val modes = ConnectionMode.entries
    val labels = modes.map { stringResource(it.labelRes) }
    val intervals = SettingsRepository.POLL_INTERVAL_OPTIONS
    val intervalLabels = intervals.map { pluralStringResource(R.plurals.settings_poll_interval_value, it, it) }
    val intervalIndex = intervals.indexOf(pollInterval).coerceAtLeast(0)
    SettingsGroup(label = stringResource(R.string.settings_mode_group)) {
        SettingsDropdownField(
            label = stringResource(R.string.settings_mode_title),
            value = labels[modes.indexOf(mode)],
            options = labels,
            selectedIndex = modes.indexOf(mode),
            onSelect = { onSelect(modes[it]) },
        )
        Text(
            text = stringResource(mode.descriptionRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(CONNECTION_MODE_DESCRIPTION_TAG),
        )
        Text(
            text = stringResource(route.labelRes),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag(CONNECTION_ROUTE_TAG),
        )
        SettingsGroupDivider()
        SettingsDropdownField(
            label = stringResource(R.string.settings_poll_interval_label),
            value = intervalLabels[intervalIndex],
            options = intervalLabels,
            selectedIndex = intervalIndex,
            onSelect = { onSelectPollInterval(intervals[it]) },
        )
    }
}

val ConnectionMode.labelRes: Int
    get() = when (this) {
        ConnectionMode.AUTO -> R.string.connection_mode_auto
        ConnectionMode.SERVER -> R.string.connection_mode_server
        ConnectionMode.DIRECT -> R.string.connection_mode_direct
    }

val ConnectionMode.descriptionRes: Int
    get() = when (this) {
        ConnectionMode.AUTO -> R.string.connection_mode_auto_sub
        ConnectionMode.SERVER -> R.string.connection_mode_server_sub
        ConnectionMode.DIRECT -> R.string.connection_mode_direct_sub
    }

val ControlRoute?.labelRes: Int
    get() = when (this) {
        ControlRoute.SERVER -> R.string.connection_route_server
        ControlRoute.DIRECT -> R.string.connection_route_direct
        null -> R.string.connection_route_none
    }

const val CONNECTION_MODE_DESCRIPTION_TAG = "connection_mode_description"
const val CONNECTION_ROUTE_TAG = "connection_route"
