package com.wafflehq.lightdeck.data.trv

import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ShellyRpcUuids
import com.wafflehq.homeserver.core.valve.GattLink
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import java.util.UUID

@SuppressLint("MissingPermission")
internal class AndroidGattLink(private val context: Context, private val device: BluetoothDevice) : GattLink {

    private val operations = GattOperationTracker(OPERATION_TIMEOUT_MS)
    private var gatt: BluetoothGatt? = null

    @Volatile
    private var mtu = DEFAULT_MTU

    override val maxChunkSize: Int
        get() = (mtu - ATT_HEADER_BYTES).coerceAtMost(MAX_ATTRIBUTE_BYTES)

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when {
                status != BluetoothGatt.GATT_SUCCESS -> operations.failCurrent(statusError(status))
                newState == BluetoothProfile.STATE_CONNECTED -> operations.complete(GattStep.CONNECT)
                else -> operations.failCurrent(ValveException(ValveError.UNREACHABLE, "disconnected"))
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) this@AndroidGattLink.mtu = mtu
            operations.complete(GattStep.MTU)
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) = finish(GattStep.DISCOVERY, status)

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) =
            finish(GattStep.WRITE, status)

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) = finish(GattStep.READ, status, value)

        @Deprecated("Required below Android 13")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) finish(GattStep.READ, status, characteristic.value ?: ByteArray(0))
        }
    }

    @Suppress("DEPRECATION")
    suspend fun open() {
        await(GattStep.CONNECT) {
            gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
            gatt != null
        }
        await(GattStep.MTU) { requireGatt().requestMtu(REQUESTED_MTU) }
        await(GattStep.DISCOVERY) { requireGatt().discoverServices() }
    }

    override suspend fun write(characteristic: UUID, value: ByteArray) {
        val target = find(characteristic)
        await(GattStep.WRITE) { startWrite(target, value) }
    }

    override suspend fun read(characteristic: UUID): ByteArray {
        val target = find(characteristic)
        return await(GattStep.READ) { requireGatt().readCharacteristic(target) }
    }

    override fun close() {
        val open = gatt ?: return
        gatt = null
        runCatching {
            open.disconnect()
            open.close()
        }
    }

    @Suppress("DEPRECATION")
    private fun startWrite(target: BluetoothGattCharacteristic, value: ByteArray): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requireGatt().writeCharacteristic(target, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
                BluetoothStatusCodes.SUCCESS
        } else {
            target.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            target.value = value
            requireGatt().writeCharacteristic(target)
        }

    private fun find(characteristic: UUID): BluetoothGattCharacteristic =
        requireGatt().getService(ShellyRpcUuids.SERVICE)?.getCharacteristic(characteristic)
            ?: throw ValveException(ValveError.PROTOCOL, "characteristic $characteristic missing")

    private fun requireGatt(): BluetoothGatt = gatt ?: throw ValveException(ValveError.UNREACHABLE, "link closed")

    private suspend fun await(step: GattStep, start: () -> Boolean): ByteArray =
        operations.await(step) { guarded(start) }

    private fun finish(step: GattStep, status: Int, value: ByteArray = ByteArray(0)) {
        if (status == BluetoothGatt.GATT_SUCCESS) {
            operations.complete(step, value)
        } else {
            operations.fail(step, statusError(status))
        }
    }

    private fun statusError(status: Int): ValveException = when (status) {
        BluetoothGatt.GATT_INSUFFICIENT_AUTHENTICATION,
        BluetoothGatt.GATT_INSUFFICIENT_ENCRYPTION,
        GATT_AUTHENTICATION_FAILED,
        -> ValveException(ValveError.NOT_PAIRED, "GATT status $status")
        else -> ValveException(ValveError.UNREACHABLE, "GATT status $status")
    }

    private companion object {
        const val DEFAULT_MTU = 23
        const val REQUESTED_MTU = 517
        const val ATT_HEADER_BYTES = 3
        const val MAX_ATTRIBUTE_BYTES = 512
        const val OPERATION_TIMEOUT_MS = 15_000L
        const val GATT_AUTHENTICATION_FAILED = 137
    }
}
