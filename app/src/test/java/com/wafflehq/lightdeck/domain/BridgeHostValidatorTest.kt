package com.wafflehq.lightdeck.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BridgeHostValidatorTest {

    @Test
    fun `accepts ipv4 addresses and strips schemes`() {
        assertEquals("192.168.1.50", BridgeHostValidator.normalize(" 192.168.1.50 "))
        assertEquals("10.0.0.1", BridgeHostValidator.normalize("https://10.0.0.1/"))
        assertEquals("10.0.0.1", BridgeHostValidator.normalize("http://10.0.0.1"))
    }

    @Test
    fun `accepts host names and ipv6 literals in lower case`() {
        assertEquals("hue-bridge.local", BridgeHostValidator.normalize("Hue-Bridge.local"))
        assertEquals("fe80::1", BridgeHostValidator.normalize("[FE80::1]"))
    }

    @Test
    fun `rejects malformed or dangerous input`() {
        listOf(
            "",
            "256.1.1.1",
            "1.2.3",
            "01.2.3.4",
            "1234",
            "bridge/../api",
            "bridge?x=1",
            "a b",
            "-bridge",
            "bridge@evil.com",
            ":",
            "x".repeat(254),
        ).forEach { assertNull(it, BridgeHostValidator.normalize(it)) }
    }
}
