package com.wafflehq.lightdeck.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.wafflehq.lightdeck.BuildConfig
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.buildinfo.BuildTimeFormatter
import com.wafflehq.lib.navigation.settings.SettingsHomeEntry
import com.wafflehq.lib.navigation.settings.SettingsHomePage

@Composable
fun AboutSettingsScreen(onBack: () -> Unit, onOpenLicenses: () -> Unit) {
    val buildVersion = remember { BuildTimeFormatter.format(BuildConfig.BUILD_TIME_MILLIS) }
    SettingsHomePage(
        title = stringResource(R.string.settings_about_title),
        entries = listOf(
            SettingsHomeEntry(
                title = stringResource(R.string.settings_row_licenses),
                subtitle = stringResource(R.string.settings_row_licenses_sub),
                onClick = onOpenLicenses,
            ),
            SettingsHomeEntry(
                title = stringResource(R.string.settings_row_build_version),
                subtitle = buildVersion,
                onClick = {},
            ),
        ),
        onBack = onBack,
        backDescription = stringResource(R.string.label_back),
    )
}
