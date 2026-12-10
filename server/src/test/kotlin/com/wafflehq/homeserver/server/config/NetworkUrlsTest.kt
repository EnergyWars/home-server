package com.wafflehq.homeserver.server.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NetworkUrlsTest {

    @Test
    fun `wildcard hosts expand to every local address`() {
        val addresses = { listOf("192.0.2.5", "198.51.100.7") }
        assertEquals(listOf("http://192.0.2.5:8080", "http://198.51.100.7:8080"), NetworkUrls.forPort("0.0.0.0", 8080, addresses))
        assertEquals(listOf("http://192.0.2.5:8080"), NetworkUrls.forPort("::", 8080) { listOf("192.0.2.5") })
    }

    @Test
    fun `explicit hosts and the http port are kept`() {
        assertEquals(listOf("http://127.0.0.1:9000"), NetworkUrls.forPort("127.0.0.1", 9000) { error("unused") })
        assertEquals(listOf("http://192.0.2.5"), NetworkUrls.forPort("0.0.0.0", 80) { listOf("192.0.2.5") })
    }

    @Test
    fun `local addresses are plain ipv4 literals`() {
        NetworkUrls.localAddresses().forEach { assertTrue(Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$").matches(it)) }
    }
}
