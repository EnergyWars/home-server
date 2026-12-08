package com.wafflehq.homeserver.core.sensor

data class BthomeObject(val id: Int, val value: ByteArray) {
    val unsigned: Long get() = value.foldRight(0L) { byte, total -> (total shl 8) or (byte.toLong() and 0xFF) }

    val signed: Long
        get() {
            if (value.isEmpty()) return 0
            val shift = Long.SIZE_BITS - value.size * 8
            return (unsigned shl shift) shr shift
        }
}

object Bthome {
    private const val VERSION = 2
    private const val ENCRYPTED_FLAG = 0x01
    private const val TEXT_ID = 0x53
    private const val RAW_ID = 0x54

    private val sizes: Map<Int, Int> = buildMap {
        listOf(0x00, 0x01, 0x09, 0x0F, 0x10, 0x11, 0x2E, 0x2F, 0x3A, 0x46, 0x57, 0x58, 0x59, 0x60, 0x64, 0x65, 0x67)
            .forEach { put(it, 1) }
        (0x15..0x2D).forEach { put(it, 1) }
        listOf(
            0x02, 0x03, 0x06, 0x07, 0x08, 0x0C, 0x0D, 0x0E, 0x12, 0x13, 0x14, 0x3D, 0x3F, 0x40, 0x41, 0x43, 0x44, 0x45,
            0x47, 0x48, 0x49, 0x4A, 0x51, 0x52, 0x56, 0x5A, 0x5D, 0x5E, 0x5F, 0x61, 0xF0,
        ).forEach { put(it, 2) }
        listOf(0x04, 0x05, 0x0A, 0x0B, 0x42, 0x4B, 0xF2).forEach { put(it, 3) }
        listOf(0x3E, 0x4C, 0x4D, 0x4E, 0x4F, 0x50, 0x55, 0x5B, 0x5C, 0x62, 0xF1).forEach { put(it, 4) }
    }

    fun decode(data: ByteArray): List<BthomeObject> {
        if (data.isEmpty()) return emptyList()
        val info = data[0].toInt() and 0xFF
        if (info shr 5 != VERSION || info and ENCRYPTED_FLAG != 0) return emptyList()
        val objects = mutableListOf<BthomeObject>()
        var index = 1
        while (index < data.size) {
            val id = data[index].toInt() and 0xFF
            var start = index + 1
            val size = if (id == RAW_ID || id == TEXT_ID) {
                if (start >= data.size) break
                (data[start].toInt() and 0xFF).also { start++ }
            } else {
                sizes[id] ?: break
            }
            if (start + size > data.size) break
            objects += BthomeObject(id, data.copyOfRange(start, start + size))
            index = start + size
        }
        return objects
    }
}
