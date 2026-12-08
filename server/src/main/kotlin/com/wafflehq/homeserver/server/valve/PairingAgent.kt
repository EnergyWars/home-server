package com.wafflehq.homeserver.server.valve

import org.bluez.Agent1
import org.bluez.exceptions.BluezRejectedException
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.types.UInt16
import org.freedesktop.dbus.types.UInt32
import java.util.concurrent.ConcurrentHashMap

class PairingAgent : Agent1 {
    private val expected = ConcurrentHashMap.newKeySet<String>()

    fun <T> pairing(devicePath: String, block: () -> T): T {
        expected.add(devicePath)
        try {
            return block()
        } finally {
            expected.remove(devicePath)
        }
    }

    override fun getObjectPath(): String = PATH

    override fun RequestConfirmation(device: DBusPath, passkey: UInt32) = requireExpected(device)

    override fun RequestAuthorization(device: DBusPath) = requireExpected(device)

    override fun AuthorizeService(device: DBusPath, uuid: String) = requireExpected(device)

    override fun RequestPinCode(device: DBusPath): String = reject()

    override fun RequestPasskey(device: DBusPath): UInt32 = reject()

    override fun DisplayPinCode(device: DBusPath, pinCode: String): Unit = reject()

    override fun DisplayPasskey(device: DBusPath, passkey: UInt32, entered: UInt16) = Unit

    override fun Cancel() = Unit

    override fun Release() = Unit

    private fun requireExpected(device: DBusPath) {
        if (device.path !in expected) reject()
    }

    private fun reject(): Nothing = throw BluezRejectedException("pairing not requested")

    companion object {
        const val PATH = "/com/wafflehq/homeserver/agent"
        const val CAPABILITY = "NoInputNoOutput"
    }
}
