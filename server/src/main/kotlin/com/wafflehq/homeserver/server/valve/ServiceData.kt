package com.wafflehq.homeserver.server.valve

import org.freedesktop.dbus.types.Variant

internal fun serviceDataBytes(raw: Map<*, *>?): Map<String, ByteArray> =
    raw.orEmpty().entries.mapNotNull { (uuid, value) ->
        val content = if (value is Variant<*>) value.value else value
        val bytes = when (content) {
            is ByteArray -> content
            is List<*> -> content.filterIsInstance<Byte>().toByteArray()
            else -> null
        }
        bytes?.let { uuid.toString() to it }
    }.toMap()

internal fun manufacturerDataBytes(raw: Map<*, *>?): Map<Int, ByteArray> =
    raw.orEmpty().entries.mapNotNull { (id, value) ->
        val company = (id as? Number)?.toInt() ?: id?.toString()?.toIntOrNull()
        val bytes = serviceDataBytes(mapOf(id to value)).values.firstOrNull()
        if (company == null || bytes == null) null else company to bytes
    }.toMap()
