package com.wafflehq.homeserver.server.valve

import com.wafflehq.homeserver.core.valve.BleAdvertisement
import com.wafflehq.homeserver.core.valve.BleIds
import com.wafflehq.homeserver.core.valve.BthomeBatteryParser
import org.freedesktop.dbus.types.Variant
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ServiceDataTest {

    private val packet = byteArrayOf(0x44, 0x00, 0xD8.toByte(), 0x01, 0x64)

    @Test
    fun `variant wrapped bytes from BlueZ yield the battery level`() {
        val data = serviceDataBytes(mapOf(BleIds.BTHOME_SERVICE_UUID to Variant(packet)))

        val advertisement = BleAdvertisement("AA:BB:CC:DD:EE:FF", null, null, emptySet(), data)
        assertEquals(100, BthomeBatteryParser.batteryPercent(advertisement))
    }

    @Test
    fun `plain arrays and byte lists are accepted`() {
        val data = serviceDataBytes(mapOf("a" to packet, "b" to Variant(packet.toList(), "ay")))

        assertContentEquals(packet, data.getValue("a"))
        assertContentEquals(packet, data.getValue("b"))
    }

    @Test
    fun `missing or unexpected content is ignored`() {
        assertTrue(serviceDataBytes(null).isEmpty())
        assertTrue(serviceDataBytes(mapOf("a" to Variant("text"), "b" to 1)).isEmpty())
    }
}
