package com.wafflehq.lightdeck.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.wafflehq.lightdeck.BuildConfig
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.buildinfo.BuildTimeFormatter
import com.wafflehq.lib.navigation.settings.SettingsHomeEntry
import com.wafflehq.lib.navigation.settings.SettingsHomePage

data class SettingsNavigation(
    val onBack: () -> Unit = {},
    val onOpenConnection: () -> Unit = {},
    val onOpenMode: () -> Unit = {},
    val onOpenBridge: () -> Unit = {},
    val onOpenServerBridge: () -> Unit = {},
    val onOpenOptions: () -> Unit = {},
    val onOpenDisplay: () -> Unit = {},
    val onOpenColors: () -> Unit = {},
    val onOpenGemini: () -> Unit = {},
    val onOpenLicenses: () -> Unit = {},
)

@Composable
fun SettingsScreen(navigation: SettingsNavigation) {
    val buildVersion = remember { BuildTimeFormatter.format(BuildConfig.BUILD_TIME_MILLIS) }
    SettingsHomePage(
        title = stringResource(R.string.settings_title),
        entries = listOf(
            SettingsHomeEntry(
                title = stringResource(R.string.settings_connection_title),
                subtitle = stringResource(R.string.settings_connection_sub),
                onClick = navigation.onOpenConnection
            ),
            SettingsHomeEntry(
                title = stringResource(R.string.settings_mode_title),
                subtitle = stringResource(R.string.settings_mode_sub),
                onClick = navigation.onOpenMode
            ),
            SettingsHomeEntry(
                title = stringResource(R.string.settings_bridge_direct_title),
                subtitle = stringResource(R.string.settings_bridge_sub),
                onClick = navigation.onOpenBridge
            ),
            SettingsHomeEntry(
                title = stringResource(R.string.settings_server_bridge_title),
                subtitle = stringResource(R.string.settings_server_bridge_sub),
                onClick = navigation.onOpenServerBridge
            ),
            SettingsHomeEntry(
                title = stringResource(R.string.settings_options_title),
                subtitle = stringResource(R.string.settings_options_sub),
                onClick = navigation.onOpenOptions
            ),
            SettingsHomeEntry(
                title = stringResource(R.string.settings_display_title),
                subtitle = stringResource(R.string.settings_display_sub),
                onClick = navigation.onOpenDisplay
            ),
            SettingsHomeEntry(
                title = stringResource(R.string.settings_row_colors),
                subtitle = stringResource(R.string.settings_row_colors_sub),
                onClick = navigation.onOpenColors
            ),
            SettingsHomeEntry(
                title = stringResource(R.string.settings_row_gemini_title),
                subtitle = stringResource(R.string.settings_row_gemini_sub),
                onClick = navigation.onOpenGemini
            ),
            SettingsHomeEntry(
                title = stringResource(R.string.settings_row_licenses),
                subtitle = stringResource(R.string.settings_row_licenses_sub),
                onClick = navigation.onOpenLicenses
            ),
            SettingsHomeEntry(
                title = stringResource(R.string.settings_row_build_version),
                subtitle = buildVersion,
                onClick = {}
            ),
        ),
        onBack = navigation.onBack,
        backDescription = stringResource(R.string.label_back)
    )
}
