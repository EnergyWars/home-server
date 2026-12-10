package com.wafflehq.homeserver.core.valve

import com.wafflehq.homeserver.shared.model.HeatingStage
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
import kotlinx.serialization.json.booleanOrNull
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
    val calibrationSettleMs: Long = 10_000,
)

class ShellyValveClient(
    private val radio: GattConnector,
    private val timing: ValveClientTiming = ValveClientTiming(),
) {
    private val mutex = Mutex()

    suspend fun readStatus(address: String): ValveStatusDto = statusSession(address) {}

    suspend fun setTarget(address: String, celsius: Double): ValveStatusDto = statusSession(address) {
        it.configure { put("enable", true); put(MIN_POSITION_KEY, 0) }
        it.call("TRV.SetTarget", params { put("target_C", ValveLimits.clampTarget(celsius)) })
    }

    suspend fun setStage(address: String, stage: HeatingStage): ValveStatusDto = statusSession(address) {
        it.configure { put("enable", true); put(MIN_POSITION_KEY, stage.valvePercent) }
        it.call("TRV.SetTarget", params { put("target_C", ValveLimits.MIN_CELSIUS) })
    }

    suspend fun setMinOpening(address: String, percent: Int): ValveStatusDto = statusSession(address) {
        it.configure { put("enable", true); put(MIN_POSITION_KEY, ValveLimits.clampPosition(percent)) }
    }

    suspend fun startBoost(address: String, durationSeconds: Int): ValveStatusDto = statusSession(address) {
        it.call("TRV.SetBoost", params { put("duration", durationSeconds.coerceIn(1, ValveLimits.MAX_BOOST_SECONDS)) })
    }

    suspend fun stopBoost(address: String): ValveStatusDto = statusSession(address) {
        it.call("TRV.ClearBoost", params {})
    }

    suspend fun setPosition(address: String, percent: Int): ValveStatusDto = statusSession(address) {
        it.configure { put("enable", false); put(MIN_POSITION_KEY, 0) }
        it.call("TRV.SetPosition", params { put("pos", ValveLimits.clampPosition(percent)) })
    }

    suspend fun calibrate(address: String): ValveStatusDto = mutex.withLock {
        bounded(address, repeatable = false) { it.call("TRV.Calibrate", params {}) != null }
        delay(timing.calibrationSettleMs)
        bounded(address, repeatable = true) { it.status() }
    }

    suspend fun resumeThermostat(address: String): ValveStatusDto = statusSession(address) {
        it.configure { put("enable", true) }
    }

    suspend fun setChildLock(address: String, locked: Boolean): ValveStatusDto = statusSession(address) {
        it.call(
            "Sys.SetConfig",
            buildJsonObject { putJsonObject("config") { putJsonObject("ui") { put("lock", locked) } } },
        )
    }

    suspend fun setClock(address: String, time: ClockTime): ValveStatusDto = statusSession(address) {
        it.call(
            "Sys.SetTime",
            buildJsonObject {
                put("unixtime", time.unixSeconds)
                put("offset", time.offsetSeconds)
            },
        )
    }

    suspend fun readChildLock(address: String): Boolean = session(address) {
        val ui = it.call("Sys.GetConfig", buildJsonObject {})?.get("ui") as? JsonObject
        ui?.primitive("lock")?.booleanOrNull ?: false
    }

    suspend fun setExternalTemperature(address: String, celsius: Double?): ValveStatusDto = statusSession(address) {
        it.call("TRV.SetExternalTemperature", params { celsius?.let { value -> put("t_C", value) } })
    }

    suspend fun readCalibration(address: String): ValveCalibration = session(address) { it.calibration() }

    suspend fun setOffset(address: String, celsius: Double): ValveCalibration = session(address) {
        it.call(
            "Temperature.SetConfig",
            params { putJsonObject("config") { put("offset_C", ValveLimits.clampOffset(celsius)) } },
        )
        it.calibration()
    }

    private suspend fun statusSession(
        address: String,
        command: suspend (ShellyRpcChannel) -> Unit,
    ): ValveStatusDto = session(address) {
        command(it)
        it.status()
    }

    private suspend fun <T : Any> session(address: String, command: suspend (ShellyRpcChannel) -> T): T =
        mutex.withLock { bounded(address, repeatable = true, command) }

    private suspend fun <T : Any> bounded(
        address: String,
        repeatable: Boolean,
        command: suspend (ShellyRpcChannel) -> T,
    ): T = withTimeoutOrNull(timing.sessionTimeoutMs) { retrying(address, repeatable, command) }
        ?: throw ValveException(ValveError.UNREACHABLE, "session timeout")

    private suspend fun <T> retrying(address: String, repeatable: Boolean, command: suspend (ShellyRpcChannel) -> T): T {
        var connected = false
        val attempt: suspend () -> T = {
            val link = radio.connect(address)
            connected = true
            try {
                command(ShellyRpcChannel(link, timing.pollIntervalMs))
            } finally {
                link.close()
            }
        }
        return try {
            attempt()
        } catch (error: ValveException) {
            if (error.error != ValveError.UNREACHABLE || (connected && !repeatable)) throw error
            delay(timing.reconnectDelayMs)
            attempt()
        }
    }

    private suspend fun ShellyRpcChannel.configure(config: JsonObjectBuilder.() -> Unit) {
        call("TRV.SetConfig", params { putJsonObject("config", config) })
    }

    private suspend fun ShellyRpcChannel.status(): ValveStatusDto {
        val status = parseStatus(call("TRV.GetStatus", params {}))
        val config = call("TRV.GetConfig", params {})
        return status.copy(
            minValvePercent = config?.primitive(MIN_POSITION_KEY)?.intOrNull,
            thermostatEnabled = config?.primitive("enable")?.booleanOrNull ?: true,
        )
    }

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
        const val MIN_POSITION_KEY = "min_valve_position"
    }
}
