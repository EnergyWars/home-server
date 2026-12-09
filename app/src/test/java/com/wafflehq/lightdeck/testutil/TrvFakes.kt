package com.wafflehq.lightdeck.testutil

import com.wafflehq.lightdeck.data.trv.GuardedThermostatControl
import com.wafflehq.lightdeck.data.trv.HeatingLockCache
import com.wafflehq.lightdeck.data.trv.HeatingLocks
import com.wafflehq.lightdeck.data.trv.SyncedHeatingLocks
import com.wafflehq.homeserver.core.valve.ShellyValveClient
import com.wafflehq.homeserver.core.valve.ValveClientTiming
import com.wafflehq.lightdeck.data.connection.ConnectionMode
import com.wafflehq.lightdeck.data.connection.ControlRoute
import com.wafflehq.lightdeck.data.connection.ServerConnection
import com.wafflehq.lightdeck.data.trv.DirectThermostatControl
import com.wafflehq.lightdeck.data.trv.RoutedThermostatControl
import com.wafflehq.lightdeck.data.trv.ServerThermostatControl
import com.wafflehq.lightdeck.data.trv.ThermostatClient
import com.wafflehq.lightdeck.data.trv.ThermostatDirectory
import com.wafflehq.lightdeck.data.trv.TrvSettingsRepository
import com.wafflehq.lightdeck.data.trv.TrvStatusListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ShellyRpcUuids
import com.wafflehq.homeserver.core.valve.GattLink
import com.wafflehq.lightdeck.data.trv.TrvRadio
import com.wafflehq.lightdeck.data.trv.TrvScanMode
import com.wafflehq.lightdeck.domain.trv.TrvAdvertisement
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.UUID

const val TRV_ADDRESS = "AA:BB:CC:DD:EE:FF"

fun trvAdvertisement(
    address: String = TRV_ADDRESS,
    name: String? = "SBTR-001AEU",
    rssi: Int = -60,
    shelly: Boolean = true,
    bthome: ByteArray? = null,
) = TrvAdvertisement(address, name, rssi, shelly, bthome)

class FakeThermostat {
    var current = 19.5
    var target = 21.0
    var valve = 40
    var boost = false
    var offset = 0.0
    var minPosition = 0
    var enabled = true
    var errors: List<String> = emptyList()
    val methods = mutableListOf<String>()
    var responseOverride: ((id: Int, method: String) -> String)? = null

    fun handle(request: JsonObject): String {
        val id = request.getValue("id").jsonPrimitive.int
        val method = request.getValue("method").jsonPrimitive.content
        val params = request.getValue("params").jsonObject
        methods += method
        responseOverride?.let { return it(id, method) }
        val result = when (method) {
            "TRV.SetTarget" -> {
                target = params.getValue("target_C").jsonPrimitive.double
                "null"
            }
            "TRV.SetBoost" -> {
                boost = true
                "null"
            }
            "TRV.ClearBoost" -> {
                boost = false
                "null"
            }
            "TRV.SetConfig" -> {
                val config = params.getValue("config").jsonObject
                config["enable"]?.let { enabled = it.jsonPrimitive.boolean }
                config["min_valve_position"]?.let { minPosition = it.jsonPrimitive.int }
                "null"
            }
            "TRV.GetConfig" -> """{"id":0,"enable":$enabled,"min_valve_position":$minPosition}"""
            "Temperature.SetConfig" -> {
                offset = params.getValue("config").jsonObject.getValue("offset_C").jsonPrimitive.double
                "null"
            }
            "Temperature.GetConfig" -> """{"id":0,"offset_C":$offset}"""
            "TRV.Calibrate" -> {
                errors = errors - "not_calibrated"
                "null"
            }
            else -> status()
        }
        return """{"id":$id,"result":$result}"""
    }

    private fun status(): String {
        val boostJson = if (boost) ""","boost":{"duration":1800}""" else ""
        val errorJson = errors.joinToString(",") { "\"$it\"" }
        return """{"pos":$valve,"current_C":${current + offset},"target_C":$target,"errors":[$errorJson]$boostJson}"""
    }
}

class FakeGattLink(
    private val thermostat: FakeThermostat,
    override val maxChunkSize: Int = 20,
) : GattLink {
    var closed = false
    var pendingPolls = 0
    var responseLengthOverride: Int? = null
    var emptyChunks = false
    var silent = false
    var foreignFrames: List<String> = emptyList()
    private val queued = ArrayDeque<ByteArray>()
    val writtenChunks = mutableListOf<Int>()
    private var expected = 0
    private val request = ByteArrayOutputStream()
    private var response = ByteArray(0)
    private var offset = 0

    override suspend fun write(characteristic: UUID, value: ByteArray) {
        if (characteristic == ShellyRpcUuids.TX_CONTROL) {
            expected = ByteBuffer.wrap(value).int
            request.reset()
            return
        }
        writtenChunks += value.size
        request.write(value)
        if (request.size() == expected) {
            val body = Json.parseToJsonElement(request.toByteArray().decodeToString()).jsonObject
            queued.clear()
            queued.addAll(foreignFrames.map { it.encodeToByteArray() })
            queued.add(thermostat.handle(body).encodeToByteArray())
            nextFrame()
        }
    }

    override suspend fun read(characteristic: UUID): ByteArray {
        if (characteristic == ShellyRpcUuids.RX_CONTROL) {
            if (silent || pendingPolls > 0) {
                pendingPolls--
                return ByteArray(4)
            }
            return ByteBuffer.allocate(4).putInt(responseLengthOverride ?: response.size).array()
        }
        if (emptyChunks) return ByteArray(0)
        val end = minOf(offset + maxChunkSize, response.size)
        val chunk = response.copyOfRange(offset, end)
        offset = end
        if (offset == response.size && queued.isNotEmpty()) nextFrame()
        return chunk
    }

    private fun nextFrame() {
        response = queued.removeFirst()
        offset = 0
    }

    override fun close() {
        closed = true
    }
}

class FakeTrvRadio(val thermostat: FakeThermostat = FakeThermostat()) : TrvRadio {
    val advertisements = MutableSharedFlow<TrvAdvertisement>(extraBufferCapacity = 16)
    val bonded = mutableListOf<String>()
    val links = mutableListOf<FakeGattLink>()
    var scanError: ValveException? = null
    var bondError: ValveException? = null
    var connectError: ValveException? = null
    var failingConnects = 0
    var connectAttempts = 0
    var scanStarts = 0
    var configureLink: FakeGattLink.() -> Unit = {}

    val scanModes = mutableListOf<TrvScanMode>()

    override fun scan(mode: TrvScanMode): Flow<TrvAdvertisement> = flow {
        scanStarts++
        scanModes += mode
        scanError?.let { throw it }
        emitAll(advertisements)
    }

    override suspend fun bond(address: String) {
        bondError?.let { throw it }
        bonded += address
    }

    override suspend fun connect(address: String): GattLink {
        connectAttempts++
        if (failingConnects > 0) {
            failingConnects--
            throw ValveException(ValveError.UNREACHABLE)
        }
        connectError?.let { throw it }
        return FakeGattLink(thermostat).apply(configureLink).also { links += it }
    }
}

class ThermostatHarness(
    radio: FakeTrvRadio,
    listener: TrvStatusListener = TrvStatusListener.None,
    val settings: TrvSettingsRepository = TrvSettingsRepository(FakePreferencesDataStore()),
    val api: FakeHomeServerApi = FakeHomeServerApi(),
    mode: ConnectionMode = ConnectionMode.DIRECT,
    server: ServerConnection? = null,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
    val locks: HeatingLocks = SyncedHeatingLocks(api, HeatingLockCache(FakePreferencesDataStore()), radio),
) {
    val modes = MutableStateFlow(mode)
    val servers = MutableStateFlow(server)
    val directory = ThermostatDirectory(settings, api, modes, servers, scope)
    val direct = GuardedThermostatControl(
        DirectThermostatControl(ShellyValveClient(radio, ValveClientTiming(pollIntervalMs = 1, reconnectDelayMs = 1, calibrationSettleMs = 1))),
        locks,
    )
    val client = ThermostatClient(
        RoutedThermostatControl(
            routes = mapOf(
                ControlRoute.SERVER to ServerThermostatControl(api, directory::update),
                ControlRoute.DIRECT to direct,
            ),
            routesFor = directory::routesFor,
        ),
        listener,
        direct,
        settings,
        directory::roomTemperature,
    )
}
