package com.wafflehq.homeserver.core.valve

import com.wafflehq.homeserver.shared.model.ValveIssue
import com.wafflehq.homeserver.shared.model.ValveLimits
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

data class ValveCalibration(val status: ValveStatusDto, val offsetCelsius: Double)

data class ValveClientTiming(
    val sessionTimeoutMs: Long = 45_000,
    val reconnectDelayMs: Long = 600,
    val pollIntervalMs: Long = 200,
)

class ShellyValveClient(
    private val radio: GattConnector,
    private val timing: ValveClientTiming = ValveClientTiming(),
) {
    private val mutex = Mutex()

    suspend fun readStatus(address: String): ValveStatusDto = statusSession(address) {}

    suspend fun setTarget(address: String, celsius: Double): ValveStatusDto = statusSession(address) {
        it.call("TRV.SetTarget", params { put("target_C", ValveLimits.clampTarget(celsius)) })
    }

    suspend fun startBoost(address: String, durationSeconds: Int): ValveStatusDto = statusSession(address) {
        it.call("TRV.SetBoost", params { put("duration", durationSeconds.coerceIn(1, ValveLimits.MAX_BOOST_SECONDS)) })
    }

    suspend fun stopBoost(address: String): ValveStatusDto = statusSession(address) {
        it.call("TRV.ClearBoost", params {})
    }

    suspend fun setPosition(address: String, percent: Int): ValveStatusDto = statusSession(address) {
        it.call("TRV.SetConfig", params { putJsonObject("config") { put("enable", false) } })
        it.call("TRV.SetPosition", params { put("pos", ValveLimits.clampPosition(percent)) })
    }

    suspend fun resumeThermostat(address: String): ValveStatusDto = statusSession(address) {
        it.call("TRV.SetConfig", params { putJsonObject("config") { put("enable", true) } })
    }

    suspend fun setChildLock(address: String, locked: Boolean): ValveStatusDto = statusSession(address) {
        it.call(
            "Sys.SetConfig",
            buildJsonObject { putJsonObject("config") { putJsonObject("ui") { put("lock", locked) } } },
        )
    }

    suspend fun readCalibration(address: String): ValveCalibration = session(address) { it.calibration() }

    suspend fun setOffset(address: String, celsius: Double): ValveCalibration = session(address) {
        it.call(
            "Temperature.SetConfig",
            params { putJsonObject("config") { put("offset_C", ValveLimits.clampOffset(celsius)) } },
        )
        it.calibration()
    }

    private suspend fun statusSession(address: String, command: suspend (ShellyRpcChannel) -> Unit): ValveStatusDto =
        session(address) {
            command(it)
            it.status()
        }

    private suspend fun <T : Any> session(address: String, command: suspend (ShellyRpcChannel) -> T): T =
        mutex.withLock {
            withTimeoutOrNull(timing.sessionTimeoutMs) {
                val link = connect(address)
                try {
                    command(ShellyRpcChannel(link, timing.pollIntervalMs))
                } finally {
                    link.close()
                }
            } ?: throw ValveException(ValveError.UNREACHABLE, "session timeout")
        }

    private suspend fun connect(address: String): GattLink = try {
        radio.connect(address)
    } catch (error: ValveException) {
        if (error.error != ValveError.UNREACHABLE) throw error
        delay(timing.reconnectDelayMs)
        radio.connect(address)
    }

    private suspend fun ShellyRpcChannel.status(): ValveStatusDto = parseStatus(call("TRV.GetStatus", params {}))

    private suspend fun ShellyRpcChannel.calibration(): ValveCalibration {
        val offset = (call("Temperature.GetConfig", params {})?.get("offset_C") as? JsonPrimitive)?.doubleOrNull
            ?: throw ValveException(ValveError.PROTOCOL, "temperature config without offset")
        return ValveCalibration(status(), offset)
    }

    private fun params(build: JsonObjectBuilder.() -> Unit): JsonObject = buildJsonObject {
        put("id", COMPONENT_ID)
        build()
    }

    private fun parseStatus(result: JsonObject?): ValveStatusDto {
        if (result == null) throw ValveException(ValveError.PROTOCOL, "status without result")
        return ValveStatusDto(
            currentCelsius = result.primitive("current_C")?.doubleOrNull,
            targetCelsius = result.primitive("target_C")?.doubleOrNull,
            valvePercent = result.primitive("pos")?.intOrNull,
            boostActive = result["boost"] is JsonObject,
            issues = (result["errors"] as? JsonArray).orEmpty()
                .mapNotNull { issueOf((it as? JsonPrimitive)?.contentOrNull) }
                .toSet(),
        )
    }

    private fun JsonObject.primitive(key: String): JsonPrimitive? = this[key] as? JsonPrimitive

    private fun issueOf(code: String?): ValveIssue? = when (code) {
        "not_calibrated" -> ValveIssue.NOT_CALIBRATED
        "not_mounted" -> ValveIssue.NOT_MOUNTED
        "battery_low" -> ValveIssue.BATTERY_LOW
        "ext_temp_missing" -> ValveIssue.EXTERNAL_TEMPERATURE_MISSING
        else -> null
    }

    private companion object {
        const val COMPONENT_ID = 0
    }
}
