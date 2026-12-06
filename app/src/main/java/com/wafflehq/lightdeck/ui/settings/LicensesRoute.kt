package com.wafflehq.lightdeck.ui.settings

import androidx.compose.runtime.Composable
import com.wafflehq.lightdeck.R
import com.wafflehq.lib.settings.legal.ui.ManualOssEntry
import com.wafflehq.lib.settings.legal.ui.OpenSourceLicensesScreen

val ManualLicenseEntries = listOf(
    ManualOssEntry(name = "Geist", license = "SIL Open Font License 1.1", licenseTextRes = R.string.font_license_geist)
)

@Composable
fun LicensesRoute(onBack: () -> Unit) {
    OpenSourceLicensesScreen(
        aboutLibrariesRes = R.raw.aboutlibraries,
        manualEntries = ManualLicenseEntries,
        onBack = onBack
    )
}
