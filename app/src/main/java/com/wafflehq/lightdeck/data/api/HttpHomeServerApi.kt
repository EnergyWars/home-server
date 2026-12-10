package com.wafflehq.lightdeck.data.api

import com.wafflehq.lightdeck.data.connection.ServerConnection
import com.wafflehq.homeserver.shared.ApiRoutes
import com.wafflehq.homeserver.shared.model.AddSensorRequest
import com.wafflehq.homeserver.shared.model.AddValveRequest
import com.wafflehq.homeserver.shared.model.ExternalSensorRequest
import com.wafflehq.homeserver.shared.alexa.AlexaConfigDto
import com.wafflehq.homeserver.shared.alexa.AlexaStateDto
import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.model.HeatingLockStatusDto
import com.wafflehq.homeserver.shared.model.RenameSensorRequest
import com.wafflehq.homeserver.shared.model.SensorCandidateDto
import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorHistoryReportDto
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.homeserver.shared.model.BridgeAppKeyRequest
import com.wafflehq.homeserver.shared.model.BridgePairRequest
import com.wafflehq.homeserver.shared.model.BridgeStatusDto
import com.wafflehq.homeserver.shared.model.DiscoveredBridgeDto
import com.wafflehq.homeserver.shared.model.ErrorDto
import com.wafflehq.homeserver.shared.model.EventPageDto
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.homeserver.shared.model.HistoryResolution
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightHistoryReportDto
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.homeserver.shared.model.RenameValveRequest
import com.wafflehq.homeserver.shared.model.ServerSettingsDto
import com.wafflehq.homeserver.shared.model.ServerStatusDto
import com.wafflehq.homeserver.shared.model.ValveBoostRequest
import com.wafflehq.homeserver.shared.model.ValveCandidateDto
import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.homeserver.shared.model.ValveHistoryReportDto
import com.wafflehq.homeserver.shared.model.ValveOffsetRequest
import com.wafflehq.homeserver.shared.model.ValveStageRequest
import com.wafflehq.homeserver.shared.model.ValveTargetRequest
import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.routine.RoutineIssue
import com.wafflehq.homeserver.shared.routine.RoutineRunDto
import com.wafflehq.homeserver.shared.util.ApiJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import kotlin.coroutines.CoroutineContext

class HttpHomeServerApi(
    private val connection: suspend () -> ServerConnection?,
    private val client: OkHttpClient,
    private val io: CoroutineContext = Dispatchers.IO,
) : HomeServerApi {

    override suspend fun status() = get(ApiRoutes.STATUS, ServerStatusDto.serializer())
    override suspend fun settings() = get(ApiRoutes.SETTINGS, ServerSettingsDto.serializer())
    override suspend fun saveSettings(settings: ServerSettingsDto) =
        send("PUT", ApiRoutes.SETTINGS, body(ServerSettingsDto.serializer(), settings), ServerSettingsDto.serializer())

    override suspend fun bridge() = get(ApiRoutes.BRIDGE, BridgeStatusDto.serializer())
    override suspend fun discoverBridges() =
        send("POST", ApiRoutes.BRIDGE_DISCOVER, EMPTY, ListSerializer(DiscoveredBridgeDto.serializer()))
    override suspend fun pairBridge(host: String) =
        send("POST", ApiRoutes.BRIDGE_PAIR, body(BridgePairRequest.serializer(), BridgePairRequest(host)), BridgeStatusDto.serializer())
    override suspend fun useAppKey(host: String, appKey: String) = send(
        "POST", ApiRoutes.BRIDGE_APP_KEY,
        body(BridgeAppKeyRequest.serializer(), BridgeAppKeyRequest(host, appKey)), BridgeStatusDto.serializer(),
    )
    override suspend fun forgetBridge() = send("DELETE", ApiRoutes.BRIDGE, null, BridgeStatusDto.serializer())
    override suspend fun snapshot() = get(ApiRoutes.SNAPSHOT, HomeSnapshotDto.serializer())
    override suspend fun setLight(id: String, command: LightCommandDto) =
        sendUnit("PUT", ApiRoutes.lightState(id), body(LightCommandDto.serializer(), command))
    override suspend fun setGroup(id: String, command: LightCommandDto) =
        sendUnit("PUT", ApiRoutes.groupState(id), body(LightCommandDto.serializer(), command))
    override suspend fun recallScene(id: String, brightness: Double?) {
        val query = brightness?.let { "?brightness=$it" }.orEmpty()
        sendUnit("POST", ApiRoutes.sceneRecall(id) + query, EMPTY)
    }
    override suspend fun updateMotionSensor(id: String, settings: MotionSensorSettingsDto) =
        sendUnit("PATCH", ApiRoutes.motionSensor(id), body(MotionSensorSettingsDto.serializer(), settings))

    override suspend fun valves() = get(ApiRoutes.VALVES, ListSerializer(ValveDto.serializer()))
    override suspend fun scanValves() = send("POST", ApiRoutes.VALVE_SCAN, EMPTY, ListSerializer(ValveCandidateDto.serializer()))
    override suspend fun addValve(address: String, name: String) =
        send("POST", ApiRoutes.VALVES, body(AddValveRequest.serializer(), AddValveRequest(address, name)), ValveDto.serializer())
    override suspend fun renameValve(address: String, name: String) =
        send("PATCH", ApiRoutes.valve(address), body(RenameValveRequest.serializer(), RenameValveRequest(name)), ValveDto.serializer())
    override suspend fun removeValve(address: String) = sendUnit("DELETE", ApiRoutes.valve(address), null)
    override suspend fun refreshValve(address: String) = send("POST", ApiRoutes.valveRefresh(address), EMPTY, ValveDto.serializer())
    override suspend fun setValveTarget(address: String, celsius: Double) = send(
        "PUT", ApiRoutes.valveTarget(address), body(ValveTargetRequest.serializer(), ValveTargetRequest(celsius)), ValveDto.serializer(),
    )
    override suspend fun setValveStage(address: String, stage: Int) = send(
        "PUT", ApiRoutes.valveStage(address), body(ValveStageRequest.serializer(), ValveStageRequest(stage)), ValveDto.serializer(),
    )
    override suspend fun startBoost(address: String, seconds: Int) = send(
        "POST", ApiRoutes.valveBoost(address), body(ValveBoostRequest.serializer(), ValveBoostRequest(seconds)), ValveDto.serializer(),
    )
    override suspend fun stopBoost(address: String) = send("DELETE", ApiRoutes.valveBoost(address), null, ValveDto.serializer())
    override suspend fun readOffset(address: String) = get(ApiRoutes.valveOffset(address), ValveDto.serializer())
    override suspend fun setOffset(address: String, offset: Double) = send(
        "PUT", ApiRoutes.valveOffset(address), body(ValveOffsetRequest.serializer(), ValveOffsetRequest(offset)), ValveDto.serializer(),
    )
    override suspend fun calibrateValve(address: String) = send("POST", ApiRoutes.valveCalibrate(address), EMPTY, ValveDto.serializer())

    override suspend fun syncValveClock(address: String) = send("POST", ApiRoutes.valveClock(address), EMPTY, ValveDto.serializer())

    override suspend fun sensors() = get(ApiRoutes.SENSORS, ListSerializer(SensorDto.serializer()))
    override suspend fun scanSensors() = send("POST", ApiRoutes.SENSOR_SCAN, EMPTY, ListSerializer(SensorCandidateDto.serializer()))
    override suspend fun addSensor(address: String, name: String, kind: SensorKind) = send(
        "POST", ApiRoutes.SENSORS, body(AddSensorRequest.serializer(), AddSensorRequest(address, name, kind)), SensorDto.serializer(),
    )
    override suspend fun renameSensor(address: String, name: String) =
        send("PATCH", ApiRoutes.sensor(address), body(RenameSensorRequest.serializer(), RenameSensorRequest(name)), SensorDto.serializer())
    override suspend fun removeSensor(address: String) = sendUnit("DELETE", ApiRoutes.sensor(address), null)
    override suspend fun setExternalSensor(valveAddress: String, sensorAddress: String?) = send(
        "PUT", ApiRoutes.valveExternalSensor(valveAddress),
        body(ExternalSensorRequest.serializer(), ExternalSensorRequest(sensorAddress)), ValveDto.serializer(),
    )

    override suspend fun heatingLocks() = get(ApiRoutes.HEATING_LOCKS, ListSerializer(HeatingLockDto.serializer()))
    override suspend fun heatingLockStatus() = get(ApiRoutes.HEATING_LOCK_STATUS, HeatingLockStatusDto.serializer())
    override suspend fun createHeatingLock(lock: HeatingLockDto) =
        send("POST", ApiRoutes.HEATING_LOCKS, body(HeatingLockDto.serializer(), lock), HeatingLockDto.serializer())
    override suspend fun updateHeatingLock(lock: HeatingLockDto) =
        send("PUT", ApiRoutes.heatingLock(lock.id), body(HeatingLockDto.serializer(), lock), HeatingLockDto.serializer())
    override suspend fun deleteHeatingLock(id: String) = sendUnit("DELETE", ApiRoutes.heatingLock(id), null)

    override suspend fun alexa() = get(ApiRoutes.ALEXA, AlexaStateDto.serializer())
    override suspend fun saveAlexa(config: AlexaConfigDto) =
        send("PUT", ApiRoutes.ALEXA, body(AlexaConfigDto.serializer(), config), AlexaStateDto.serializer())

    override suspend fun variables() = get(ApiRoutes.VARIABLES, ListSerializer(VariableDto.serializer()))
    override suspend fun saveVariables(variables: List<VariableDto>) =
        send("PUT", ApiRoutes.VARIABLES, body(ListSerializer(VariableDto.serializer()), variables), ListSerializer(VariableDto.serializer()))

    override suspend fun sensorHistory(from: Long, to: Long, resolution: HistoryResolution) =
        get(historyPath(ApiRoutes.HISTORY_SENSORS, from, to, resolution), SensorHistoryReportDto.serializer())

    override suspend fun routines() = get(ApiRoutes.ROUTINES, ListSerializer(RoutineDto.serializer()))
    override suspend fun routine(id: String) = get(ApiRoutes.routine(id), RoutineDto.serializer())
    override suspend fun createRoutine(routine: RoutineDto) =
        send("POST", ApiRoutes.ROUTINES, body(RoutineDto.serializer(), routine), RoutineDto.serializer())
    override suspend fun updateRoutine(routine: RoutineDto) =
        send("PUT", ApiRoutes.routine(routine.id), body(RoutineDto.serializer(), routine), RoutineDto.serializer())
    override suspend fun deleteRoutine(id: String) = sendUnit("DELETE", ApiRoutes.routine(id), null)
    override suspend fun validateRoutine(routine: RoutineDto) = send(
        "POST", ApiRoutes.ROUTINE_VALIDATE, body(RoutineDto.serializer(), routine), ListSerializer(RoutineIssue.serializer()),
    )
    override suspend fun runRoutine(id: String) = send("POST", ApiRoutes.routineRun(id), EMPTY, RoutineRunDto.serializer())

    override suspend fun events(before: Long?, limit: Int, source: EventSource?): EventPageDto {
        val query = buildList {
            add("limit=$limit")
            before?.let { add("before=$it") }
            source?.let { add("source=${it.name.lowercase()}") }
        }.joinToString("&")
        return get("${ApiRoutes.EVENTS}?$query", EventPageDto.serializer())
    }

    override suspend fun lightHistory(from: Long, to: Long, resolution: HistoryResolution) =
        get(historyPath(ApiRoutes.HISTORY_LIGHTS, from, to, resolution), LightHistoryReportDto.serializer())

    override suspend fun valveHistory(from: Long, to: Long, resolution: HistoryResolution) =
        get(historyPath(ApiRoutes.HISTORY_VALVES, from, to, resolution), ValveHistoryReportDto.serializer())

    private fun historyPath(route: String, from: Long, to: Long, resolution: HistoryResolution) =
        "$route?from=$from&to=$to&resolution=${resolution.name.lowercase()}"

    private suspend fun <T> get(path: String, serializer: KSerializer<T>): T = send("GET", path, null, serializer)

    private suspend fun sendUnit(method: String, path: String, body: RequestBody?) {
        execute(method, path, body)
    }

    private suspend fun <T> send(method: String, path: String, body: RequestBody?, serializer: KSerializer<T>): T {
        val text = execute(method, path, body)
        return try {
            ApiJson.decodeFromString(serializer, text)
        } catch (error: SerializationException) {
            throw ServerException(ServerException.INVALID_RESPONSE, cause = error)
        } catch (error: IllegalArgumentException) {
            throw ServerException(ServerException.INVALID_RESPONSE, cause = error)
        }
    }

    private suspend fun execute(method: String, path: String, body: RequestBody?): String {
        val target = connection() ?: throw ServerException(ServerException.NOT_CONNECTED)
        val request = Request.Builder()
            .url(resolve(target.baseUrl, path))
            .header(AUTHORIZATION, "Bearer ${target.token}")
            .method(method, body)
            .build()
        return withContext(io) {
            try {
                client.newCall(request).execute().use { response ->
                    val text = response.body.string()
                    if (!response.isSuccessful) throw errorFrom(response.code, text)
                    text
                }
            } catch (error: IOException) {
                throw ServerException(ServerException.NETWORK, cause = error)
            }
        }
    }

    private fun errorFrom(status: Int, text: String): ServerException {
        val error = runCatching { ApiJson.decodeFromString(ErrorDto.serializer(), text) }.getOrNull()
        return when {
            error != null -> ServerException(error.code, error.details)
            status == HTTP_UNAUTHORIZED -> ServerException(com.wafflehq.homeserver.shared.model.ErrorCodes.UNAUTHORIZED)
            else -> ServerException(ServerException.INVALID_RESPONSE)
        }
    }

    private fun resolve(base: HttpUrl, path: String): HttpUrl {
        val (pathPart, query) = path.split('?', limit = 2).let { it[0] to it.getOrNull(1) }
        val builder = base.newBuilder()
        pathPart.trim('/').split('/').forEach { builder.addPathSegment(it) }
        query?.split('&')?.forEach { pair ->
            val (key, value) = pair.split('=', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            builder.addQueryParameter(key, value)
        }
        return builder.build()
    }

    private fun <T> body(serializer: KSerializer<T>, value: T): RequestBody =
        ApiJson.encodeToString(serializer, value).toRequestBody(JSON)

    private companion object {
        const val AUTHORIZATION = "Authorization"
        const val HTTP_UNAUTHORIZED = 401
        val JSON = "application/json; charset=utf-8".toMediaType()
        val EMPTY: RequestBody = ByteArray(0).toRequestBody(JSON)
    }
}
