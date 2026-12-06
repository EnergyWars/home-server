package com.wafflehq.homeserver.core.hue

import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.util.concurrent.TimeUnit

sealed interface HueStreamEvent {
    data object Connected : HueStreamEvent
    data class Changes(val kind: String, val resources: List<JsonObject>) : HueStreamEvent
}

interface HueBridgeApi {
    suspend fun resources(): List<JsonObject>

    suspend fun put(type: String, id: String, body: JsonObject)

    fun events(): Flow<HueStreamEvent>
}

class HueBridgeClient(
    private val endpoint: HueEndpoint,
    private val appKey: String,
    private val http: OkHttpClient,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : HueBridgeApi {

    override suspend fun resources(): List<JsonObject> {
        val body = call(Request.Builder().url(endpoint.url(*RESOURCE_PATH)).get())
        return decode { json.parseToJsonElement(body).jsonObject["data"]?.jsonArray.objects() }
    }

    override suspend fun put(type: String, id: String, body: JsonObject) {
        call(Request.Builder().url(endpoint.url(*RESOURCE_PATH, type, id)).put(body.toString().toJsonBody()))
    }

    override fun events(): Flow<HueStreamEvent> = callbackFlow {
        val streamClient = http.newBuilder().readTimeout(0, TimeUnit.MILLISECONDS).build()
        val request = Request.Builder()
            .url(endpoint.url("eventstream", "clip", "v2"))
            .header(APP_KEY_HEADER, appKey)
            .header("Accept", "text/event-stream")
            .build()
        val listener = object : EventSourceListener() {
            override fun onOpen(eventSource: EventSource, response: Response) {
                trySend(HueStreamEvent.Connected)
            }

            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                parseEvents(data).forEach { trySend(it) }
            }

            override fun onClosed(eventSource: EventSource) {
                close(HueException.Unreachable())
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                val error = when {
                    response?.code == 401 || response?.code == 403 -> HueException.Unauthorized()
                    t?.hasPinMismatch() == true -> HueException.CertificateMismatch(t)
                    else -> HueException.Unreachable(t)
                }
                close(error)
            }
        }
        val source = EventSources.createFactory(streamClient).newEventSource(request, listener)
        awaitClose { source.cancel() }
    }

    internal fun parseEvents(data: String): List<HueStreamEvent.Changes> = runCatching {
        (json.parseToJsonElement(data) as? JsonArray).objects().mapNotNull { event ->
            val kind = event["type"]?.jsonPrimitive?.content ?: return@mapNotNull null
            HueStreamEvent.Changes(kind, event.array("data").objects())
        }
    }.getOrDefault(emptyList())

    private suspend fun call(builder: Request.Builder): String {
        val result = http.execute(builder.header(APP_KEY_HEADER, appKey).build())
        return when (result.code) {
            in 200..299 -> result.body
            401, 403 -> throw HueException.Unauthorized()
            404 -> throw HueException.NotFound(errorDescription(result.body) ?: "HTTP 404")
            else -> throw HueException.Api(errorDescription(result.body) ?: "HTTP ${result.code}")
        }
    }

    private fun errorDescription(body: String): String? = runCatching {
        json.parseToJsonElement(body).jsonObject["errors"]?.jsonArray
            ?.firstOrNull()?.jsonObject?.get("description")?.jsonPrimitive?.content
    }.getOrNull()

    private inline fun <T> decode(block: () -> T): T = try {
        block()
    } catch (error: SerializationException) {
        throw HueException.InvalidResponse(error)
    } catch (error: IllegalArgumentException) {
        throw HueException.InvalidResponse(error)
    }

    companion object {
        const val APP_KEY_HEADER = "hue-application-key"
        private val RESOURCE_PATH = arrayOf("clip", "v2", "resource")
    }
}
