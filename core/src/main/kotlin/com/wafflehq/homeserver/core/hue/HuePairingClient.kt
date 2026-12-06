package com.wafflehq.homeserver.core.hue

import com.wafflehq.homeserver.shared.model.DiscoveredBridgeDto
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

data class BridgeInfo(val host: String, val bridgeId: String, val name: String, val pin: String?)

data class BridgeCredentials(val appKey: String, val clientKey: String?)

class HuePairingClient(
    private val clientFactory: HueHttpClientFactory,
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val portOverride: Int? = null,
) {

    fun endpoint(host: String) = portOverride?.let { HueEndpoint(host, it) } ?: HueEndpoint(host)

    suspend fun fetchInfo(host: String, pin: String?): BridgeInfo {
        var observedPin: String? = pin
        val endpoint = endpoint(host)
        val http = clientFactory.create(endpoint, pin) { observedPin = it }
        val result = http.execute(Request.Builder().url(endpoint.url("api", "config")).get().build())
        if (result.code !in 200..299) throw HueException.Api("HTTP ${result.code}")
        val config = decode { json.parseToJsonElement(result.body).jsonObject }
        val bridgeId = config.string("bridgeid")?.lowercase()
        if (bridgeId.isNullOrBlank()) throw HueException.InvalidResponse()
        return BridgeInfo(host, bridgeId, config.string("name").orEmpty(), observedPin)
    }

    suspend fun createAppKey(host: String, pin: String?, deviceType: String): BridgeCredentials {
        val endpoint = endpoint(host)
        val http = clientFactory.create(endpoint, pin)
        val request = Request.Builder()
            .url(endpoint.url("api"))
            .post(HueCommandEncoder.pairing(deviceType).toJsonBody())
            .build()
        val result = http.execute(request)
        if (result.code !in 200..299) throw HueException.Api("HTTP ${result.code}")
        val entry = decode { json.parseToJsonElement(result.body).jsonArray.firstOrNull()?.jsonObject }
            ?: throw HueException.InvalidResponse()
        entry.obj("success")?.let { success ->
            val username = success.string("username") ?: throw HueException.InvalidResponse()
            return BridgeCredentials(username, success.string("clientkey"))
        }
        val error = entry.obj("error") ?: throw HueException.InvalidResponse()
        val type = decode { error["type"]?.jsonPrimitive?.int }
        if (type == LINK_BUTTON_NOT_PRESSED) throw HueException.LinkButtonNotPressed()
        throw HueException.Api(error.string("description").orEmpty())
    }

    suspend fun verifyAppKey(host: String, pin: String?, appKey: String) {
        val endpoint = endpoint(host)
        val http = clientFactory.create(endpoint, pin)
        val request = Request.Builder()
            .url(endpoint.url("clip", "v2", "resource", "bridge"))
            .header(HueBridgeClient.APP_KEY_HEADER, appKey)
            .get()
            .build()
        val result = http.execute(request)
        when (result.code) {
            in 200..299 -> Unit
            401, 403 -> throw HueException.Unauthorized()
            else -> throw HueException.Api("HTTP ${result.code}")
        }
    }

    private inline fun <T> decode(block: () -> T): T = try {
        block()
    } catch (error: SerializationException) {
        throw HueException.InvalidResponse(error)
    } catch (error: IllegalArgumentException) {
        throw HueException.InvalidResponse(error)
    }

    private companion object {
        const val LINK_BUTTON_NOT_PRESSED = 101
    }
}

class HueDiscoveryClient(
    private val http: OkHttpClient,
    private val discoveryUrl: HttpUrl = DEFAULT_URL.toHttpUrl(),
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    suspend fun discover(): List<DiscoveredBridgeDto> {
        val result = http.execute(Request.Builder().url(discoveryUrl).get().build())
        if (result.code !in 200..299) throw HueException.Api("HTTP ${result.code}")
        val entries = try {
            json.parseToJsonElement(result.body).jsonArray.mapNotNull { it as? JsonObject }
        } catch (error: SerializationException) {
            throw HueException.InvalidResponse(error)
        } catch (error: IllegalArgumentException) {
            throw HueException.InvalidResponse(error)
        }
        return entries.mapNotNull { entry ->
            val id = entry.string("id") ?: return@mapNotNull null
            val host = entry.string("internalipaddress")?.let(HostValidator::normalize) ?: return@mapNotNull null
            DiscoveredBridgeDto(id.lowercase(), host)
        }.distinctBy { it.host }
    }

    companion object {
        const val DEFAULT_URL = "https://discovery.meethue.com/"
    }
}

object HostValidator {
    private val HOSTNAME = Regex("^(?=.{1,253}$)([a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)(\\.[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)*$")
    private val IPV4 = Regex("^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$")
    private val IPV6 = Regex("^[0-9a-fA-F:]{2,39}$")

    fun normalize(input: String): String? {
        val trimmed = input.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .trimEnd('/')
            .removePrefix("[")
            .removeSuffix("]")
        return when {
            trimmed.isEmpty() -> null
            IPV4.matches(trimmed) -> trimmed
            trimmed.contains(':') -> trimmed.takeIf { IPV6.matches(it) && it.count { c -> c == ':' } >= 2 }
            trimmed.all { it.isDigit() || it == '.' } -> null
            HOSTNAME.matches(trimmed) -> trimmed
            else -> null
        }
    }
}
