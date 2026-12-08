package com.wafflehq.homeserver.core.testutil

import com.wafflehq.homeserver.core.sensor.SwitchBotContactParser
import com.wafflehq.homeserver.core.valve.BleAdvertisement
import com.wafflehq.homeserver.core.valve.BleIds

object SensorAdverts {
    const val CONTACT = "C0:00:00:00:00:01"
    const val CLIMATE = "C0:00:00:00:00:02"

    fun contact(
        open: Boolean,
        motion: Boolean = false,
        bright: Boolean = false,
        button: Int = 0,
        battery: Int = 90,
        address: String = CONTACT,
        withManufacturer: Boolean = true,
    ): BleAdvertisement {
        val flags = (if (motion) 0x80 else 0) or (if (bright) 0x40 else 0) or (if (open) 0x10 else 0)
        val service = byteArrayOf(
            'd'.code.toByte(),
            if (motion) 0x40 else 0,
            battery.toByte(),
            ((if (open) 0x02 else 0) or (if (bright) 0x01 else 0)).toByte(),
            0, 0, 0, 0,
            button.toByte(),
        )
        val manufacturer = ByteArray(13).also {
            it[7] = flags.toByte()
            it[12] = button.toByte()
        }
        return BleAdvertisement(
            address = address,
            name = null,
            rssi = -60,
            manufacturerIds = setOf(SwitchBotContactParser.MANUFACTURER_ID),
            serviceData = mapOf(SwitchBotContactParser.SERVICE_UUID to service),
            manufacturerData = if (withManufacturer) mapOf(SwitchBotContactParser.MANUFACTURER_ID to manufacturer) else emptyMap(),
        )
    }

    fun climate(
        celsius: Double,
        humidity: Int,
        battery: Int = 80,
        light: Int = 1,
        button: Boolean = false,
        packetId: Int? = null,
        address: String = CLIMATE,
        name: String? = "SBHT-103C",
    ): BleAdvertisement {
        val raw = Math.round(celsius * 10).toInt()
        val data = buildList {
            add(0x40)
            packetId?.let { add(0x00); add(it) }
            add(0x01); add(battery)
            add(0x15); add(0)
            add(0x2E); add(humidity)
            if (button) { add(0x3A); add(1) }
            add(0x45); add(raw and 0xFF); add((raw shr 8) and 0xFF)
            add(0x64); add(light)
        }.map { it.toByte() }.toByteArray()
        return BleAdvertisement(address, name, -55, emptySet(), mapOf(BleIds.BTHOME_SERVICE_UUID to data))
    }
}
