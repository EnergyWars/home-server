package com.wafflehq.lightdeck.data.settings

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.wafflehq.lightdeck.testutil.FakeCipher
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.SampleConnection
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BridgeSettingsRepositoryTest {

    private val dataStore = FakePreferencesDataStore()
    private val repository = BridgeSettingsRepository(dataStore, FakeCipher())

    @Test
    fun `no connection is stored initially`() = runTest {
        assertNull(repository.connection.first())
    }

    @Test
    fun `connection round trips with an encrypted key`() = runTest {
        repository.save(SampleConnection)

        assertEquals(SampleConnection, repository.connection.first())
        val stored = dataStore.data.first()[stringPreferencesKey("app_key")]
        assertEquals("enc:" + SampleConnection.appKey.reversed(), stored)
    }

    @Test
    fun `optional values are removed when absent`() = runTest {
        repository.save(SampleConnection)
        val minimal = SampleConnection.copy(certificatePin = null, bridgeId = null, bridgeName = null)

        repository.save(minimal)

        assertEquals(minimal, repository.connection.first())
    }

    @Test
    fun `undecryptable keys hide the connection`() = runTest {
        repository.save(SampleConnection)
        dataStore.edit { it[stringPreferencesKey("app_key")] = "garbage" }

        assertNull(repository.connection.first())
    }

    @Test
    fun `clear removes everything`() = runTest {
        repository.save(SampleConnection)

        repository.clear()

        assertNull(repository.connection.first())
    }
}
