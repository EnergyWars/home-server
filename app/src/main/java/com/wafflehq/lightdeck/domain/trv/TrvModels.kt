package com.wafflehq.lightdeck.domain.trv

data class TrvDevice(val address: String, val name: String)

class TrvAdvertisement(
    val address: String,
    val name: String?,
    val rssi: Int,
    val hasShellyManufacturerData: Boolean,
    val bthomeData: ByteArray?,
    val serviceData: Map<String, ByteArray> = emptyMap(),
    val manufacturerData: Map<Int, ByteArray> = emptyMap(),
)
