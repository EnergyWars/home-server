package com.wafflehq.homeserver.server.alexa

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketAddress

class SsdpListener(private val responder: SsdpResponder) : AutoCloseable {
    private val log = LoggerFactory.getLogger(SsdpListener::class.java)
    private var job: Job? = null

    @Volatile private var socket: MulticastSocket? = null

    @Volatile private var closed = false

    fun start(scope: CoroutineScope) {
        job = scope.launch(Dispatchers.IO) {
            while (isActive) {
                try {
                    listen()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: IOException) {
                    if (closed) return@launch
                    log.warn("SSDP listener failed: {}", error.message)
                }
                delay(RETRY_MS)
            }
        }
    }

    private suspend fun listen() {
        val group = InetAddress.getByName(GROUP)
        MulticastSocket(null as SocketAddress?).use { multicast ->
            socket = multicast
            multicast.reuseAddress = true
            multicast.bind(InetSocketAddress(PORT))
            joinAll(multicast, group)
            val buffer = ByteArray(BUFFER_SIZE)
            while (currentCoroutineContext().isActive) {
                val packet = DatagramPacket(buffer, buffer.size)
                multicast.receive(packet)
                handle(multicast, packet)
            }
        }
    }

    private fun joinAll(multicast: MulticastSocket, group: InetAddress) {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && it.supportsMulticast() && !it.isLoopback && it.inetAddresses.toList().any { a -> a is Inet4Address } }
            .forEach { nif ->
                runCatching { multicast.joinGroup(InetSocketAddress(group, PORT), nif) }
                    .onFailure { log.warn("SSDP join failed on {}: {}", nif.name, it.message) }
            }
    }

    private fun handle(multicast: MulticastSocket, packet: DatagramPacket) {
        val request = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
        val host = localAddressFor(packet.address, packet.port) ?: return
        val replies = responder.replies(request, host)
        if (replies.isNotEmpty()) log.info("SSDP search from {} answered with {} replies", packet.address.hostAddress, replies.size)
        replies.forEach { reply ->
            val bytes = reply.toByteArray(Charsets.UTF_8)
            multicast.send(DatagramPacket(bytes, bytes.size, packet.address, packet.port))
        }
    }

    private fun localAddressFor(remote: InetAddress, port: Int): String? = runCatching {
        DatagramSocket().use {
            it.connect(remote, port)
            it.localAddress.hostAddress
        }
    }.getOrNull()

    override fun close() {
        closed = true
        job?.cancel()
        socket?.close()
    }

    private companion object {
        const val GROUP = "239.255.255.250"
        const val PORT = 1900
        const val BUFFER_SIZE = 2048
        const val RETRY_MS = 5_000L
    }
}
