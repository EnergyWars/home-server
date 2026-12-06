package com.wafflehq.homeserver.core.hue

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

fun JsonObject.obj(vararg path: String): JsonObject? {
    var current: JsonObject = this
    for (key in path) current = current[key] as? JsonObject ?: return null
    return current
}

fun JsonObject.array(vararg path: String): JsonArray? {
    val parent = if (path.size > 1) obj(*path.dropLast(1).toTypedArray()) else this
    return parent?.get(path.last()) as? JsonArray
}

private fun JsonObject.primitive(vararg path: String): JsonPrimitive? {
    val parent = if (path.size > 1) obj(*path.dropLast(1).toTypedArray()) else this
    return parent?.get(path.last()) as? JsonPrimitive
}

fun JsonObject.string(vararg path: String): String? = primitive(*path)?.takeIf { it.isString }?.contentOrNull

fun JsonObject.bool(vararg path: String): Boolean? = primitive(*path)?.booleanOrNull

fun JsonObject.double(vararg path: String): Double? = primitive(*path)?.doubleOrNull

fun JsonObject.int(vararg path: String): Int? = primitive(*path)?.intOrNull ?: primitive(*path)?.doubleOrNull?.toInt()

fun JsonObject.long(vararg path: String): Long? = primitive(*path)?.longOrNull

fun JsonArray?.strings(): List<String> =
    this.orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull }

fun JsonArray?.objects(): List<JsonObject> = this.orEmpty().mapNotNull { it as? JsonObject }

val JsonObject.id: String? get() = string("id")

val JsonObject.type: String? get() = string("type")

data class Ref(val rid: String, val rtype: String)

fun JsonObject.ref(key: String): Ref? {
    val node = obj(key) ?: return null
    val rid = node.string("rid") ?: return null
    return Ref(rid, node.string("rtype").orEmpty())
}

fun JsonObject.refs(key: String): List<Ref> = array(key).objects().mapNotNull { node ->
    val rid = node.string("rid") ?: return@mapNotNull null
    Ref(rid, node.string("rtype").orEmpty())
}

object JsonMerge {
    fun merge(base: JsonObject, update: JsonObject): JsonObject {
        val merged = base.toMutableMap()
        update.forEach { (key, value) ->
            val existing = merged[key]
            merged[key] = if (existing is JsonObject && value is JsonObject) merge(existing, value) else value
        }
        return JsonObject(merged)
    }
}

fun JsonElement?.asObject(): JsonObject? = this as? JsonObject
