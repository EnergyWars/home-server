package com.wafflehq.homeserver.core.hue

import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.homeserver.shared.model.PowerUpDto
import com.wafflehq.homeserver.shared.model.XyColor
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.math.abs

enum class EncodeTarget { LIGHT, GROUP }

object HueCommandEncoder {
    private const val MAX_BRIGHTNESS = 100.0

    fun encode(command: LightCommandDto, target: EncodeTarget, effectsV2: Boolean = true): JsonObject = buildJsonObject {
        command.on?.let { on -> putJsonObject("on") { put("on", on) } }
        command.brightness?.let { brightness ->
            putJsonObject("dimming") { put("brightness", brightness.coerceIn(0.0, MAX_BRIGHTNESS)) }
        }
        command.brightnessDelta?.takeIf { it != 0.0 }?.let { delta ->
            putJsonObject("dimming_delta") {
                put("action", if (delta > 0) "up" else "down")
                put("brightness_delta", abs(delta).coerceAtMost(MAX_BRIGHTNESS))
            }
        }
        command.mirek?.let { mirek -> putJsonObject("color_temperature") { put("mirek", mirek) } }
        command.xy?.let { xy -> putJsonObject("color") { putXy(xy) } }
        command.alert?.let { alert -> putJsonObject("alert") { put("action", alert) } }
        command.signal?.let { signal ->
            putJsonObject("signaling") {
                put("signal", signal)
                command.signalDurationMs?.let { put("duration", it) }
            }
        }
        val dynamicsDuration = command.transitionMs
        if (dynamicsDuration != null || command.dynamicsSpeed != null) {
            putJsonObject("dynamics") {
                dynamicsDuration?.let { put("duration", it) }
                command.dynamicsSpeed?.let { put("speed", it.coerceIn(0.0, 1.0)) }
            }
        }
        if (target == EncodeTarget.LIGHT) encodeLightOnly(command, effectsV2)
    }

    private fun JsonObjectBuilder.encodeLightOnly(command: LightCommandDto, effectsV2: Boolean) {
        command.gradient?.takeIf { it.isNotEmpty() }?.let { points ->
            putJsonObject("gradient") {
                putJsonArray("points") {
                    points.forEach { point -> add(buildJsonObject { putJsonObject("color") { putXy(point) } }) }
                }
            }
        }
        command.effect?.let { effect ->
            if (effectsV2) {
                putJsonObject("effects_v2") { putJsonObject("action") { put("effect", effect) } }
            } else {
                putJsonObject("effects") { put("effect", effect) }
            }
        }
        command.timedEffect?.let { effect ->
            putJsonObject("timed_effects") {
                put("effect", effect)
                command.timedEffectDurationMs?.let { put("duration", it) }
            }
        }
        command.powerUp?.let { putJsonObject("powerup") { encodePowerUp(it) } }
    }

    private fun JsonObjectBuilder.encodePowerUp(powerUp: PowerUpDto) {
        put("preset", powerUp.preset)
        if (powerUp.preset != CUSTOM) return
        putJsonObject("on") {
            put("mode", "on")
            putJsonObject("on") { put("on", powerUp.on ?: true) }
        }
        powerUp.brightness?.let { brightness ->
            putJsonObject("dimming") {
                put("mode", "dimming")
                putJsonObject("dimming") { put("brightness", brightness.coerceIn(0.0, MAX_BRIGHTNESS)) }
            }
        }
        when {
            powerUp.mirek != null -> putJsonObject("color") {
                put("mode", "color_temperature")
                putJsonObject("color_temperature") { put("mirek", powerUp.mirek) }
            }
            else -> powerUp.xy?.let { xy ->
                putJsonObject("color") {
                    put("mode", "color")
                    putJsonObject("color") { putXy(xy) }
                }
            }
        }
    }

    private fun JsonObjectBuilder.putXy(xy: XyColor) {
        putJsonObject("xy") {
            put("x", xy.x.coerceIn(0.0, 1.0))
            put("y", xy.y.coerceIn(0.0, 1.0))
        }
    }

    fun sceneRecall(brightness: Double?, durationMs: Long?): JsonObject = buildJsonObject {
        putJsonObject("recall") {
            put("action", "active")
            durationMs?.let { put("duration", it) }
            brightness?.let { putJsonObject("dimming") { put("brightness", it.coerceIn(0.0, MAX_BRIGHTNESS)) } }
        }
    }

    fun motionSettings(settings: MotionSensorSettingsDto): JsonObject = buildJsonObject {
        settings.enabled?.let { put("enabled", it) }
        settings.sensitivity?.let { putJsonObject("sensitivity") { put("sensitivity", it) } }
    }

    fun enabled(enabled: Boolean): JsonObject = buildJsonObject { put("enabled", enabled) }

    fun pairing(deviceType: String): String = buildJsonObject {
        put("devicetype", deviceType)
        put("generateclientkey", true)
    }.toString()

    private const val CUSTOM = "custom"
}
