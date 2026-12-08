package com.wafflehq.lightdeck.data.trv

import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.GattLink
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.wafflehq.lightdeck.domain.trv.TrvAdvertisement
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withTimeoutOrNull

@SuppressLint("MissingPermission")
class AndroidTrvRadio(private val context: Context) : TrvRadio {

    override fun scan(mode: TrvScanMode): Flow<TrvAdvertisement> = callbackFlow {
        requireScanPermission()
        val scanner = guarded { enabledAdapter().bluetoothLeScanner }
            ?: throw ValveException(ValveError.BLUETOOTH_OFF)
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                trySend(result.toAdvertisement())
            }

            override fun onScanFailed(errorCode: Int) {
                close(ValveException(ValveError.UNREACHABLE, "scan failed $errorCode"))
            }
        }
        val adapterState = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val newState = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                if (newState == BluetoothAdapter.STATE_TURNING_OFF || newState == BluetoothAdapter.STATE_OFF) {
                    close(ValveException(ValveError.BLUETOOTH_OFF))
                }
            }
        }
        val settings = ScanSettings.Builder().setScanMode(mode.toAndroid()).build()
        guarded { scanner.startScan(null, settings, callback) }
        ContextCompat.registerReceiver(
            context,
            adapterState,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED,
        )
        awaitClose {
            context.unregisterReceiver(adapterState)
            runCatching { scanner.stopScan(callback) }
        }
    }

    override suspend fun bond(address: String) {
        val device = guarded { enabledAdapter().getRemoteDevice(address) }
        if (guarded { device.bondState } == BluetoothDevice.BOND_BONDED) return
        val bonded = CompletableDeferred<Boolean>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val changed = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                if (changed?.address != address) return
                when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)) {
                    BluetoothDevice.BOND_BONDED -> bonded.complete(true)
                    BluetoothDevice.BOND_NONE -> bonded.complete(false)
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED,
        )
        try {
            val bonding = guarded { device.bondState == BluetoothDevice.BOND_BONDING || device.createBond() }
            if (!bonding) throw ValveException(ValveError.PAIRING_FAILED, "bonding not started")
            if (withTimeoutOrNull(BOND_TIMEOUT_MS) { bonded.await() } != true) {
                throw ValveException(ValveError.PAIRING_FAILED)
            }
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    override suspend fun connect(address: String): GattLink {
        val device = guarded { enabledAdapter().getRemoteDevice(address) }
        if (guarded { device.bondState } != BluetoothDevice.BOND_BONDED) throw ValveException(ValveError.NOT_PAIRED)
        val link = AndroidGattLink(context, device)
        try {
            link.open()
        } catch (error: Throwable) {
            link.close()
            throw error
        }
        return link
    }

    private fun requireScanPermission() {
        val missing = TrvPermissions.required().any {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing) throw ValveException(ValveError.PERMISSION_MISSING)
    }

    private fun TrvScanMode.toAndroid(): Int = when (this) {
        TrvScanMode.DISCOVERY -> ScanSettings.SCAN_MODE_LOW_LATENCY
        TrvScanMode.MONITORING -> ScanSettings.SCAN_MODE_BALANCED
    }

    private fun enabledAdapter(): BluetoothAdapter {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: throw ValveException(ValveError.BLUETOOTH_UNAVAILABLE)
        if (!adapter.isEnabled) throw ValveException(ValveError.BLUETOOTH_OFF)
        return adapter
    }

    private fun ScanResult.toAdvertisement() = TrvAdvertisement(
        address = device.address,
        name = scanRecord?.deviceName,
        rssi = rssi,
        hasShellyManufacturerData = scanRecord?.getManufacturerSpecificData(SHELLY_MANUFACTURER_ID) != null,
        bthomeData = scanRecord?.getServiceData(BTHOME_SERVICE),
        serviceData = scanRecord?.serviceData.orEmpty().entries.associate { (uuid, bytes) -> uuid.toString() to bytes },
        manufacturerData = manufacturerData(),
    )

    private fun ScanResult.manufacturerData(): Map<Int, ByteArray> {
        val data = scanRecord?.manufacturerSpecificData ?: return emptyMap()
        return (0 until data.size()).associate { data.keyAt(it) to data.valueAt(it) }
    }

    private companion object {
        const val SHELLY_MANUFACTURER_ID = 0x0BA9
        const val BOND_TIMEOUT_MS = 60_000L
        val BTHOME_SERVICE: ParcelUuid = ParcelUuid.fromString("0000fcd2-0000-1000-8000-00805f9b34fb")
    }
}

internal inline fun <T> guarded(block: () -> T): T = try {
    block()
} catch (error: SecurityException) {
    throw ValveException(ValveError.PERMISSION_MISSING, cause = error)
}
