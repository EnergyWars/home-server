package com.wafflehq.lightdeck.data.trv

import com.wafflehq.lightdeck.domain.trv.TrvDevice
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.TRV_ADDRESS
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrvSettingsRepositoryTest {

    private val repository = TrvSettingsRepository(FakePreferencesDataStore())

    @Test
    fun `the paired device is saved and cleared`() = runTest {
        assertNull(repository.device.first())

        repository.save(TrvDevice(TRV_ADDRESS, "Bath"))
        assertEquals(TrvDevice(TRV_ADDRESS, "Bath"), repository.device.first())

        repository.clear()
        assertNull(repository.device.first())
    }
}
