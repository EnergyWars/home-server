package com.wafflehq.homeserver.core.valve

import kotlinx.coroutines.delay
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

class ShellyRpcChannel(private val link: GattLink, private val pollIntervalMs: Long = POLL_INTERVAL_MS) {
    private var lastId = 0

    suspend fun call(method: String, params: JsonObject): JsonObject? {
        val id = ++lastId
        send(request(id, method, params))
        return result(awaitResponse(id))
    }

    private fun request(id: Int, method: String, params: JsonObject): ByteArray = buildJsonObject {
        put("id", id)
        put("src", SOURCE)
        put("method", method)
        put("params", params)
    }.toString().encodeToByteArray()

    private suspend fun send(payload: ByteArray) {
        link.write(ShellyRpcUuids.TX_CONTROL, ByteBuffer.allocate(LENGTH_BYTES).putInt(payload.size).array())
        val chunkSize = link.maxChunkSize.coerceAtLeast(1)
        for (start in payload.indices step chunkSize) {
            link.write(ShellyRpcUuids.DATA, payload.copyOfRange(start, minOf(start + chunkSize, payload.size)))
        }
    }

    private suspend fun awaitResponseLength(): Int {
        repeat(POLL_ATTEMPTS) {
            val value = link.read(ShellyRpcUuids.RX_CONTROL)
            if (value.size >= LENGTH_BYTES) {
                val length = ByteBuffer.wrap(value).int
                if (length < 0 || length > MAX_RESPONSE_BYTES) throw protocolError("response length $length")
                if (length > 0) return length
            }
            delay(pollIntervalMs)
        }
        throw ValveException(ValveError.UNREACHABLE, "no RPC response")
    }

    private suspend fun receive(length: Int): String {
        val buffer = ByteArrayOutputStream(length)
        while (buffer.size() < length) {
            val chunk = link.read(ShellyRpcUuids.DATA)
            if (chunk.isEmpty()) throw protocolError("empty response chunk")
            buffer.write(chunk)
        }
        return buffer.toByteArray().decodeToString(0, length)
    }

    private suspend fun awaitResponse(id: Int): JsonObject {
        repeat(MAX_FRAMES) {
            val frame = receive(awaitResponseLength())
            val body = parse(frame) as? JsonObject ?: throw protocolError("response is not an object")
            if ((body["id"] as? JsonPrimitive)?.intOrNull == id) return body
        }
        throw protocolError("unexpected response id")
    }

    private fun result(body: JsonObject): JsonObject? {
        body["error"]?.let { throw ValveException(ValveError.REJECTED, it.toString().take(MAX_DETAIL_LENGTH)) }
        return body["result"] as? JsonObject
    }

    private fun parse(response: String): JsonElement = try {
        Json.parseToJsonElement(response)
    } catch (error: SerializationException) {
        throw ValveException(ValveError.PROTOCOL, "invalid JSON", error)
    }

    private fun protocolError(detail: String) = ValveException(ValveError.PROTOCOL, detail)

    private companion object {
        const val SOURCE = "home-server"
        const val LENGTH_BYTES = 4
        const val MAX_RESPONSE_BYTES = 16 * 1024
        const val MAX_DETAIL_LENGTH = 200
        const val MAX_FRAMES = 5
        const val POLL_ATTEMPTS = 75
        const val POLL_INTERVAL_MS = 200L
    }
}
