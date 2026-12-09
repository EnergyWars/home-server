package com.wafflehq.lightdeck.ui.settings

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.ui.components.BusyIndicator
import com.wafflehq.lightdeck.ui.components.ErrorBanner
import com.wafflehq.lightdeck.ui.components.NumberField
import com.wafflehq.lightdeck.ui.components.TextInput
import com.wafflehq.lib.navigation.settings.SettingsGroup
import com.wafflehq.lib.navigation.settings.SettingsScaffold
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.components.AppBanner
import com.wafflehq.lib.uicore.components.AppBannerRole
import com.wafflehq.lib.uicore.components.AppListItem
import com.wafflehq.lib.uicore.components.AppTextField
import com.wafflehq.lib.uicore.components.DeleteConfirmationDialog
import com.wafflehq.lib.uicore.theme.AppSpacing

object SettingsTags {
    const val URL = "connection_url"
    const val TOKEN = "connection_token"
    const val CONNECT = "connection_connect"
    const val DISCONNECT = "connection_disconnect"
    const val CONNECTED = "connection_connected"
    const val BRIDGE_STATUS = "bridge_status"
    const val DISCOVER = "bridge_discover"
    const val HOST = "bridge_host"
    const val PAIR = "bridge_pair"
    const val APP_KEY = "bridge_app_key"
    const val USE_KEY = "bridge_use_key"
    const val FORGET = "bridge_forget"
    fun discovered(host: String) = "bridge_found_$host"
    const val LATITUDE = "options_latitude"
    const val LONGITUDE = "options_longitude"
    const val POLL = "options_poll"
    const val RETENTION = "options_retention"
    const val SAVE = "options_save"
    const val SAVED = "options_saved"
}

@Composable
internal fun SubPage(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    SettingsScaffold(title = title, onBack = onBack, backDescription = stringResource(R.string.label_back)) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) { content() }
    }
}

@Composable
internal fun PageBlock(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.lg, vertical = AppSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
        content = content,
    )
}

data class ConnectionActions(
    val onUrl: (String) -> Unit = {},
    val onToken: (String) -> Unit = {},
    val onConnect: () -> Unit = {},
    val onDisconnect: () -> Unit = {},
    val onDismissError: () -> Unit = {},
)

@Composable
fun ServerConnectionSection(form: ConnectionForm, error: UiText?, busy: Boolean, actions: ConnectionActions) {
    SettingsGroup(label = stringResource(R.string.connection_server_group)) {
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
            BusyIndicator(busy)
            ErrorBanner(error, actions.onDismissError)
            Text(stringResource(R.string.connection_hint))
            TextInput(stringResource(R.string.connection_url), form.url, actions.onUrl, tag = SettingsTags.URL)
            AppTextField(
                value = form.token,
                onValueChange = actions.onToken,
                label = { Text(stringResource(if (form.hasStoredToken) R.string.connection_token_keep else R.string.connection_token)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth().testTag(SettingsTags.TOKEN),
            )
            AppButton(
                text = stringResource(R.string.connection_connect),
                role = AppButtonRole.Primary,
                enabled = !busy && form.url.isNotBlank(),
                onClick = actions.onConnect,
                modifier = Modifier.fillMaxWidth().testTag(SettingsTags.CONNECT),
            )
            form.status?.let { status ->
                AppBanner(
                    text = stringResource(R.string.connection_connected, status.version),
                    role = AppBannerRole.Primary,
                    modifier = Modifier.fillMaxWidth().testTag(SettingsTags.CONNECTED),
                )
            }
            if (form.hasStoredToken) {
                AppButton(
                    text = stringResource(R.string.connection_disconnect),
                    role = AppButtonRole.Error,
                    variant = AppButtonVariant.Outlined,
                    onClick = actions.onDisconnect,
                    modifier = Modifier.fillMaxWidth().testTag(SettingsTags.DISCONNECT),
                )
            }
        }
    }
}

data class BridgeActions(
    val onHost: (String) -> Unit = {},
    val onAppKey: (String) -> Unit = {},
    val onDiscover: () -> Unit = {},
    val onPair: () -> Unit = {},
    val onUseKey: () -> Unit = {},
    val onForget: () -> Unit = {},
    val onDismissError: () -> Unit = {},
)

@Composable
fun ServerBridgeRoute(viewModel: BridgeViewModel = hiltViewModel()) {
    val state by viewModel.bridge.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    ServerBridgeSection(
        state, error, busy,
        BridgeActions(
            viewModel::setHost, viewModel::setAppKey, viewModel::discover, viewModel::pair, viewModel::useAppKey,
            viewModel::forget, viewModel::dismissError,
        ),
    )
}

@Composable
fun ServerBridgeSection(state: BridgeState, error: UiText?, busy: Boolean, actions: BridgeActions) {
    var confirmForget by rememberSaveable { mutableStateOf(false) }
    Column {
        PageBlock {
            BusyIndicator(busy)
            ErrorBanner(error, actions.onDismissError)
            state.status?.let { status ->
                AppBanner(
                    text = when {
                        !status.configured -> stringResource(R.string.bridge_state_unconfigured)
                        status.connected -> stringResource(R.string.bridge_connected_to, status.name ?: status.host.orEmpty(), status.host.orEmpty())
                        else -> stringResource(R.string.bridge_offline_at, status.host.orEmpty())
                    },
                    role = if (status.connected) AppBannerRole.Primary else AppBannerRole.Warning,
                    modifier = Modifier.fillMaxWidth().testTag(SettingsTags.BRIDGE_STATUS),
                )
            }
        }
        SettingsGroup(label = stringResource(R.string.bridge_pair_group)) {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
                AppButton(
                    text = stringResource(R.string.bridge_discover),
                    role = AppButtonRole.Primary,
                    variant = AppButtonVariant.Outlined,
                    enabled = !busy,
                    onClick = actions.onDiscover,
                    modifier = Modifier.fillMaxWidth().testTag(SettingsTags.DISCOVER),
                )
                state.discovered?.let { found ->
                    if (found.isEmpty()) Text(stringResource(R.string.bridge_discover_empty))
                    found.forEach { bridge ->
                        AppListItem(
                            modifier = Modifier.testTag(SettingsTags.discovered(bridge.host)),
                            headlineContent = { Text(bridge.host) },
                            supportingContent = { Text(bridge.id) },
                            trailingContent = {
                                AppButton(text = stringResource(R.string.bridge_use), role = AppButtonRole.Primary, variant = AppButtonVariant.Text, onClick = {
                                    actions.onHost(bridge.host)
                                })
                            },
                        )
                    }
                }
                TextInput(stringResource(R.string.bridge_host), state.host, actions.onHost, tag = SettingsTags.HOST)
                Text(stringResource(R.string.bridge_link_hint))
                AppButton(
                    text = stringResource(R.string.bridge_pair),
                    role = AppButtonRole.Primary,
                    enabled = !busy && state.host.isNotBlank(),
                    onClick = actions.onPair,
                    modifier = Modifier.fillMaxWidth().testTag(SettingsTags.PAIR),
                )
            }
        }
        SettingsGroup(label = stringResource(R.string.bridge_key_group)) {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
                AppTextField(
                    value = state.appKey,
                    onValueChange = actions.onAppKey,
                    label = { Text(stringResource(R.string.bridge_app_key)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().testTag(SettingsTags.APP_KEY),
                )
                AppButton(
                    text = stringResource(R.string.bridge_use_key),
                    role = AppButtonRole.Primary,
                    variant = AppButtonVariant.Outlined,
                    enabled = !busy && state.host.isNotBlank() && state.appKey.isNotBlank(),
                    onClick = actions.onUseKey,
                    modifier = Modifier.fillMaxWidth().testTag(SettingsTags.USE_KEY),
                )
            }
        }
        if (state.status?.configured == true) {
            PageBlock {
                AppButton(
                    text = stringResource(R.string.bridge_forget),
                    role = AppButtonRole.Error,
                    variant = AppButtonVariant.Tonal,
                    onClick = { confirmForget = true },
                    modifier = Modifier.fillMaxWidth().testTag(SettingsTags.FORGET),
                )
            }
        }
    }
    if (confirmForget) {
        DeleteConfirmationDialog(
            title = stringResource(R.string.bridge_forget),
            message = stringResource(R.string.bridge_forget_message),
            onConfirm = {
                actions.onForget()
                confirmForget = false
            },
            onDismiss = { confirmForget = false },
        )
    }
}

data class OptionsActions(
    val onUpdate: ((OptionsForm) -> OptionsForm) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDismissError: () -> Unit = {},
)

@Composable
fun ServerOptionsRoute(onBack: () -> Unit, viewModel: ServerOptionsViewModel = hiltViewModel()) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    ServerOptionsContent(onBack, form, error, busy, OptionsActions(viewModel::update, viewModel::save, viewModel::dismissError))
}

@Composable
fun ServerOptionsContent(onBack: () -> Unit, form: OptionsForm, error: UiText?, busy: Boolean, actions: OptionsActions) {
    SubPage(stringResource(R.string.settings_options_title), onBack) {
        PageBlock {
            BusyIndicator(busy)
            ErrorBanner(error, actions.onDismissError)
        }
        SettingsGroup(label = stringResource(R.string.options_location)) {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
                Text(stringResource(R.string.options_location_hint))
                NumberField(stringResource(R.string.options_latitude), form.latitude, { v -> actions.onUpdate { it.copy(latitude = v) } }, tag = SettingsTags.LATITUDE)
                NumberField(stringResource(R.string.options_longitude), form.longitude, { v -> actions.onUpdate { it.copy(longitude = v) } }, tag = SettingsTags.LONGITUDE)
            }
        }
        SettingsGroup(label = stringResource(R.string.options_intervals)) {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
                NumberField(
                    stringResource(R.string.options_poll), form.valvePollMinutes,
                    { v -> v?.let { value -> actions.onUpdate { it.copy(valvePollMinutes = value.toInt()) } } }, decimal = false, tag = SettingsTags.POLL,
                )
                NumberField(
                    stringResource(R.string.options_retention), form.eventRetentionDays,
                    { v -> v?.let { value -> actions.onUpdate { it.copy(eventRetentionDays = value.toInt()) } } }, decimal = false, tag = SettingsTags.RETENTION,
                )
            }
        }
        PageBlock {
            AppButton(
                text = stringResource(R.string.label_save),
                role = AppButtonRole.Primary,
                enabled = form.loaded && !busy,
                onClick = actions.onSave,
                modifier = Modifier.fillMaxWidth().testTag(SettingsTags.SAVE),
            )
            if (form.saved) {
                AppBanner(text = stringResource(R.string.options_saved), role = AppBannerRole.Primary, modifier = Modifier.testTag(SettingsTags.SAVED))
            }
        }
    }
}
