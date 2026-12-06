package com.wafflehq.lightdeck.ui.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.wafflehq.lightdeck.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class LicensesRouteTest {

    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `bundled font is listed with its license text`() {
        val geist = ManualLicenseEntries.single { it.name == "Geist" }

        assertEquals("SIL Open Font License 1.1", geist.license)
        assertEquals(R.string.font_license_geist, geist.licenseTextRes)
        val text = context.getString(R.string.font_license_geist)
        assertTrue(text.startsWith("Copyright 2024 The Geist Project Authors"))
        assertTrue(text.contains("SIL OPEN FONT LICENSE Version 1.1"))
        assertTrue(text.contains("\n\nPREAMBLE"))
        assertTrue(text.contains("\"Font Software\""))
    }
}
