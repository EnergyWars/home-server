package com.wafflehq.lightdeck.ui.settings

import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.lightdeck.data.settings.BridgeSettingsRepository
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.testutil.FakeApiFactory
import com.wafflehq.lightdeck.testutil.workScope
import com.wafflehq.lightdeck.testutil.FakeBridgePairing
import com.wafflehq.lightdeck.testutil.FakeCipher
import com.wafflehq.lightdeck.testutil.FakeHueApi
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.SampleConnection
import com.wafflehq.lightdeck.testutil.homeRepository
import com.wafflehq.lightdeck.testutil.keepCollecting
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class BridgeSettingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val settings = BridgeSettingsRepository(FakePreferencesDataStore(), FakeCipher())
    private val api = FakeHueApi()
    private val pairing = FakeBridgePairing()

    @Test
    fun `shows the stored connection and its status`() = runTest {
        settings.save(SampleConnection)
        val home = homeRepository(workScope(), settings.connection, FakeApiFactory(api))
        val viewModel = BridgeSettingsViewModel(settings, home, pairing).also { keepCollecting(it.uiState) }
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.configured)
        assertEquals("192.168.1.50", state.host)
        assertEquals("Hue Bridge", state.name)
        assertTrue(state.pinned)
        assertEquals(BridgeStatus.CONNECTED, state.status)

        api.fetchError = HueException.Unreachable()
        home.refresh(userInitiated = false)
        advanceUntilIdle()
        assertEquals(BridgeStatus.OFFLINE, viewModel.uiState.value.status)

        viewModel.disconnect()
        advanceUntilIdle()
        assertEquals(1, pairing.disconnected)
    }

    @Test
    fun `failed connections and missing configuration`() = runTest {
        api.fetchError = HueException.Unauthorized()
        settings.save(SampleConnection.copy(certificatePin = null))
        val home = homeRepository(workScope(), settings.connection, FakeApiFactory(api))
        val viewModel = BridgeSettingsViewModel(settings, home, pairing).also { keepCollecting(it.uiState) }
        advanceUntilIdle()

        assertEquals(BridgeStatus.ERROR, viewModel.uiState.value.status)
        assertEquals(HueError.UNAUTHORIZED, viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.pinned)

        settings.clear()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.configured)
    }
}
