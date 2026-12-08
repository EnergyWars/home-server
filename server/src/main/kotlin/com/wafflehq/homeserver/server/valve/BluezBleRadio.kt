package com.wafflehq.homeserver.server.valve

import com.wafflehq.homeserver.core.valve.BleAdvertisement
import com.wafflehq.homeserver.core.valve.BleRadio
import com.wafflehq.homeserver.core.valve.GattLink
import com.wafflehq.homeserver.core.valve.ShellyRpcUuids
import com.wafflehq.homeserver.core.valve.UnavailableBleRadio
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveException
import com.github.hypfvieh.bluetooth.DeviceManager
import com.github.hypfvieh.bluetooth.DiscoveryFilter
import com.github.hypfvieh.bluetooth.DiscoveryTransport
import com.github.hypfvieh.bluetooth.wrapper.BluetoothDevice
import com.github.hypfvieh.bluetooth.wrapper.BluetoothGattCharacteristic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.bluez.AgentManager1
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.handlers.AbstractPropertiesChangedHandler
import org.freedesktop.dbus.interfaces.Properties
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class BluezBleRadio private constructor(
    private val manager: DeviceManager,
    private val chunkSize: Int,
) : BleRadio {
    private val agent = PairingAgent()
    private val log = LoggerFactory.getLogger(BluezBleRadio::class.java)
    private val checking = AtomicBoolean(false)

    @Volatile private var cachedAvailable = false

    @Volatile private var lastCheck = 0L

    @Volatile private var filterSet = false

    private val discoveryLock = Any()
    private var discoveryUsers = 0

    override val available: Boolean
        get() {
            recheckInBackground()
            return cachedAvailable
        }

    private fun recheckInBackground() {
        if (System.currentTimeMillis() - lastCheck < RECHECK_INTERVAL_MS || !checking.compareAndSet(false, true)) return
        thread(isDaemon = true, name = "bluez-availability") {
            try {
                cachedAvailable = runCatching { manager.adapter?.isPowered == true }.getOrDefault(false)
                if (cachedAvailable && !filterSet) {
                    filterSet = runCatching {
                        manager.setScanFilter(
                            mapOf(DiscoveryFilter.Transport to DiscoveryTransport.LE, DiscoveryFilter.DuplicateData to true),
                        )
                    }.isSuccess
                }
            } finally {
                lastCheck = System.currentTimeMillis()
                checking.set(false)
            }
        }
    }

    private fun requireAvailable() {
        if (!available) throw ValveException(ValveError.BLUETOOTH_UNAVAILABLE)
    }

    override suspend fun scan(durationMs: Long): List<BleAdvertisement> = requireAvailable().let { scanDevices(durationMs) }

    private suspend fun scanDevices(durationMs: Long): List<BleAdvertisement> = discovering {
        delay(durationMs)
        io { manager.getDevices(true).map { it.toAdvertisement() } }
    }

    override fun advertisements(): Flow<BleAdvertisement> = callbackFlow {
        requireAvailable()
        val changed = Channel<String>(CHANGE_BUFFER, BufferOverflow.DROP_OLDEST)
        val handler = object : AbstractPropertiesChangedHandler() {
            override fun handle(signal: Properties.PropertiesChanged) {
                if (signal.interfaceName == DEVICE_INTERFACE && signal.propertiesChanged.keys.any { it in ADVERTISED }) {
                    changed.trySend(signal.path)
                }
            }
        }
        io { manager.registerPropertyHandler(handler) }
        val reader = launch(Dispatchers.IO) {
            val devices = HashMap<String, BluetoothDevice>()
            for (path in changed) {
                if (path !in devices) {
                    devices.clear()
                    runCatching { manager.getDevices(true) }.getOrDefault(emptyList()).forEach { devices[it.dbusPath] = it }
                }
                devices[path]?.let { device -> runCatching { device.toAdvertisement() }.onSuccess { send(it) } }
            }
        }
        val keeper = launch {
            discovering {
                while (isActive) {
                    delay(DISCOVERY_CHECK_MS)
                    io { manager.adapter.let { if (it.isDiscovering != true) it.startDiscovery() } }
                }
            }
        }
        awaitClose {
            keeper.cancel()
            reader.cancel()
            changed.close()
            runCatching { manager.unRegisterPropertyHandler(handler) }
        }
    }

    private suspend fun <T> discovering(block: suspend () -> T): T {
        io {
            synchronized(discoveryLock) {
                if (discoveryUsers == 0) manager.adapter.startDiscovery()
                discoveryUsers++
            }
        }
        try {
            return block()
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                synchronized(discoveryLock) {
                    if (--discoveryUsers == 0) runCatching { manager.adapter.stopDiscovery() }
                }
            }
        }
    }

    override suspend fun pair(address: String) {
        requireAvailable()
        val device = device(address)
        val failure = io { if (device.isPaired == true) null else runCatching { agent.pairing(device.dbusPath) { device.rawDevice.Pair() } }.exceptionOrNull() }
        if (failure != null) {
            throw ValveException(ValveError.PAIRING_FAILED, "${failure::class.simpleName}: ${failure.message}", failure)
        }
        io { device.setTrusted(true) }
    }

    override suspend fun connect(address: String): GattLink {
        requireAvailable()
        val started = System.nanoTime()
        val device = device(address)
        if (io { device.isConnected != true && !device.connect() }) {
            throw ValveException(ValveError.UNREACHABLE, "connect failed")
        }
        repeat(SERVICE_RESOLVE_ATTEMPTS) {
            if (io { device.isServicesResolved == true }) {
                log.info("Valve {} connected in {} ms", address, (System.nanoTime() - started) / NANOS_PER_MS)
                return link(device)
            }
            delay(SERVICE_RESOLVE_DELAY_MS)
        }
        io { device.disconnect() }
        throw ValveException(ValveError.UNREACHABLE, "services not resolved")
    }

    override suspend fun remove(address: String) {
        val device = findDevice(address) ?: return
        io { device.adapter.removeDevice(device.rawDevice) }
    }

    override fun close() = manager.closeConnection()

    private fun registerAgent() {
        runCatching {
            val connection = manager.dbusConnection
            connection.exportObject(agent)
            connection.getRemoteObject("org.bluez", "/org/bluez", AgentManager1::class.java, true)
                .RegisterAgent(DBusPath(PairingAgent.PATH), PairingAgent.CAPABILITY)
        }.onFailure { log.warn("Bluetooth pairing agent not registered: {}", it.message) }
    }

    private suspend fun link(device: BluetoothDevice): GattLink {
        val service = io { device.getGattServiceByUuid(ShellyRpcUuids.SERVICE.toString()) }
            ?: throw ValveException(ValveError.PROTOCOL, "Shelly RPC service missing")
        val characteristics = io {
            listOf(ShellyRpcUuids.DATA, ShellyRpcUuids.TX_CONTROL, ShellyRpcUuids.RX_CONTROL).associateWith { uuid ->
                service.getGattCharacteristicByUuid(uuid.toString())
                    ?: throw ValveException(ValveError.PROTOCOL, "characteristic $uuid missing")
            }
        }
        return BluezGattLink(device, characteristics, chunkSize)
    }

    private suspend fun device(address: String): BluetoothDevice =
        findDevice(address) ?: discovering {
            delay(DEVICE_LOOKUP_SCAN_MS)
            findDevice(address)
        } ?: throw ValveException(ValveError.UNREACHABLE, "device $address not found")

    private suspend fun findDevice(address: String): BluetoothDevice? = io {
        manager.getDevices(true).firstOrNull { it.address.equals(address, ignoreCase = true) }
    }

    private fun BluetoothDevice.toAdvertisement() = BleAdvertisement(
        address = address,
        name = runCatching { name }.getOrNull(),
        rssi = runCatching { rssi?.toInt() }.getOrNull(),
        manufacturerIds = runCatching { manufacturerData?.keys?.map { it.toInt() }?.toSet() }.getOrNull().orEmpty(),
        serviceData = serviceDataBytes(runCatching { serviceData }.getOrNull()),
        manufacturerData = manufacturerDataBytes(runCatching { manufacturerData }.getOrNull()),
    )

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (error: ValveException) {
            throw error
        } catch (error: Exception) {
            log.debug("BlueZ call failed", error)
            throw ValveException(ValveError.UNREACHABLE, error.message ?: error::class.simpleName, error)
        }
    }

    private class BluezGattLink(
        private val device: BluetoothDevice,
        private val characteristics: Map<UUID, BluetoothGattCharacteristic>,
        override val maxChunkSize: Int,
    ) : GattLink {
        override suspend fun write(characteristic: UUID, value: ByteArray) = withContext(Dispatchers.IO) {
            wrap { characteristic(characteristic).writeValue(value, mapOf<String, Any>("type" to "request")) }
        }

        override suspend fun read(characteristic: UUID): ByteArray = withContext(Dispatchers.IO) {
            wrap { characteristic(characteristic).readValue(emptyMap()) }
        }

        override fun close() {
            runCatching { device.disconnect() }
        }

        private fun characteristic(uuid: UUID) = characteristics.getValue(uuid)

        private inline fun <T> wrap(block: () -> T): T = try {
            block()
        } catch (error: Exception) {
            throw ValveException(ValveError.UNREACHABLE, error.message, error)
        }
    }

    companion object {
        private const val NANOS_PER_MS = 1_000_000L
        private const val SERVICE_RESOLVE_ATTEMPTS = 50
        private const val SERVICE_RESOLVE_DELAY_MS = 200L
        private const val DEVICE_LOOKUP_SCAN_MS = 8_000L
        private const val DISCOVERY_CHECK_MS = 30_000L
        private const val CHANGE_BUFFER = 64
        private const val DEVICE_INTERFACE = "org.bluez.Device1"
        private val ADVERTISED = setOf("RSSI", "ManufacturerData", "ServiceData")
        private const val RECHECK_INTERVAL_MS = 60_000L
        const val DEFAULT_CHUNK_SIZE = 20

        fun open(adapter: String?, chunkSize: Int = DEFAULT_CHUNK_SIZE): BleRadio = try {
            val manager = DeviceManager.createInstance(false)
            adapter?.let { manager.setDefaultAdapter(it) }
            BluezBleRadio(manager, chunkSize).also {
                it.registerAgent()
                it.recheckInBackground()
            }
        } catch (error: Exception) {
            LoggerFactory.getLogger(BluezBleRadio::class.java).warn("Bluetooth not available: {}", error.message)
            UnavailableBleRadio(error.message ?: "bluetooth unavailable")
        }
    }
}
