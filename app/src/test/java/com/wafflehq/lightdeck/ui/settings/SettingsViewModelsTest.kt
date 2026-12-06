package com.wafflehq.lightdeck.ui.settings

import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.data.connection.ServerConnection
import com.wafflehq.lightdeck.data.connection.ServerConnectionStore
import com.wafflehq.lightdeck.testutil.ServerHomeFixture
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.homeserver.shared.model.BridgeStatusDto
import com.wafflehq.homeserver.shared.model.ErrorCodes
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.PlainCipher
import com.wafflehq.lightdeck.testutil.ServerTestData
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ServerConnectionViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeHomeServerApi()
    private val repository = ServerHomeFixture(api).data
    private val store = ServerConnectionStore(FakePreferencesDataStore(), PlainCipher)
    private val probed = mutableListOf<ServerConnection>()
    private var probeFailure: Exception? = null
    private val probe = com.wafflehq.lightdeck.data.api.ServerProbe { connection ->
        probed += connection
        probeFailure?.let { throw it }
        ServerTestData.status
    }
    private val token = "t".repeat(24)

    @Test
    fun `connect validates url and token`() = runTest {
        val viewModel = ServerConnectionViewModel(store, probe, repository)

        viewModel.setUrl("ftp://pi")
        viewModel.connect()
        assertEquals(UiText.Res(R.string.connection_url_invalid), viewModel.error.value)

        viewModel.setUrl("pi")
        viewModel.setToken("short")
        viewModel.connect()
        assertEquals(UiText.Res(R.string.connection_token_invalid), viewModel.error.value)
        assertTrue(probed.isEmpty())
    }

    @Test
    fun `successful connect stores connection and loads data`() = runTest {
        val viewModel = ServerConnectionViewModel(store, probe, repository)
        viewModel.setUrl("pi")
        viewModel.setToken(" $token ")

        viewModel.connect()

        val form = viewModel.form.value
        assertEquals("http://pi:8080/", form.url)
        assertEquals("", form.token)
        assertTrue(form.hasStoredToken && form.saved)
        assertEquals(ServerTestData.status, form.status)
        assertEquals(token, store.current()?.token)
        assertEquals(ServerTestData.snapshot, repository.data.value.snapshot)
    }

    @Test
    fun `stored token is reused and form restored`() = runTest {
        store.save(ServerConnection("http://pi:8080/".toHttpUrl(), token))
        val viewModel = ServerConnectionViewModel(store, probe, repository)

        assertEquals("http://pi:8080/", viewModel.form.value.url)
        assertTrue(viewModel.form.value.hasStoredToken)

        viewModel.setUrl("pi:9000")
        viewModel.connect()

        assertEquals(token, probed.single().token)
        assertEquals("http://pi:9000/", store.current()?.baseUrl.toString())
    }

    @Test
    fun `probe failure keeps old connection`() = runTest {
        probeFailure = ServerException(ErrorCodes.UNAUTHORIZED)
        val viewModel = ServerConnectionViewModel(store, probe, repository)
        viewModel.setUrl("pi")
        viewModel.setToken(token)

        viewModel.connect()

        assertEquals(UiText.Res(R.string.error_token_rejected), viewModel.error.value)
        assertNull(store.current())
    }

    @Test
    fun `disconnect clears everything`() = runTest {
        store.save(ServerConnection("http://pi:8080/".toHttpUrl(), token))
        repository.refreshAll()
        val viewModel = ServerConnectionViewModel(store, probe, repository)

        viewModel.disconnect()

        assertNull(store.current())
        assertNull(repository.data.value.status)
        assertEquals(ConnectionForm(), viewModel.form.value)
    }
}

class BridgeViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeHomeServerApi()
    private val repository = ServerHomeFixture(api).data

    @Test
    fun `loads status and prefills host`() {
        val viewModel = BridgeViewModel(api, repository)

        assertEquals(ServerTestData.status.bridge, viewModel.bridge.value.status)
        assertEquals("192.0.2.10", viewModel.bridge.value.host)
    }

    @Test
    fun `discover fills host when empty`() {
        api.bridgeStatus = BridgeStatusDto(configured = false)
        val viewModel = BridgeViewModel(api, repository)

        viewModel.discover()

        assertEquals(api.discovered, viewModel.bridge.value.discovered)
        assertEquals("192.0.2.10", viewModel.bridge.value.host)
    }

    @Test
    fun `pair app key and forget`() {
        val viewModel = BridgeViewModel(api, repository)
        viewModel.setHost(" 192.0.2.20 ")
        viewModel.pair()
        viewModel.setAppKey(" key ")
        viewModel.useAppKey()

        assertTrue(api.calls.contains("pairBridge(192.0.2.20)"))
        assertTrue(api.calls.contains("useAppKey(192.0.2.20,key)"))
        assertEquals("", viewModel.bridge.value.appKey)
        assertEquals(ServerTestData.snapshot, repository.data.value.snapshot)

        viewModel.forget()
        assertFalse(viewModel.bridge.value.status!!.configured)
    }

    @Test
    fun `link button error is shown`() {
        api.failures["pairBridge"] = ServerException(ErrorCodes.LINK_BUTTON_NOT_PRESSED)
        val viewModel = BridgeViewModel(api, repository)

        viewModel.pair()

        assertEquals(UiText.Res(R.string.error_server_link_button), viewModel.error.value)
    }
}

class ServerOptionsViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeHomeServerApi()

    @Test
    fun `loads and saves clamped settings`() {
        val viewModel = ServerOptionsViewModel(api)
        assertEquals(52.5, viewModel.form.value.latitude)
        assertTrue(viewModel.form.value.loaded)

        viewModel.update { it.copy(valvePollMinutes = 0, eventRetentionDays = 999) }
        assertFalse(viewModel.form.value.saved)
        viewModel.save()

        assertEquals(1, api.serverSettings.valvePollMinutes)
        assertEquals(365, api.serverSettings.eventRetentionDays)
        assertTrue(viewModel.form.value.saved)
    }

    @Test
    fun `location must be complete and in range`() {
        val viewModel = ServerOptionsViewModel(api)

        viewModel.update { it.copy(longitude = null) }
        viewModel.save()
        assertEquals(UiText.Res(R.string.options_location_invalid), viewModel.error.value)

        viewModel.update { it.copy(latitude = 95.0, longitude = 10.0) }
        viewModel.save()
        assertEquals(UiText.Res(R.string.options_location_invalid), viewModel.error.value)

        viewModel.update { it.copy(latitude = 10.0, longitude = 200.0) }
        viewModel.save()
        assertFalse(api.calls.contains("saveSettings"))

        viewModel.update { it.copy(latitude = null, longitude = null) }
        viewModel.save()
        assertNull(api.serverSettings.latitude)
    }
}
