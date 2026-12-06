package com.wafflehq.homeserver.core.hue

import com.wafflehq.homeserver.core.hue.BridgeCredentials
import com.wafflehq.homeserver.core.hue.HostValidator
import com.wafflehq.homeserver.core.hue.HueBridgeClient
import com.wafflehq.homeserver.core.hue.HueDiscoveryClient
import com.wafflehq.homeserver.core.hue.HueEndpoint
import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.homeserver.core.hue.HueHttpClientFactory
import com.wafflehq.homeserver.core.hue.HuePairingClient
import com.wafflehq.homeserver.core.hue.HueStreamEvent
import com.wafflehq.homeserver.core.hue.PinMismatchException
import com.wafflehq.homeserver.core.hue.PinningTrustManager
import com.wafflehq.homeserver.core.hue.hasPinMismatch
import com.wafflehq.homeserver.core.hue.id
import com.wafflehq.homeserver.core.hue.type
import com.wafflehq.homeserver.core.testutil.Fixtures
import com.wafflehq.homeserver.core.testutil.HueTestServer
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.tls.HeldCertificate

class HueBridgeClientTest {
    private val server = HueTestServer()

    private fun client(pin: String? = server.pin) =
        HueBridgeClient(server.endpoint, "key-1", server.factory.create(server.endpoint, pin))

    @AfterTest
    fun tearDown() = server.close()

    @Test
    fun `resources are fetched with the app key`() = runBlocking {
        server.respond(body = Fixtures.text("/hue/resources.json"))
        val resources = client().resources()
        val request = server.server.takeRequest()
        assertEquals("/clip/v2/resource", request.url.encodedPath)
        assertEquals("key-1", request.headers[HueBridgeClient.APP_KEY_HEADER])
        assertTrue(resources.size > 20)
    }

    @Test
    fun `put sends json body and encodes path`() = runBlocking {
        server.respond(body = "{}")
        client().put("light", "../x", buildJsonObject { put("a", 1) })
        val request = server.server.takeRequest()
        assertEquals("PUT", request.method)
        assertEquals("/clip/v2/resource/light/..%2Fx", request.url.encodedPath)
        assertEquals("""{"a":1}""", request.body?.utf8())
    }

    @Test
    fun `http errors are mapped`() = runBlocking {
        server.respond(401)
        assertFailsWith<HueException.Unauthorized> { client().resources() }
        server.respond(404, """{"errors":[{"description":"not found"}]}""")
        assertFailsWith<HueException.NotFound> { client().put("light", "x", buildJsonObject {}) }
        server.respond(500, """{"errors":[{"description":"internal"}]}""")
        val api = assertFailsWith<HueException.Api> { client().resources() }
        assertEquals("internal", api.description)
        server.respond(503, "nope")
        assertEquals("HTTP 503", assertFailsWith<HueException.Api> { client().resources() }.description)
        server.respond(200, "[]")
        assertFailsWith<HueException.InvalidResponse> { client().resources() }
        server.respond(200, "{bad")
        assertFailsWith<HueException.InvalidResponse> { client().resources() }
    }

    @Test
    fun `wrong pin is reported as certificate mismatch`() = runBlocking {
        server.respond(body = "{}")
        assertFailsWith<HueException.CertificateMismatch> { client(pin = "sha256/other").resources() }
    }

    @Test
    fun `unreachable bridge is reported`() = runBlocking {
        val endpoint = HueEndpoint("localhost", 1)
        val client = HueBridgeClient(endpoint, "k", HueHttpClientFactory(OkHttpClient()).create(endpoint, null))
        assertFailsWith<HueException.Unreachable> { client.resources() }
    }

    @Test
    fun `event stream emits connected and parsed changes`() = runBlocking {
        val payload = """[{"type":"update","data":[{"id":"motion-1","type":"motion","motion":{"motion":true}}]},{"data":[]}]"""
        server.respond(
            body = "id: 1\ndata: $payload\n\n",
            headers = mapOf("Content-Type" to "text/event-stream"),
        )
        val events = client().events().take(2).toList()
        assertEquals(HueStreamEvent.Connected, events[0])
        val changes = assertIs<HueStreamEvent.Changes>(events[1])
        assertEquals("update", changes.kind)
        assertEquals("motion-1", changes.resources.single().id)
        val request = server.server.takeRequest()
        assertEquals("/eventstream/clip/v2", request.url.encodedPath)
        assertEquals("text/event-stream", request.headers["Accept"])
    }

    @Test
    fun `event stream failures close the flow`() = runBlocking {
        server.respond(code = 403)
        assertFailsWith<HueException.Unauthorized> { client().events().toList() }
        server.respond(body = "", headers = mapOf("Content-Type" to "text/event-stream"))
        val flow = client().events()
        assertFailsWith<HueException.Unreachable> { flow.toList() }
        assertFailsWith<HueException.CertificateMismatch> { client("sha256/x").events().first() }
    }

    @Test
    fun `garbage event data is ignored`() {
        assertEquals(emptyList(), client().parseEvents("nope"))
        assertEquals(emptyList(), client().parseEvents("{}"))
    }
}

class HuePairingClientTest {
    private val server = HueTestServer()
    private val pairing = HuePairingClient(server.factory, portOverride = server.server.port)

    @AfterTest
    fun tearDown() = server.close()

    @Test
    fun `fetch info observes pin`() = runBlocking {
        server.respond(body = """{"name":"Bridge","bridgeid":"001788FFFE000001"}""")
        val info = pairing.fetchInfo("localhost", null)
        assertEquals("001788fffe000001", info.bridgeId)
        assertEquals("Bridge", info.name)
        assertEquals(server.pin, info.pin)
        assertEquals("/api/config", server.server.takeRequest().url.encodedPath)
    }

    @Test
    fun `fetch info rejects bad answers`() = runBlocking {
        server.respond(500)
        assertFailsWith<HueException.Api> { pairing.fetchInfo("localhost", null) }
        server.respond(body = """{"name":"x"}""")
        assertFailsWith<HueException.InvalidResponse> { pairing.fetchInfo("localhost", null) }
        server.respond(body = "[1]")
        assertFailsWith<HueException.InvalidResponse> { pairing.fetchInfo("localhost", null) }
    }

    @Test
    fun `create app key handles success and errors`() = runBlocking {
        server.respond(body = """[{"success":{"username":"user","clientkey":"ck"}}]""")
        assertEquals(BridgeCredentials("user", "ck"), pairing.createAppKey("localhost", server.pin, "app#dev"))
        val request = server.server.takeRequest()
        assertEquals("""{"devicetype":"app#dev","generateclientkey":true}""", request.body?.utf8())

        server.respond(body = """[{"error":{"type":101,"description":"link button not pressed"}}]""")
        assertFailsWith<HueException.LinkButtonNotPressed> { pairing.createAppKey("localhost", server.pin, "a") }
        server.respond(body = """[{"error":{"type":7,"description":"other"}}]""")
        assertEquals("other", assertFailsWith<HueException.Api> { pairing.createAppKey("localhost", server.pin, "a") }.description)
        server.respond(body = """[{"success":{}}]""")
        assertFailsWith<HueException.InvalidResponse> { pairing.createAppKey("localhost", server.pin, "a") }
        server.respond(body = """[{}]""")
        assertFailsWith<HueException.InvalidResponse> { pairing.createAppKey("localhost", server.pin, "a") }
        server.respond(body = """[]""")
        assertFailsWith<HueException.InvalidResponse> { pairing.createAppKey("localhost", server.pin, "a") }
        server.respond(code = 500)
        assertFailsWith<HueException.Api> { pairing.createAppKey("localhost", server.pin, "a") }
    }

    @Test
    fun `verify app key maps status codes`() = runBlocking {
        server.respond(body = "{}")
        pairing.verifyAppKey("localhost", server.pin, "k")
        assertEquals("k", server.server.takeRequest().headers[HueBridgeClient.APP_KEY_HEADER])
        server.respond(code = 403)
        assertFailsWith<HueException.Unauthorized> { pairing.verifyAppKey("localhost", server.pin, "k") }
        server.respond(code = 500)
        assertFailsWith<HueException.Api> { pairing.verifyAppKey("localhost", server.pin, "k") }
    }

    @Test
    fun `default endpoint uses https port 443`() {
        assertEquals(HueEndpoint("h"), HuePairingClient(server.factory).endpoint("h"))
    }
}

class HueDiscoveryClientTest {
    private val server = MockWebServer().apply { start() }
    private val client = HueDiscoveryClient(OkHttpClient(), server.url("/").toString().toHttpUrl())

    @AfterTest
    fun tearDown() = server.close()

    @Test
    fun `discovery lists valid bridges once`() = runBlocking {
        server.enqueue(
            MockResponse.Builder().body(
                """[{"id":"ABC","internalipaddress":"192.168.1.2"},{"id":"DEF","internalipaddress":"192.168.1.2"},
                   {"id":"X","internalipaddress":"999.1.1.1"},{"internalipaddress":"1.1.1.1"},"junk"]""",
            ).build(),
        )
        assertEquals(listOf(com.wafflehq.homeserver.shared.model.DiscoveredBridgeDto("abc", "192.168.1.2")), client.discover())
    }

    @Test
    fun `discovery errors`() = runBlocking {
        server.enqueue(MockResponse.Builder().code(429).build())
        assertFailsWith<HueException.Api> { client.discover() }
        server.enqueue(MockResponse.Builder().body("{}").build())
        assertFailsWith<HueException.InvalidResponse> { client.discover() }
        server.enqueue(MockResponse.Builder().body("[").build())
        assertFailsWith<HueException.InvalidResponse> { client.discover() }
    }
}

class HostValidatorAndPinningTest {

    @Test
    fun `hosts are normalized`() {
        assertEquals("192.168.2.10", HostValidator.normalize(" https://192.168.2.10/ "))
        assertEquals("fe80::1", HostValidator.normalize("[fe80::1]"))
        assertEquals("bridge.local", HostValidator.normalize("bridge.local"))
        assertNull(HostValidator.normalize(""))
        assertNull(HostValidator.normalize("300.1.1.1"))
        assertNull(HostValidator.normalize("a b"))
        assertNull(HostValidator.normalize("1:2"))
    }

    @Test
    fun `trust manager checks chain and pin`() {
        val cert = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build().certificate as X509Certificate
        val pin = PinningTrustManager.pinOf(cert)
        var observed: String? = null
        PinningTrustManager(null) { observed = it }.checkServerTrusted(arrayOf(cert), "RSA")
        assertEquals(pin, observed)
        PinningTrustManager(pin) {}.checkServerTrusted(arrayOf(cert), "RSA")
        assertFailsWith<PinMismatchException> { PinningTrustManager("sha256/x") {}.checkServerTrusted(arrayOf(cert), "RSA") }
        assertFailsWith<CertificateException> { PinningTrustManager(null) {}.checkServerTrusted(emptyArray(), "RSA") }
        assertFailsWith<CertificateException> { PinningTrustManager(null) {}.checkClientTrusted(arrayOf(cert), "RSA") }
        assertEquals(0, PinningTrustManager(null) {}.acceptedIssuers.size)
        assertTrue(RuntimeException(PinMismatchException()).hasPinMismatch())
    }
}
