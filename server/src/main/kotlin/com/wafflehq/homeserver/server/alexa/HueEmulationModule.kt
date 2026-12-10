package com.wafflehq.homeserver.server.alexa

import com.wafflehq.homeserver.shared.alexa.AlexaDeviceDto
import com.wafflehq.homeserver.shared.alexa.AlexaLimits
import com.wafflehq.homeserver.shared.model.XyColor
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.plugins.origin
import io.ktor.server.request.host
import io.ktor.server.request.httpMethod
import io.ktor.server.request.receiveText
import io.ktor.server.request.uri
import io.ktor.server.response.respondText
import io.ktor.server.routing.RoutingCall
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.slf4j.LoggerFactory
import java.util.UUID

private const val EMPTY_COLLECTIONS = "groups scenes sensors rules schedules resourcelinks"
private const val ERROR_NOT_AVAILABLE = 3
private const val MAX_LOGGED_BODY = 200
private const val ERROR_PARAMETER_NOT_AVAILABLE = 6
private const val ERROR_INVALID_VALUE = 7

fun Application.hueEmulationModule(service: AlexaService, scope: CoroutineScope) {
    val emptyCollections = EMPTY_COLLECTIONS.split(" ").toSet()
    val log = LoggerFactory.getLogger("AlexaBridge")
    intercept(ApplicationCallPipeline.Plugins) {
        log.info("{} {} from {}", call.request.httpMethod.value, call.request.uri, call.request.origin.remoteHost)
        if (!service.enabled) {
            call.respondText("", status = HttpStatusCode.NotFound)
            finish()
        }
    }
    routing {
        get("/description.xml") {
            val host = call.request.host()
            call.respondText(descriptionXml(service, host, service.port), ContentType.Text.Xml)
        }
        route("/api") {
            post { call.respondJson(createUser()) }
            get("/config") { call.respondJson(publicConfig(service, call.request.host())) }
            get("/{user}") { call.respondJson(fullState(service, call.request.host())) }
            get("/{user}/config") { call.respondJson(fullConfig(service, call.request.host())) }
            put("/{user}/config") { call.respondJson(buildJsonArray { add(success("/config", JsonPrimitive(true))) }) }
            get("/{user}/lights") {
                call.respondJson(lightsJson(service))
            }
            get("/{user}/lights/{id}") {
                val device = call.deviceOrNull(service)
                call.respondJson(device?.let { lightJson(service, it) } ?: notAvailable(call.request.local.uri))
            }
            put("/{user}/lights/{id}/state") {
                val device = call.deviceOrNull(service)
                val path = call.request.local.uri
                if (device == null) {
                    call.respondJson(notAvailable(path))
                    return@put
                }
                val text = call.receiveText()
                log.info("State request for {}: {}", device.name, text.take(MAX_LOGGED_BODY))
                val body = parseBody(text)
                val result = applyState(service, scope, device, body)
                call.respondJson(result)
            }
            get("/{user}/{collection}") {
                val collection = call.parameters["collection"].orEmpty()
                call.respondJson(if (collection in emptyCollections) JsonObject(emptyMap()) else notAvailable(call.request.local.uri))
            }
            get("/{user}/groups/{id}") { call.respondJson(notAvailable(call.request.local.uri)) }
        }
    }
}

private suspend fun RoutingCall.respondJson(element: JsonElement) {
    respondText(Json.encodeToString(JsonElement.serializer(), element), ContentType.Application.Json)
}

private fun RoutingCall.deviceOrNull(service: AlexaService): AlexaDeviceDto? =
    parameters["id"]?.toIntOrNull()?.let { service.device(it) }

private fun parseBody(text: String): JsonObject =
    runCatching { Json.parseToJsonElement(text).jsonObject }.getOrDefault(JsonObject(emptyMap()))

private fun createUser(): JsonElement = buildJsonArray {
    add(buildJsonObject { put("success", buildJsonObject { put("username", UUID.randomUUID().toString().replace("-", "")) }) })
}

private fun success(path: String, value: JsonElement): JsonObject =
    buildJsonObject { put("success", buildJsonObject { put(path, value) }) }

private fun error(type: Int, address: String, description: String): JsonObject = buildJsonObject {
    put("error", buildJsonObject {
        put("type", type)
        put("address", address)
        put("description", description)
    })
}

private fun notAvailable(path: String): JsonElement = buildJsonArray {
    add(error(ERROR_NOT_AVAILABLE, path, "resource, $path, not available"))
}

private class StateParser(private val device: AlexaDeviceDto) {
    private val base = "/lights/${device.id}/state"
    val results = mutableListOf<JsonObject>()
    var request = AlexaStateRequest()
        private set

    fun parse(key: String, value: JsonElement) {
        val path = "$base/$key"
        when (key) {
            "on" -> accept(path, key, true, (value as? JsonPrimitive)?.booleanOrNull) { request = request.copy(on = it) }
            "bri" -> accept(path, key, device.dimmable, value.intIn(0..AlexaLimits.MAX_BRIGHTNESS)) {
                request = request.copy(brightness = it)
            }
            "hue" -> accept(path, key, device.colorful, value.intIn(0..AlexaLimits.MAX_HUE)) { request = request.copy(hue = it) }
            "sat" -> accept(path, key, device.colorful, value.intIn(0..AlexaLimits.MAX_SATURATION)) {
                request = request.copy(saturation = it)
            }
            "xy" -> acceptXy(path, value)
            "ct" -> acceptMirek(path, value)
            "transitiontime" -> Unit
            else -> results += error(ERROR_PARAMETER_NOT_AVAILABLE, path, "parameter, $key, not available")
        }
    }

    private fun acceptXy(path: String, value: JsonElement) {
        val parsed = (value as? JsonArray)?.takeIf { it.size == 2 }
            ?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull?.takeIf { coordinate -> coordinate in 0.0..1.0 } }
            ?.takeIf { it.size == 2 }
            ?.let { XyColor(it[0], it[1]) }
        accept(path, "xy", device.colorful, parsed, { buildJsonArray { add(it.x); add(it.y) } }) {
            request = request.copy(xy = it)
        }
    }

    private fun acceptMirek(path: String, value: JsonElement) {
        val parsed = (value as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }
            ?.coerceIn(AlexaLimits.MIN_MIREK, AlexaLimits.MAX_MIREK)
        accept(path, "ct", device.tunable, parsed) { request = request.copy(mirek = it) }
    }

    private fun <T : Any> accept(
        path: String,
        key: String,
        supported: Boolean,
        parsed: T?,
        encode: (T) -> JsonElement = { primitive(it) },
        apply: (T) -> Unit,
    ) {
        when {
            !supported -> results += error(ERROR_PARAMETER_NOT_AVAILABLE, path, "parameter, $key, not available")
            parsed == null -> results += error(ERROR_INVALID_VALUE, path, "invalid value for parameter, $key")
            else -> {
                apply(parsed)
                results += success(path, encode(parsed))
            }
        }
    }

    private fun primitive(value: Any): JsonElement = if (value is Boolean) JsonPrimitive(value) else JsonPrimitive(value as Number)

    private fun JsonElement.intIn(range: IntRange): Int? = (this as? JsonPrimitive)?.intOrNull?.takeIf { it in range }
}

private suspend fun applyState(
    service: AlexaService,
    scope: CoroutineScope,
    device: AlexaDeviceDto,
    body: JsonObject,
): JsonElement {
    val parser = StateParser(device)
    body.forEach { (key, value) -> parser.parse(key, value) }
    val request = parser.request
    if (!request.isEmpty) {
        service.remember(device.id, request)
        scope.launch { service.execute(device.id, request) }
    }
    return JsonArray(parser.results)
}

private suspend fun lightsJson(service: AlexaService): JsonObject = buildJsonObject {
    service.config.devices.forEach { put(it.id.toString(), lightJson(service, it)) }
}

private suspend fun lightJson(service: AlexaService, device: AlexaDeviceDto): JsonObject {
    val state = service.lampState(device)
    return buildJsonObject {
        put("state", buildJsonObject {
            put("on", state.on)
            if (device.dimmable || device.colorful || device.tunable) put("bri", state.brightness)
            if (device.colorful) {
                val hueSaturation = state.reportedHueSaturation
                put("hue", hueSaturation.hue)
                put("sat", hueSaturation.saturation)
                put("effect", "none")
                put("xy", buildJsonArray { add(state.reportedXy.x); add(state.reportedXy.y) })
            }
            if (device.tunable) put("ct", state.reportedMirek)
            colorMode(device, state)?.let { put("colormode", it.code) }
            put("alert", "none")
            put("mode", "homeautomation")
            put("reachable", true)
        })
        put("swupdate", buildJsonObject { put("state", "noupdates"); put("lastinstall", JsonNull) })
        val kind = LampKind.of(device)
        put("type", kind.type)
        put("name", device.name)
        put("modelid", kind.model)
        put("manufacturername", "Philips")
        put("productname", kind.product)
        put("uniqueid", uniqueId(device.id))
        put("swversion", "1.46.13_r26312")
    }
}

private enum class LampKind(val type: String, val model: String, val product: String) {
    EXTENDED_COLOR("Extended color light", "LCT015", "Hue color lamp"),
    COLOR("Color light", "LLC020", "Hue go"),
    COLOR_TEMPERATURE("Color temperature light", "LTW001", "Hue ambiance lamp"),
    DIMMABLE("Dimmable light", "LWB010", "Hue white lamp"),
    PLUG("On/Off plug-in unit", "LOM001", "Hue smart plug"),
    ;

    companion object {
        fun of(device: AlexaDeviceDto): LampKind = when {
            device.colorful && device.tunable -> EXTENDED_COLOR
            device.colorful -> COLOR
            device.tunable -> COLOR_TEMPERATURE
            device.dimmable -> DIMMABLE
            else -> PLUG
        }
    }
}

private fun colorMode(device: AlexaDeviceDto, state: AlexaLampState): AlexaColorMode? = when {
    !device.colorful && !device.tunable -> null
    !device.colorful -> AlexaColorMode.CT
    !device.tunable && state.colorMode == AlexaColorMode.CT -> AlexaColorMode.XY
    else -> state.colorMode ?: AlexaColorMode.XY
}

private fun uniqueId(id: Int): String =
    "00:17:88:01:%02x:%02x:%02x:%02x-0b".format((id shr 24) and 0xFF, (id shr 16) and 0xFF, (id shr 8) and 0xFF, id and 0xFF)

private fun publicConfig(service: AlexaService, host: String): JsonObject = buildJsonObject {
    put("name", service.config.bridgeName)
    put("datastoreversion", "126")
    put("swversion", SW_VERSION)
    put("apiversion", API_VERSION)
    put("mac", service.identity.mac)
    put("bridgeid", service.identity.bridgeId)
    put("factorynew", false)
    put("replacesbridgeid", JsonNull)
    put("modelid", "BSB002")
    put("starterkitid", "")
    put("ipaddress", host)
}

private fun fullConfig(service: AlexaService, host: String): JsonObject {
    val public = publicConfig(service, host)
    return buildJsonObject {
        public.forEach { (key, value) -> put(key, value) }
        put("zigbeechannel", ZIGBEE_CHANNEL)
        put("dhcp", true)
        put("netmask", "255.255.255.0")
        put("gateway", host)
        put("proxyaddress", "none")
        put("proxyport", 0)
        put("linkbutton", true)
        put("portalservices", false)
        put("whitelist", JsonObject(emptyMap()))
    }
}

private suspend fun fullState(service: AlexaService, host: String): JsonObject = buildJsonObject {
    put("lights", lightsJson(service))
    put("groups", JsonObject(emptyMap()))
    put("config", fullConfig(service, host))
    put("schedules", JsonObject(emptyMap()))
    put("scenes", JsonObject(emptyMap()))
    put("rules", JsonObject(emptyMap()))
    put("sensors", JsonObject(emptyMap()))
    put("resourcelinks", JsonObject(emptyMap()))
}

internal fun descriptionXml(service: AlexaService, host: String, port: Int): String {
    val urlBase = "http://$host:$port/"
    val name = escapeXml(service.config.bridgeName)
    return """<?xml version="1.0" encoding="UTF-8" ?>
<root xmlns="urn:schemas-upnp-org:device-1-0">
<specVersion>
<major>1</major>
<minor>0</minor>
</specVersion>
<URLBase>$urlBase</URLBase>
<device>
<deviceType>urn:schemas-upnp-org:device:Basic:1</deviceType>
<friendlyName>$name ($host)</friendlyName>
<manufacturer>Royal Philips Electronics</manufacturer>
<manufacturerURL>http://www.philips.com</manufacturerURL>
<modelDescription>Philips hue Personal Wireless Lighting</modelDescription>
<modelName>Philips hue bridge 2015</modelName>
<modelNumber>BSB002</modelNumber>
<modelURL>http://www.meethue.com</modelURL>
<serialNumber>${service.identity.mac.replace(":", "")}</serialNumber>
<UDN>${service.identity.udn}</UDN>
<presentationURL>index.html</presentationURL>
</device>
</root>
"""
}

private fun escapeXml(text: String): String = text
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
    .replace("'", "&apos;")

private const val SW_VERSION = "1962154040"
private const val API_VERSION = "1.62.0"
private const val ZIGBEE_CHANNEL = 25
