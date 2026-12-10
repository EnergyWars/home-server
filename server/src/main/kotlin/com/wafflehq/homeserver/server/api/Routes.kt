package com.wafflehq.homeserver.server.api

import com.wafflehq.homeserver.server.ServerComponents
import com.wafflehq.homeserver.server.history.HistoryQuery
import com.wafflehq.homeserver.shared.ApiRoutes
import com.wafflehq.homeserver.shared.heating.HeatingLockValidator
import com.wafflehq.homeserver.shared.model.AddSensorRequest
import com.wafflehq.homeserver.shared.model.AddValveRequest
import com.wafflehq.homeserver.shared.model.ExternalSensorRequest
import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.model.RenameSensorRequest
import com.wafflehq.homeserver.shared.model.BridgeAppKeyRequest
import com.wafflehq.homeserver.shared.model.BridgePairRequest
import com.wafflehq.homeserver.shared.model.EventDto
import com.wafflehq.homeserver.shared.model.EventPageDto
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.homeserver.shared.model.RenameValveRequest
import com.wafflehq.homeserver.shared.model.ServerSettingsDto
import com.wafflehq.homeserver.shared.model.ServerStatusDto
import com.wafflehq.homeserver.shared.model.ValveBoostRequest
import com.wafflehq.homeserver.shared.model.ValveLockRequest
import com.wafflehq.homeserver.shared.model.ValveOffsetRequest
import com.wafflehq.homeserver.shared.model.ValvePositionRequest
import com.wafflehq.homeserver.shared.model.ValveStageRequest
import com.wafflehq.homeserver.shared.model.ValveTargetRequest
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.routine.RoutineValidator
import com.wafflehq.homeserver.shared.routine.Variables
import com.wafflehq.homeserver.shared.util.ApiJson
import com.wafflehq.homeserver.shared.util.TimeOfDay
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingCall
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.sse.sse
import io.ktor.sse.ServerSentEvent

private fun RoutingCall.param(name: String): String =
    parameters[name]?.takeIf { it.isNotBlank() } ?: throw IllegalArgumentException("missing $name")

internal fun Route.statusRoutes(c: ServerComponents) {
    get(ApiRoutes.STATUS) {
        val now = c.time.localNow()
        val sun = c.sun.times(now.toLocalDate(), now.zone)
        call.respond(
            ServerStatusDto(
                version = c.version,
                startedAt = c.startedAt.toString(),
                now = now.toInstant().toString(),
                bridge = c.hue.status(),
                bluetoothAvailable = c.valves.bluetoothAvailable,
                valveCount = c.valves.list().size,
                routineCount = c.routines.all().size,
                locationConfigured = c.settings.serverSettings().let { it.latitude != null && it.longitude != null },
                sunrise = sun?.sunrise?.let(TimeOfDay::format),
                sunset = sun?.sunset?.let(TimeOfDay::format),
                sensorCount = c.sensors.list().size,
            ),
        )
    }
    get(ApiRoutes.SETTINGS) { call.respond(c.settings.serverSettings()) }
    put(ApiRoutes.SETTINGS) {
        val settings = call.receive<ServerSettingsDto>()
        val problems = buildList {
            if ((settings.latitude == null) != (settings.longitude == null)) add("latitude and longitude must both be set")
            settings.latitude?.let { if (it !in -90.0..90.0) add("latitude out of range") }
            settings.longitude?.let { if (it !in -180.0..180.0) add("longitude out of range") }
            if (settings.valvePollMinutes !in ServerSettingsDto.MIN_VALVE_POLL_MINUTES..ServerSettingsDto.MAX_VALVE_POLL_MINUTES) {
                add("valvePollMinutes out of range")
            }
            if (settings.eventRetentionDays !in ServerSettingsDto.MIN_RETENTION_DAYS..ServerSettingsDto.MAX_RETENTION_DAYS) {
                add("eventRetentionDays out of range")
            }
        }
        if (problems.isNotEmpty()) throw ApiValidationException(problems)
        c.settings.saveServerSettings(settings)
        call.respond(settings)
    }
}

internal fun Route.hueRoutes(c: ServerComponents) {
    get(ApiRoutes.BRIDGE) { call.respond(c.hue.status()) }
    delete(ApiRoutes.BRIDGE) {
        c.hue.forget()
        call.respond(c.hue.status())
    }
    post(ApiRoutes.BRIDGE_DISCOVER) { call.respond(c.hue.discover()) }
    post(ApiRoutes.BRIDGE_PAIR) { call.respond(c.hue.pair(call.receive<BridgePairRequest>().host)) }
    post(ApiRoutes.BRIDGE_APP_KEY) {
        val request = call.receive<BridgeAppKeyRequest>()
        call.respond(c.hue.useAppKey(request.host, request.appKey))
    }
    post(ApiRoutes.HUE_REFRESH) { call.respond(c.hue.refresh()) }
    get(ApiRoutes.SNAPSHOT) { call.respond(c.hue.snapshot()) }
    get(ApiRoutes.DEVICES) { call.respond(c.hue.snapshot().devices) }
    get(ApiRoutes.LIGHTS) { call.respond(c.hue.snapshot().lights) }
    get("${ApiRoutes.LIGHTS}/{id}") {
        val id = call.param("id")
        call.respond(c.hue.snapshot().lights.firstOrNull { it.id == id } ?: throw ApiNotFoundException("light $id"))
    }
    put("${ApiRoutes.LIGHTS}/{id}/state") {
        val command = call.receive<LightCommandDto>().validated()
        c.hue.setLight(call.param("id"), command)
        call.respond(HttpStatusCode.NoContent)
    }
    get(ApiRoutes.GROUPS) { call.respond(c.hue.snapshot().groups) }
    put("${ApiRoutes.GROUPS}/{id}/state") {
        val command = call.receive<LightCommandDto>().validated()
        c.hue.setGroup(call.param("id"), command)
        call.respond(HttpStatusCode.NoContent)
    }
    get(ApiRoutes.SCENES) { call.respond(c.hue.snapshot().scenes) }
    post("${ApiRoutes.SCENES}/{id}/recall") {
        val brightness = call.request.queryParameters["brightness"]?.toDoubleOrNull()
        if (brightness != null && brightness !in 0.0..100.0) throw IllegalArgumentException("brightness out of range")
        val transition = call.request.queryParameters["transitionMs"]?.toLongOrNull()
        c.hue.recallScene(call.param("id"), brightness, transition)
        call.respond(HttpStatusCode.NoContent)
    }
    get(ApiRoutes.MOTION_SENSORS) { call.respond(c.hue.snapshot().motionSensors) }
    get("${ApiRoutes.MOTION_SENSORS}/{id}") {
        val id = call.param("id")
        call.respond(c.hue.snapshot().motionSensors.firstOrNull { it.id == id } ?: throw ApiNotFoundException("sensor $id"))
    }
    patch("${ApiRoutes.MOTION_SENSORS}/{id}") {
        c.hue.updateMotionSensor(call.param("id"), call.receive<MotionSensorSettingsDto>())
        call.respond(HttpStatusCode.NoContent)
    }
    get(ApiRoutes.BUTTONS) { call.respond(c.hue.snapshot().buttons) }
}

private fun LightCommandDto.validated(): LightCommandDto {
    RoutineValidator.lightCommandIssue(this)?.let { throw ApiValidationException(listOf(it.name)) }
    return this
}

internal fun Route.valveRoutes(c: ServerComponents) {
    get(ApiRoutes.VALVES) { call.respond(c.valves.list()) }
    post(ApiRoutes.VALVE_SCAN) { call.respond(c.valves.scan()) }
    post(ApiRoutes.VALVES) {
        val request = call.receive<AddValveRequest>()
        val added = c.valves.add(request.address, request.name)
        c.heatingLocks.update()
        call.respond(HttpStatusCode.Created, c.valves.get(added.address))
    }
    get("${ApiRoutes.VALVES}/{address}") { call.respond(c.valves.get(call.param("address"))) }
    patch("${ApiRoutes.VALVES}/{address}") {
        call.respond(c.valves.rename(call.param("address"), call.receive<RenameValveRequest>().name))
    }
    delete("${ApiRoutes.VALVES}/{address}") {
        c.valves.remove(call.param("address"))
        call.respond(HttpStatusCode.NoContent)
    }
    post("${ApiRoutes.VALVES}/{address}/refresh") { call.respond(c.valves.refresh(call.param("address"))) }
    put("${ApiRoutes.VALVES}/{address}/target") {
        call.respond(c.valves.setTarget(call.param("address"), call.receive<ValveTargetRequest>().celsius))
    }
    put("${ApiRoutes.VALVES}/{address}/stage") {
        call.respond(c.valves.setStage(call.param("address"), call.receive<ValveStageRequest>().stage))
    }
    post("${ApiRoutes.VALVES}/{address}/boost") {
        call.respond(c.valves.startBoost(call.param("address"), call.receive<ValveBoostRequest>().durationSeconds))
    }
    delete("${ApiRoutes.VALVES}/{address}/boost") { call.respond(c.valves.stopBoost(call.param("address"))) }
    put("${ApiRoutes.VALVES}/{address}/position") {
        call.respond(c.valves.setPosition(call.param("address"), call.receive<ValvePositionRequest>().percent))
    }
    delete("${ApiRoutes.VALVES}/{address}/position") { call.respond(c.valves.resumeThermostat(call.param("address"))) }
    put("${ApiRoutes.VALVES}/{address}/lock") {
        call.respond(c.valves.setChildLock(call.param("address"), call.receive<ValveLockRequest>().locked))
    }
    post("${ApiRoutes.VALVES}/{address}/calibrate") { call.respond(c.valves.calibrate(call.param("address"))) }
    post("${ApiRoutes.VALVES}/{address}/clock") { call.respond(c.valves.syncClock(call.param("address"))) }
    get("${ApiRoutes.VALVES}/{address}/offset") { call.respond(c.valves.readOffset(call.param("address"))) }
    put("${ApiRoutes.VALVES}/{address}/external-sensor") {
        val request = call.receive<ExternalSensorRequest>()
        call.respond(c.temperatureFeeder.assign(call.param("address"), request.sensorAddress))
    }
    put("${ApiRoutes.VALVES}/{address}/offset") {
        call.respond(c.valves.setOffset(call.param("address"), call.receive<ValveOffsetRequest>().offsetCelsius))
    }
}

internal fun Route.sensorRoutes(c: ServerComponents) {
    get(ApiRoutes.SENSORS) { call.respond(c.sensors.list()) }
    post(ApiRoutes.SENSOR_SCAN) { call.respond(c.sensors.scan()) }
    post(ApiRoutes.SENSORS) {
        val request = call.receive<AddSensorRequest>()
        call.respond(HttpStatusCode.Created, c.sensors.add(request.address, request.name, request.kind))
    }
    get("${ApiRoutes.SENSORS}/{address}") { call.respond(c.sensors.get(call.param("address"))) }
    patch("${ApiRoutes.SENSORS}/{address}") {
        call.respond(c.sensors.rename(call.param("address"), call.receive<RenameSensorRequest>().name))
    }
    delete("${ApiRoutes.SENSORS}/{address}") {
        c.temperatureFeeder.removeSensor(call.param("address"))
        c.heatingLocks.update()
        call.respond(HttpStatusCode.NoContent)
    }
}

internal fun Route.heatingLockRoutes(c: ServerComponents) {
    get(ApiRoutes.HEATING_LOCKS) { call.respond(c.heatingLocks.all()) }
    get(ApiRoutes.HEATING_LOCK_STATUS) { call.respond(c.heatingLocks.status()) }
    post(ApiRoutes.HEATING_LOCKS) {
        val lock = call.receive<HeatingLockDto>()
        call.respond(HttpStatusCode.Created, c.variables.withValues { c.heatingLocks.create(lock.validated(it)) })
    }
    put("${ApiRoutes.HEATING_LOCKS}/{id}") {
        val id = call.param("id")
        val lock = call.receive<HeatingLockDto>()
        call.respond(c.variables.withValues { c.heatingLocks.update(id, lock.validated(it)) } ?: throw ApiNotFoundException("heating lock $id"))
    }
    delete("${ApiRoutes.HEATING_LOCKS}/{id}") {
        val id = call.param("id")
        if (!c.heatingLocks.delete(id)) throw ApiNotFoundException("heating lock $id")
        call.respond(HttpStatusCode.NoContent)
    }
}

private fun HeatingLockDto.validated(variables: Map<String, Double>): HeatingLockDto {
    val issues = HeatingLockValidator.validate(this, variables)
    if (issues.isNotEmpty()) throw ApiValidationException(issues.map { it.name })
    return Variables.resolve(this, variables)
}

internal fun Route.routineRoutes(c: ServerComponents) {
    get(ApiRoutes.ROUTINES) { call.respond(c.routines.all()) }
    post(ApiRoutes.ROUTINE_VALIDATE) {
        val routine = call.receive<RoutineDto>()
        call.respond(c.variables.withValues { RoutineValidator.validate(routine, it) })
    }
    post(ApiRoutes.ROUTINES) {
        val routine = call.receive<RoutineDto>()
        val created = c.variables.withValues { c.routines.create(routine.validated(it)) }
        c.engine.reload()
        call.respond(HttpStatusCode.Created, created)
    }
    get("${ApiRoutes.ROUTINES}/{id}") {
        val id = call.param("id")
        call.respond(c.routines.find(id) ?: throw ApiNotFoundException("routine $id"))
    }
    put("${ApiRoutes.ROUTINES}/{id}") {
        val id = call.param("id")
        val routine = call.receive<RoutineDto>()
        val updated = c.variables.withValues { c.routines.update(id, routine.validated(it)) } ?: throw ApiNotFoundException("routine $id")
        c.engine.reload()
        call.respond(updated)
    }
    delete("${ApiRoutes.ROUTINES}/{id}") {
        val id = call.param("id")
        if (!c.routines.delete(id)) throw ApiNotFoundException("routine $id")
        c.engine.reload()
        call.respond(HttpStatusCode.NoContent)
    }
    post("${ApiRoutes.ROUTINES}/{id}/run") {
        val id = call.param("id")
        val result = c.engine.runNow(id)
        if (!result.started) throw ApiNotFoundException("routine $id")
        call.respond(HttpStatusCode.Accepted, result)
    }
}

private fun RoutineDto.validated(variables: Map<String, Double>): RoutineDto {
    val issues = RoutineValidator.validate(this, variables)
    if (issues.isNotEmpty()) throw ApiValidationException(issues.map { it.toString() })
    return Variables.resolve(this, variables)
}

internal fun Route.eventRoutes(c: ServerComponents) {
    get(ApiRoutes.EVENTS) {
        val limit = call.request.queryParameters["limit"]?.toIntOrNull()?.coerceIn(1, MAX_PAGE) ?: DEFAULT_PAGE
        val before = call.request.queryParameters["before"]?.toLongOrNull()
        val source = call.request.queryParameters["source"]?.let { value ->
            EventSource.entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
                ?: throw IllegalArgumentException("unknown source")
        }
        val events = c.events.page(before, limit, source)
        call.respond(EventPageDto(events, events.lastOrNull()?.id?.takeIf { events.size == limit }))
    }
    sse(ApiRoutes.EVENT_STREAM) {
        c.recorder.events.collect { event ->
            send(ServerSentEvent(data = ApiJson.encodeToString(EventDto.serializer(), event), event = "event", id = event.id.toString()))
        }
    }
}

internal fun Route.historyRoutes(c: ServerComponents) {
    get(ApiRoutes.HISTORY_LIGHTS) { call.respond(c.history.lightReport(call.historyQuery(c))) }
    get(ApiRoutes.HISTORY_VALVES) { call.respond(c.history.valveReport(call.historyQuery(c))) }
    get(ApiRoutes.HISTORY_SENSORS) { call.respond(c.history.sensorReport(call.historyQuery(c))) }
}

private fun RoutingCall.historyQuery(c: ServerComponents): HistoryQuery = request.queryParameters.let { query ->
    HistoryQuery.parse(query["from"], query["to"], query["resolution"], c.time.now().toEpochMilli())
}

private const val DEFAULT_PAGE = 50
private const val MAX_PAGE = 500
