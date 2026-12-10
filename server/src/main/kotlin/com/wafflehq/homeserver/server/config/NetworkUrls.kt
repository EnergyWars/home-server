package com.wafflehq.homeserver.server.config

import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUrls {
    private val wildcards = setOf("0.0.0.0", "::", "[::]")

    fun forPort(host: String, port: Int, addresses: () -> List<String> = ::localAddresses): List<String> {
        val hosts = if (host in wildcards) addresses() else listOf(host)
        return hosts.map { if (port == HTTP_PORT) "http://$it" else "http://$it:$port" }
    }

    fun localAddresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { nif -> nif.inetAddresses.toList().filterIsInstance<Inet4Address>().map { it.hostAddress } }
    }.getOrDefault(emptyList())

    private const val HTTP_PORT = 80
}
