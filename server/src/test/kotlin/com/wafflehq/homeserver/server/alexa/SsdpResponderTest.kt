package com.wafflehq.homeserver.server.alexa

import com.wafflehq.homeserver.shared.alexa.AlexaConfigDto
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SsdpResponderTest {
    private val service = newAlexaService(FakeAlexaBackend())

    private suspend fun enable(enabled: Boolean = true) {
        service.load()
        service.save(AlexaConfigDto(enabled))
    }

    private fun search(target: String?, man: String? = "\"ssdp:discover\"", verb: String = "M-SEARCH * HTTP/1.1") = buildString {
        append(verb).append("\r\nHOST: 239.255.255.250:1900\r\n")
        man?.let { append("MAN: $it\r\n") }
        target?.let { append("ST: $it\r\n") }
        append("MX: 2\r\n\r\n")
    }

    @Test
    fun `search for all devices yields three announcements`() = runTest {
        enable()
        val replies = SsdpResponder(service).replies(search("ssdp:all"), "192.0.2.10")
        assertEquals(3, replies.size)
        assertEquals(
            listOf("upnp:rootdevice", service.identity.udn, "urn:schemas-upnp-org:device:basic:1"),
            replies.map { reply -> reply.lines().first { it.startsWith("ST:") }.removePrefix("ST: ") },
        )
        replies.forEach {
            assertTrue(it.startsWith("HTTP/1.1 200 OK\r\n"))
            assertTrue(it.contains("LOCATION: http://192.0.2.10:80/description.xml"))
            assertTrue(it.contains("hue-bridgeid: ${service.identity.bridgeId}"))
            assertTrue(it.endsWith("\r\n\r\n"))
        }
    }

    @Test
    fun `search for the basic device type is answered once case insensitively`() = runTest {
        enable()
        val replies = SsdpResponder(service).replies(search("URN:schemas-upnp-org:device:Basic:1"), "192.0.2.10")
        assertEquals(1, replies.size)
        assertTrue(replies.single().contains("USN: ${service.identity.udn}\r\n"))
        assertEquals(1, SsdpResponder(service).replies(search("upnp:rootdevice", man = "ssdp:discover"), "h").size)
        assertEquals(1, SsdpResponder(service).replies(search(service.identity.udn), "h").size)
    }

    @Test
    fun `location contains a non default port`() = runTest {
        val custom = newAlexaService(FakeAlexaBackend(), port = 8081)
        custom.load()
        custom.save(AlexaConfigDto(true))
        val reply = SsdpResponder(custom).replies(search("upnp:rootdevice"), "192.0.2.10").single()
        assertTrue(reply.contains("LOCATION: http://192.0.2.10:8081/description.xml"))
    }

    @Test
    fun `other requests are ignored`() = runTest {
        enable()
        val responder = SsdpResponder(service)
        assertTrue(responder.replies(search("other:type"), "h").isEmpty())
        assertTrue(responder.replies(search(null), "h").isEmpty())
        assertTrue(responder.replies(search("ssdp:all", man = null), "h").isEmpty())
        assertTrue(responder.replies(search("ssdp:all", man = "ssdp:other"), "h").isEmpty())
        assertTrue(responder.replies(search("ssdp:all", verb = "NOTIFY * HTTP/1.1"), "h").isEmpty())
        assertTrue(responder.replies("", "h").isEmpty())
        assertTrue(responder.replies("M-SEARCH * HTTP/1.1\r\nbroken line\r\n\r\n", "h").isEmpty())
    }

    @Test
    fun `nothing is announced while disabled`() = runTest {
        enable(enabled = false)
        assertTrue(SsdpResponder(service).replies(search("ssdp:all"), "h").isEmpty())
    }
}
