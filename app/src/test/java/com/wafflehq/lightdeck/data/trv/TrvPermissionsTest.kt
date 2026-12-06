package com.wafflehq.lightdeck.data.trv

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Test

class TrvPermissionsTest {

    @Test
    fun `android 12 and later need the bluetooth permissions`() {
        assertEquals(
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT),
            TrvPermissions.required(31),
        )
    }

    @Test
    fun `older versions need location permissions for scanning`() {
        assertEquals(
            listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            TrvPermissions.required(30),
        )
    }
}
