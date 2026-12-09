package com.wafflehq.lightdeck.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.wafflehq.lightdeck.R
import com.wafflehq.lib.navigation.settings.SettingsHomeEntry
import com.wafflehq.lib.navigation.settings.SettingsHomePage

data class SettingsNavigation(
    val onBack: () -> Unit = {},
    val onOpenConnection: () -> Unit = {},
    val onOpenBridge: () -> Unit = {},
    val onOpenOptions: () -> Unit = {},
    val onOpenDisplay: () -> Unit = {},
    val onOpenGemini: () -> Unit = {},
    val onOpenAbout: () -> Unit = {},
)

@Composable
fun SettingsScreen(navigation: SettingsNavigation) {
    val devices = stringResource(R.string.settings_group_devices)
    val app = stringResource(R.string.settings_group_app)
    SettingsHomePage(
        title = stringResource(R.string.settings_title),
        entries = listOf(
            SettingsHomeEntry(
                title = stringResource(R.string.settings_connection_title),
                subtitle = stringResource(R.string.settings_connection_sub),
                group = devices,
                onClick = navigation.onOpenConnection,
            ),
            SettingsHomeEntry(
                title = stringResource(R.string.settings_bridge_title),
                subtitle = stringResource(R.string.settings_bridge_sub),
                group = devices,
                onClick = navigation.onOpenBridge,
            ),
            SettingsHomeEntry(
                title = stringResource(R.string.settings_options_title),
                subtitle = stringResource(R.string.settings_options_sub),
                group = devices,
                onClick = navigation.onOpenOptions,
            ),
            SettingsHomeEntry(
                title = stringResource(R.string.settings_display_title),
                subtitle = stringResource(R.string.settings_display_sub),
                group = app,
                onClick = navigation.onOpenDisplay,
            ),
            SettingsHomeEntry(
                title = stringResource(R.string.settings_row_gemini_title),
                subtitle = stringResource(R.string.settings_row_gemini_sub),
                group = app,
                onClick = navigation.onOpenGemini,
            ),
            SettingsHomeEntry(
                title = stringResource(R.string.settings_about_title),
                subtitle = stringResource(R.string.settings_about_sub),
                group = app,
                onClick = navigation.onOpenAbout,
            ),
        ),
        onBack = navigation.onBack,
        backDescription = stringResource(R.string.label_back),
    )
}
