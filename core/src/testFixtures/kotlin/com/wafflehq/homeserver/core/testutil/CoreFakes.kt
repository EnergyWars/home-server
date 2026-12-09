package com.wafflehq.homeserver.core.testutil

import com.wafflehq.homeserver.core.hue.HueBridgeApi
import com.wafflehq.homeserver.core.hue.HueEndpoint
import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.homeserver.core.hue.HueHttpClientFactory
import com.wafflehq.homeserver.core.hue.HueStreamEvent
import com.wafflehq.homeserver.core.hue.PinningTrustManager
import com.wafflehq.homeserver.core.hue.id
import com.wafflehq.homeserver.core.hue.type
import com.wafflehq.homeserver.core.valve.BleAdvertisement
import com.wafflehq.homeserver.core.valve.BleRadio
import com.wafflehq.homeserver.core.valve.GattLink
import com.wafflehq.homeserver.core.valve.ShellyRpcUuids
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveException
import java.nio.ByteBuffer
import java.security.cert.X509Certificate
import java.util.UUID
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
object Fixtures {
    fun text(path: String): String =
        checkNotNull(Fixtures::class.java.getResource(path)) { "missing $path" }.readText()

    fun hueResources(): List<JsonObject> =
        Json.parseToJsonElement(text("/hue/resources.json")).jsonObject.getValue("data").jsonArray.map { it.jsonObject }
}

class FakeHueApi(var resources: List<JsonObject> = Fixtures.hueResources()) : HueBridgeApi {
    val puts = mutableListOf<Triple<String, String, JsonObject>>()
    val stream = Channel<HueStreamEvent>(Channel.UNLIMITED)
    var resourceError: HueException? = null
    var putError: HueException? = null
    var streamFails = false
    var fetchCount = 0

    override suspend fun resources(): List<JsonObject> {
        fetchCount++
        resourceError?.let { throw it }
        return resources
    }

    override suspend fun put(type: String, id: String, body: JsonObject) {
        putError?.let { throw it }
        puts += Triple(type, id, body)
    }

    override fun events(): Flow<HueStreamEvent> =
        if (streamFails) flow { throw HueException.Unreachable() } else stream.consumeAsFlow()
}

class FakeValveDevice(
    var current: Double = 20.5,
    var target: Double = 21.0,
    var position: Int = 35,
    var boost: Boolean = false,
    var offset: Double = 0.0,
    var thermostatEnabled: Boolean = true,
    var childLock: Boolean = false,
    var errors: List<String> = emptyList(),
    var minPosition: Int = 0,
) {
    var externalTemperature: Double? = null
    var clock: Pair<Long, Int>? = null
    val calls = mutableListOf<String>()
    var calibrations = 0
    var rejectMethod: String? = null
    var garbageResponse = false
    var silent = false
    var dropMethod: String? = null
    var drops = 0

    private fun rpcError(id: Int): String = buildJsonObject {
        put("id", id)
        put("error", buildJsonObject { put("code", -103); put("message", "rejected") })
    }.toString()

    fun handle(request: JsonObject): String {
        val method = (request["method"] as JsonPrimitive).content
        val id = (request["id"] as JsonPrimitive).content.toInt()
        calls += method
        if (garbageResponse) return "not json"
        if (method == rejectMethod) {
            return buildJsonObject {
                put("id", id)
                put("error", buildJsonObject { put("code", -103); put("message", "rejected") })
            }.toString()
        }
        val params = request["params"] as JsonObject
        val result: JsonElement? = when (method) {
            "TRV.GetStatus" -> buildJsonObject {
                put("id", 0)
                put("current_C", current)
                put("target_C", target)
                put("pos", position)
                if (boost) put("boost", buildJsonObject { put("started_at", 1); put("duration", 60) })
                put("errors", buildJsonArray { errors.forEach { add(JsonPrimitive(it)) } })
            }
            "TRV.SetTarget" -> {
                target = (params["target_C"] as JsonPrimitive).content.toDouble()
                null
            }
            "TRV.GetConfig" -> buildJsonObject {
                put("id", 0)
                put("enable", thermostatEnabled)
                put("min_valve_position", minPosition)
            }
            "TRV.SetConfig" -> {
                val config = params["config"] as JsonObject
                (config["enable"] as JsonPrimitive?)?.let { thermostatEnabled = it.content.toBoolean() }
                (config["min_valve_position"] as JsonPrimitive?)?.let { minPosition = it.content.toInt() }
                buildJsonObject { put("restart_required", false) }
            }
            "TRV.SetPosition" -> {
                if (thermostatEnabled) return rpcError(id)
                position = (params["pos"] as JsonPrimitive).content.toInt()
                null
            }
            "Sys.GetConfig" -> buildJsonObject { putJsonObject("ui") { put("lock", childLock) } }
            "Sys.SetConfig" -> {
                val ui = (params["config"] as JsonObject)["ui"] as JsonObject
                childLock = (ui["lock"] as JsonPrimitive).content.toBoolean()
                buildJsonObject { put("restart_required", false) }
            }
            "TRV.SetExternalTemperature" -> {
                externalTemperature = (params["t_C"] as JsonPrimitive?)?.content?.toDouble()
                null
            }
            "Sys.SetTime" -> {
                clock = (params["unixtime"] as JsonPrimitive).content.toLong() to (params["offset"] as JsonPrimitive).content.toInt()
                null
            }
            "TRV.SetBoost" -> {
                boost = true
                null
            }
            "TRV.ClearBoost" -> {
                boost = false
                null
            }
            "TRV.Calibrate" -> {
                calibrations++
                errors = errors - "not_calibrated"
                null
            }
            "Temperature.GetConfig" -> buildJsonObject { put("id", 0); put("offset_C", offset) }
            "Temperature.SetConfig" -> {
                offset = ((params["config"] as JsonObject)["offset_C"] as JsonPrimitive).content.toDouble()
                buildJsonObject { put("restart_required", false) }
            }
            else -> null
        }
        return buildJsonObject {
            put("id", id)
            put("src", "shellyblutrv")
            if (result != null) put("result", result) else put("result", JsonObject(emptyMap()))
        }.toString()
    }
}

class FakeGattLink(private val device: FakeValveDevice, override val maxChunkSize: Int = 20) : GattLink {
    private var expected = 0
    private val incoming = StringBuilder()
    private var response = ByteArray(0)
    private var responseOffset = 0
    var closed = false
    var extraFrameBefore: String? = null

    private fun drops(request: JsonObject): Boolean {
        val method = (request["method"] as JsonPrimitive).content
        if (method != device.dropMethod || device.drops == 0) return false
        device.drops--
        return true
    }

    override suspend fun write(characteristic: UUID, value: ByteArray) {
        when (characteristic) {
            ShellyRpcUuids.TX_CONTROL -> {
                expected = ByteBuffer.wrap(value).int
                incoming.clear()
            }
            ShellyRpcUuids.DATA -> {
                incoming.append(value.decodeToString())
                if (incoming.length >= expected) {
                    val request = Json.parseToJsonElement(incoming.toString()).jsonObject
                    if (drops(request)) throw ValveException(ValveError.UNREACHABLE, "Operation failed with ATT error: 0x0e")
                    val answer = device.handle(request)
                    val extra = extraFrameBefore
                    extraFrameBefore = null
                    response = if (device.silent) ByteArray(0) else (extra ?: answer).encodeToByteArray()
                    pending = if (extra != null) answer.encodeToByteArray() else null
                    responseOffset = 0
                }
            }
        }
    }

    private var pending: ByteArray? = null

    override suspend fun read(characteristic: UUID): ByteArray = when (characteristic) {
        ShellyRpcUuids.RX_CONTROL -> {
            if (responseOffset >= response.size && pending != null) {
                response = pending!!
                pending = null
                responseOffset = 0
            }
            ByteBuffer.allocate(4).putInt(if (responseOffset >= response.size) 0 else response.size).array()
        }
        ShellyRpcUuids.DATA -> {
            val end = minOf(responseOffset + maxChunkSize, response.size)
            response.copyOfRange(responseOffset, end).also { responseOffset = end }
        }
        else -> ByteArray(0)
    }

    override fun close() {
        closed = true
    }
}

class FakeBleRadio(
    val device: FakeValveDevice = FakeValveDevice(),
    override var available: Boolean = true,
) : BleRadio {
    var advertisements: List<BleAdvertisement> = emptyList()
    val paired = mutableListOf<String>()
    val removed = mutableListOf<String>()
    var connectFailures = 0
    var pairError: ValveException? = null
    var connects = 0
    var lastLink: FakeGattLink? = null
    val live = MutableSharedFlow<BleAdvertisement>(extraBufferCapacity = 64)

    override fun advertisements(): Flow<BleAdvertisement> = live

    override suspend fun scan(durationMs: Long): List<BleAdvertisement> {
        if (!available) throw ValveException(ValveError.BLUETOOTH_UNAVAILABLE)
        return advertisements
    }

    override suspend fun pair(address: String) {
        pairError?.let { throw it }
        paired += address
    }

    override suspend fun connect(address: String): GattLink {
        connects++
        if (connectFailures > 0) {
            connectFailures--
            throw ValveException(ValveError.UNREACHABLE, "connect failed")
        }
        return FakeGattLink(device).also { lastLink = it }
    }

    override suspend fun remove(address: String) {
        removed += address
    }
}

fun hueUpdate(vararg resources: JsonObject) = HueStreamEvent.Changes("update", resources.toList())

fun jsonArrayOf(vararg items: JsonElement) = JsonArray(items.toList())

class HueTestServer : AutoCloseable {
    val certificate: HeldCertificate = HeldCertificate.Builder()
        .commonName("001788fffe000001")
        .addSubjectAlternativeName("localhost")
        .build()

    val server = MockWebServer()

    init {
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory())
        server.start()
    }

    val endpoint: HueEndpoint get() = HueEndpoint(server.hostName, server.port)

    val pin: String get() = PinningTrustManager.pinOf(certificate.certificate as X509Certificate)

    val factory = HueHttpClientFactory(OkHttpClient())

    fun respond(code: Int = 200, body: String = "", headers: Map<String, String> = emptyMap()) {
        val builder = MockResponse.Builder().code(code).body(body)
        headers.forEach { (k, v) -> builder.addHeader(k, v) }
        server.enqueue(builder.build())
    }

    override fun close() = server.close()
}
