package com.wafflehq.lightdeck.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.wafflehq.lib.navigation.settings.SettingsScaffold
import com.wafflehq.lib.uicore.theme.AppSpacing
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

    fun select(mode: ConnectionMode) {
        viewModelScope.launch { settings.setConnectionMode(mode) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

@Composable
fun ConnectionModeRoute(onBack: () -> Unit, viewModel: ConnectionModeViewModel = hiltViewModel()) {
    val mode by viewModel.mode.collectAsStateWithLifecycle()
    val route by viewModel.route.collectAsStateWithLifecycle()
    ConnectionModeScreen(mode, route, viewModel::select, onBack)
}

@Composable
fun ConnectionModeScreen(mode: ConnectionMode, route: ControlRoute?, onSelect: (ConnectionMode) -> Unit, onBack: () -> Unit) {
    val modes = ConnectionMode.entries
    val labels = modes.map { stringResource(it.labelRes) }
    SettingsScaffold(
        title = stringResource(R.string.settings_mode_title),
        onBack = onBack,
        backDescription = stringResource(R.string.label_back),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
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
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = AppSpacing.lg, vertical = AppSpacing.sm).testTag(CONNECTION_MODE_DESCRIPTION_TAG),
                )
                Text(
                    text = stringResource(route.labelRes),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = AppSpacing.lg, vertical = AppSpacing.sm).testTag(CONNECTION_ROUTE_TAG),
                )
            }
        }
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
