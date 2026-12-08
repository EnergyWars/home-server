package com.wafflehq.homeserver.core.valve

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import java.util.UUID

enum class ValveError {
    BLUETOOTH_UNAVAILABLE,
    BLUETOOTH_OFF,
    PERMISSION_MISSING,
    NOT_PAIRED,
    PAIRING_FAILED,
    UNREACHABLE,
    PROTOCOL,
    REJECTED,
    UNKNOWN_VALVE,
    LOCKED,
}

class ValveException(val error: ValveError, val detail: String? = null, cause: Throwable? = null) :
    Exception(detail ?: error.name, cause)

class BleAdvertisement(
    val address: String,
    val name: String?,
    val rssi: Int?,
    val manufacturerIds: Set<Int>,
    val serviceData: Map<String, ByteArray>,
    val manufacturerData: Map<Int, ByteArray> = emptyMap(),
)

fun interface GattConnector {
    suspend fun connect(address: String): GattLink
}

interface BleRadio : GattConnector {
    val available: Boolean

    suspend fun scan(durationMs: Long): List<BleAdvertisement>

    suspend fun pair(address: String)

    suspend fun remove(address: String)

    fun advertisements(): Flow<BleAdvertisement> = emptyFlow()

    fun close() {}
}

interface GattLink {
    val maxChunkSize: Int

    suspend fun write(characteristic: UUID, value: ByteArray)

    suspend fun read(characteristic: UUID): ByteArray

    fun close()
}

object ShellyRpcUuids {
    val SERVICE: UUID = UUID.fromString("5f6d4f53-5f52-5043-5f53-56435f49445f")
    val DATA: UUID = UUID.fromString("5f6d4f53-5f52-5043-5f64-6174615f5f5f")
    val TX_CONTROL: UUID = UUID.fromString("5f6d4f53-5f52-5043-5f74-785f63746c5f")
    val RX_CONTROL: UUID = UUID.fromString("5f6d4f53-5f52-5043-5f72-785f63746c5f")
}

object BleIds {
    const val SHELLY_MANUFACTURER_ID = 0x0BA9
    const val BTHOME_SERVICE_UUID = "0000fcd2-0000-1000-8000-00805f9b34fb"
}

class UnavailableBleRadio(private val reason: String) : BleRadio {
    override val available: Boolean = false

    override suspend fun scan(durationMs: Long): List<BleAdvertisement> = fail()

    override suspend fun pair(address: String) = fail()

    override suspend fun connect(address: String): GattLink = fail()

    override suspend fun remove(address: String) = Unit

    private fun fail(): Nothing = throw ValveException(ValveError.BLUETOOTH_UNAVAILABLE, reason)
}
