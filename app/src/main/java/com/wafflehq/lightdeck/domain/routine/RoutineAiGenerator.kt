package com.wafflehq.lightdeck.domain.routine

import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.util.ApiJson
import com.wafflehq.lib.gemini.GeminiError
import com.wafflehq.lib.gemini.GeminiGateway
import com.wafflehq.lib.gemini.GeminiJson
import com.wafflehq.lib.gemini.GeminiRequest
import com.wafflehq.lib.gemini.GeminiResult
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class RoutineAiGenerator(private val gateway: GeminiGateway) {

    suspend fun generate(
        description: String,
        snapshot: HomeSnapshotDto?,
        valves: List<ValveDto>?,
        sensors: List<SensorDto> = emptyList(),
    ): GeminiResult<RoutineDto> {
        val request = GeminiRequest(
            systemPrompt = SYSTEM_PROMPT,
            userText = buildUserText(description.trim().take(MAX_DESCRIPTION_LENGTH), snapshot ?: HomeSnapshotDto(), valves.orEmpty(), sensors),
        )
        return when (val result = gateway.generate(request)) {
            is GeminiResult.Failure -> result
            is GeminiResult.Success -> parse(result.value)
        }
    }

    internal fun buildUserText(
        description: String,
        snapshot: HomeSnapshotDto,
        valves: List<ValveDto>,
        sensors: List<SensorDto> = emptyList(),
    ): String {
        val devices = buildJsonObject {
            put("lights", entries(snapshot.lights.map { it.id to it.name }))
            put("groups", entries(snapshot.groups.map { it.id to "${it.name} (${it.kind.name.lowercase()})" }))
            put("scenes", entries(snapshot.scenes.map { it.id to it.name }))
            put("motionSensors", buildJsonArray {
                snapshot.motionSensors.forEach { sensor ->
                    add(buildJsonObject {
                        put("sensorId", sensor.id)
                        put("name", sensor.name)
                        sensor.lightLevelId?.let { put("lightLevelId", it) }
                        sensor.temperatureId?.let { put("temperatureId", it) }
                    })
                }
            })
            put("buttons", entries(snapshot.buttons.map { it.id to "${it.name} ${it.controlId ?: ""}".trim() }))
            put("valves", entries(valves.map { it.address to it.name }))
            put("contactSensors", entries(sensors.filter { it.kind == SensorKind.CONTACT }.map { it.address to it.name }))
            put("climateSensors", entries(sensors.filter { it.kind == SensorKind.CLIMATE }.map { it.address to it.name }))
        }
        return "Devices: $devices\nRequest: $description"
    }

    internal fun parse(text: String): GeminiResult<RoutineDto> {
        val root = GeminiJson.parseObject(text) ?: return GeminiResult.Failure(GeminiError.InvalidResponse)
        val routine = root[ROUTINE_FIELD] as? JsonObject ?: root
        return try {
            GeminiResult.Success(ApiJson.decodeFromJsonElement(RoutineDto.serializer(), routine).copy(id = "", lastRunAt = null, lastResult = null))
        } catch (_: SerializationException) {
            GeminiResult.Failure(GeminiError.InvalidResponse)
        } catch (_: IllegalArgumentException) {
            GeminiResult.Failure(GeminiError.InvalidResponse)
        }
    }

    private fun entries(items: List<Pair<String, String>>): JsonArray = buildJsonArray {
        items.forEach { (id, name) -> add(buildJsonObject { put("id", JsonPrimitive(id)); put("name", JsonPrimitive(name)) }) }
    }

    companion object {
        const val MAX_DESCRIPTION_LENGTH = 1_000
        private const val ROUTINE_FIELD = "routine"
        internal val SYSTEM_PROMPT = """
            You create smart home automation routines. Reply only with JSON of the form {"routine": {...}}.
            Routine fields: name (string, language of the request), enabled (true), cooldownSeconds (int), triggers, conditions, actions.
            Every trigger, condition and action is an object with a "type" field. Only use ids from the device list.
            Any trigger starts the routine if all conditions are met. If the request needs triggers with different conditions for the same actions, add "branches":[{"triggers":[...],"conditions":[...]}] with one entry per additional alternative.
            Triggers:
            {"type":"time","at":"HH:mm","days":["MONDAY",...]}
            {"type":"sun","event":"SUNRISE|SUNSET","offsetMinutes":int,"days":[...]}
            {"type":"interval","minutes":int}
            {"type":"motion","sensorId":motionSensor.sensorId}
            {"type":"no_motion","sensorId":motionSensor.sensorId,"minutes":int}
            {"type":"light_level","sensorId":motionSensor.lightLevelId,"comparison":"BELOW|ABOVE","lux":number}
            {"type":"temperature","source":"HUE_SENSOR|VALVE|BLE_SENSOR","sourceId":temperatureId, valve id or climateSensor id,"comparison":"BELOW|ABOVE","celsius":number}
            {"type":"button","buttonId":id,"event":"short_release|long_press|double_short_release|initial_press|repeat|long_release"}
            {"type":"light_state","targetType":"LIGHT|GROUP","targetId":id,"on":bool}
            {"type":"contact","sensorId":contactSensor id,"open":bool,"minutes":int}  (door/window sensor, minutes 0 = immediately)
            {"type":"humidity","sensorId":climateSensor id,"comparison":"BELOW|ABOVE","percent":0-100}
            {"type":"brightness","sensorId":contactSensor or climateSensor id,"brightness":"DARK|TWILIGHT|BRIGHT"}
            Contact sensor ids also work as motion/no_motion sensorId. Contact and climate sensor ids also work as buttonId with event short_release.
            Conditions:
            {"type":"time_window","from":"HH:mm","to":"HH:mm"}
            {"type":"weekdays","days":[...]}
            {"type":"day_phase","phase":"DAYLIGHT|DARK"}
            {"type":"light_level","sensorId":lightLevelId,"comparison":"BELOW|ABOVE","lux":number}
            {"type":"light_state","targetType":"LIGHT|GROUP","targetId":id,"on":bool}
            {"type":"motion_state","sensorId":sensorId,"motion":bool}
            {"type":"temperature","source":"HUE_SENSOR|VALVE|BLE_SENSOR","sourceId":id,"comparison":"BELOW|ABOVE","celsius":number}
            {"type":"contact","sensorId":contactSensor id,"open":bool}
            {"type":"humidity","sensorId":climateSensor id,"comparison":"BELOW|ABOVE","percent":0-100}
            {"type":"brightness","sensorId":contactSensor or climateSensor id,"brightness":"DARK|TWILIGHT|BRIGHT"}
            {"type":"group","operator":"ALL|ANY|NONE","conditions":[...]}  (ALL = and, ANY = or, NONE = not; groups can be nested up to 4 levels)
            Top-level conditions must all be met. Use groups for or/not logic.
            Actions:
            {"type":"light","targetType":"LIGHT|GROUP","targetId":id,"command":{"on":bool,"brightness":0-100,"mirek":153-500,"xy":{"x":0-1,"y":0-1},"effect":"candle|fire|prism|sparkle|opal|glisten|underwater|cosmos|sunbeam|enchant|no_effect","transitionMs":int}}
            {"type":"scene","sceneId":id}
            {"type":"valve_target","address":valve id,"celsius":4-30}
            {"type":"valve_boost","address":valve id,"durationSeconds":int}
            {"type":"valve_boost_stop","address":valve id}
            {"type":"valve_stage","address":valve id,"stage":0-5}  (heating level like a classic radiator knob, 0 = off)
            {"type":"valve_position","address":valve id,"percent":0-100}  (fixed valve opening)
            {"type":"valve_thermostat","address":valve id}  (back to temperature control)
            {"type":"valve_lock","address":valve id,"locked":bool}  (child lock)
            {"type":"motion_sensor","sensorId":sensorId,"enabled":bool}
            {"type":"delay","seconds":int}
            Omit command fields you do not need. Prefer groups for rooms.
        """.trimIndent()
    }
}
