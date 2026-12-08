package com.wafflehq.homeserver.server.valve

import org.bluez.exceptions.BluezRejectedException
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.types.UInt16
import org.freedesktop.dbus.types.UInt32
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PairingAgentTest {
    private val agent = PairingAgent()
    private val device = DBusPath("/org/bluez/hci0/dev_AA_BB_CC_DD_EE_01")
    private val other = DBusPath("/org/bluez/hci0/dev_AA_BB_CC_DD_EE_02")

    private fun requests(path: DBusPath): List<() -> Unit> = listOf(
        { agent.RequestConfirmation(path, UInt32(123456)) },
        { agent.RequestAuthorization(path) },
        { agent.AuthorizeService(path, "0000180a-0000-1000-8000-00805f9b34fb") },
    )

    @Test
    fun `confirms the device that is being paired`() {
        agent.pairing(device.path) { requests(device).forEach { it() } }
    }

    @Test
    fun `rejects other devices while pairing`() {
        agent.pairing(device.path) {
            requests(other).forEach { assertFailsWith<BluezRejectedException> { it() } }
        }
    }

    @Test
    fun `rejects requests once pairing has ended`() {
        assertEquals("done", agent.pairing(device.path) { "done" })

        requests(device).forEach { assertFailsWith<BluezRejectedException> { it() } }
    }

    @Test
    fun `forgets the device when pairing fails`() {
        assertFailsWith<IllegalStateException> { agent.pairing(device.path) { error("failed") } }

        assertFailsWith<BluezRejectedException> { agent.RequestAuthorization(device) }
    }

    @Test
    fun `cannot enter or show codes`() {
        assertFailsWith<BluezRejectedException> { agent.RequestPinCode(device) }
        assertFailsWith<BluezRejectedException> { agent.RequestPasskey(device) }
        assertFailsWith<BluezRejectedException> { agent.DisplayPinCode(device, "0000") }
    }

    @Test
    fun `ignores notifications`() {
        agent.DisplayPasskey(device, UInt32(1), UInt16(0))
        agent.Cancel()
        agent.Release()

        assertEquals(PairingAgent.PATH, agent.getObjectPath())
    }
}
