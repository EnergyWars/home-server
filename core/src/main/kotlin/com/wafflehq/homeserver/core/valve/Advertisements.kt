package com.wafflehq.homeserver.core.valve

import com.wafflehq.homeserver.shared.model.ValveCandidateDto

object BthomeBatteryParser {
    private const val VERSION = 2
    private const val ENCRYPTED_FLAG = 0x01
    private const val BATTERY_ID = 0x01
    private const val RAW_ID = 0x54
    private const val MAX_PERCENT = 100

    private val fixedSizes = mapOf(0x00 to 1, 0x02 to 2, 0x3A to 1, 0x45 to 2, 0xF0 to 2, 0xF1 to 4, 0xF2 to 3)

    fun batteryPercent(data: ByteArray): Int? {
        if (data.isEmpty()) return null
        val info = data.unsigned(0)
        if (info shr 5 != VERSION || info and ENCRYPTED_FLAG != 0) return null
        var index = 1
        while (index + 1 < data.size) {
            val id = data.unsigned(index)
            if (id == BATTERY_ID) return data.unsigned(index + 1).takeIf { it <= MAX_PERCENT }
            val size = if (id == RAW_ID) data.unsigned(index + 1) + 1 else fixedSizes[id] ?: return null
            index += size + 1
        }
        return null
    }

    fun batteryPercent(advertisement: BleAdvertisement): Int? =
        advertisement.serviceData.entries
            .firstOrNull { it.key.equals(BleIds.BTHOME_SERVICE_UUID, ignoreCase = true) }
            ?.value?.let(::batteryPercent)

    private fun ByteArray.unsigned(index: Int): Int = this[index].toInt() and 0xFF
}

object ValveCandidates {
    private const val MODEL_PREFIX = "SBTR"
    private const val NAME_MARKER = "TRV"

    fun from(advertisements: List<BleAdvertisement>): List<ValveCandidateDto> =
        advertisements
            .groupBy { it.address.uppercase() }
            .mapNotNull { (address, entries) ->
                val name = entries.firstNotNullOfOrNull { it.name }
                val rssi = entries.mapNotNull { it.rssi }.maxOrNull()
                val shelly = entries.any { BleIds.SHELLY_MANUFACTURER_ID in it.manufacturerIds }
                val likely = isValveName(name)
                if (!likely && !shelly) null else ValveCandidateDto(address, name, rssi, likely)
            }
            .sortedWith(compareByDescending<ValveCandidateDto> { it.likelyValve }.thenByDescending { it.rssi ?: Int.MIN_VALUE })

    fun isValveName(name: String?): Boolean =
        name != null && (name.startsWith(MODEL_PREFIX, ignoreCase = true) || name.contains(NAME_MARKER, ignoreCase = true))

    private val ADDRESS = Regex("^([0-9A-F]{2}:){5}[0-9A-F]{2}$")

    fun normalizeAddress(address: String): String? = address.trim().uppercase().takeIf { ADDRESS.matches(it) }
}
