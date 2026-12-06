package com.wafflehq.lightdeck.data.repository

import com.wafflehq.homeserver.core.hue.HueDiscoveryClient
import com.wafflehq.homeserver.core.hue.HueEndpoint
import com.wafflehq.homeserver.core.hue.HuePairingClient
import com.wafflehq.homeserver.core.testutil.HueTestServer
import com.wafflehq.lightdeck.data.settings.BridgeSettingsRepository
import com.wafflehq.lightdeck.domain.model.BridgeConnection
import com.wafflehq.lightdeck.domain.model.BridgeInfo
import com.wafflehq.lightdeck.testutil.FakeCipher
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BridgePairingServiceTest {

    private val server = HueTestServer()
    private val settings = BridgeSettingsRepository(FakePreferencesDataStore(), FakeCipher())
    private val trust = HandshakeCertificates.Builder().addTrustedCertificate(server.certificate.certificate).build()
    private val service = BridgePairingService(
        pairingClient = HuePairingClient(server.factory, portOverride = server.endpoint.port),
        discoveryClient = HueDiscoveryClient(
            OkHttpClient.Builder().sslSocketFactory(trust.sslSocketFactory(), trust.trustManager).build(),
            server.server.url("/"),
        ),
        settings = settings,
        deviceType = "lightdeck#test",
    )

    @After
    fun tearDown() = server.close()

    private fun info() = BridgeInfo(server.endpoint.host, "bridge", "Hue", server.pin)

    @Test
    fun `pairing stores the new connection`() = runTest {
        server.respond(body = """[{"success":{"username":"fresh"}}]""")

        val connection = service.pair(info())

        val expected = BridgeConnection(server.endpoint.host, "fresh", server.pin, "bridge", "Hue")
        assertEquals(expected, connection)
        assertEquals(expected, settings.connection.first())
    }

    @Test
    fun `existing keys are trimmed verified and stored`() = runTest {
        server.respond(body = """{"data":[]}""")

        service.connectWithKey(info(), "  key  ")

        assertEquals("key", settings.connection.first()?.appKey)
        service.disconnect()
        assertNull(settings.connection.first())
    }

    @Test
    fun `discovery and inspection delegate to the clients`() = runTest {
        server.respond(body = """[{"id":"ABC","internalipaddress":"10.0.0.2"}]""")
        server.respond(body = """{"name":"Hue","bridgeid":"ABC"}""")

        assertEquals("10.0.0.2", service.discover().single().host)
        val info = service.inspect(server.endpoint.host)
        assertEquals("abc", info.bridgeId)
        assertEquals(server.pin, info.certificatePin)
    }

    @Test
    fun `inspect uses the default https port`() {
        assertEquals(443, HueEndpoint("x").port)
        assertEquals("lightdeck#android", BridgePairingService.DEFAULT_DEVICE_TYPE)
    }
}
