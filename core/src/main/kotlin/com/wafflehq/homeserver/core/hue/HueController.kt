package com.wafflehq.homeserver.core.hue

import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import kotlinx.serialization.json.JsonObject

class HueController(
    private val api: HueBridgeApi,
    private val resources: suspend () -> Collection<JsonObject>,
    private val mapper: HueSnapshotMapper = HueSnapshotMapper(),
) {
    suspend fun setLight(id: String, command: LightCommandDto) {
        val resource = require(id, HueTypes.LIGHT)
        val effectsV2 = resource["effects_v2"] != null || resource["effects"] == null
        api.put(HueTypes.LIGHT, id, HueCommandEncoder.encode(command, EncodeTarget.LIGHT, effectsV2))
    }

    suspend fun setGroup(id: String, command: LightCommandDto) {
        require(id, HueTypes.GROUPED_LIGHT)
        api.put(HueTypes.GROUPED_LIGHT, id, HueCommandEncoder.encode(command, EncodeTarget.GROUP))
    }

    suspend fun recallScene(id: String, brightness: Double? = null, transitionMs: Long? = null) {
        require(id, HueTypes.SCENE)
        api.put(HueTypes.SCENE, id, HueCommandEncoder.sceneRecall(brightness, transitionMs))
    }

    suspend fun updateMotionSensor(id: String, update: MotionSensorSettingsDto) {
        require(id, HueTypes.MOTION)
        val sensor = mapper.map(resources(), null).motionSensors.first { it.id == id }
        if (update.enabled != null || update.sensitivity != null) {
            val max = sensor.sensitivityMax
            require(update.sensitivity == null || max == null || update.sensitivity in 0..max) {
                "sensitivity must be between 0 and $max"
            }
            api.put(HueTypes.MOTION, id, HueCommandEncoder.motionSettings(update))
        }
        update.temperatureEnabled?.let { enabled ->
            sensor.temperatureId?.let { api.put(HueTypes.TEMPERATURE, it, HueCommandEncoder.enabled(enabled)) }
        }
        update.lightLevelEnabled?.let { enabled ->
            sensor.lightLevelId?.let { api.put(HueTypes.LIGHT_LEVEL, it, HueCommandEncoder.enabled(enabled)) }
        }
    }

    private suspend fun require(id: String, type: String): JsonObject =
        resources().firstOrNull { it.id == id && it.type == type } ?: throw HueException.NotFound("$type/$id")
}
