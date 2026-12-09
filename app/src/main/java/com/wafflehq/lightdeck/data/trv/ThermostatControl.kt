package com.wafflehq.lightdeck.data.trv

import com.wafflehq.homeserver.core.valve.ClockTime
import com.wafflehq.homeserver.core.valve.ShellyValveClient
import com.wafflehq.homeserver.core.valve.ValveCalibration
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.shared.heating.HeatingRequest
import com.wafflehq.homeserver.shared.model.ErrorCodes
import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.data.connection.ControlRoute
import com.wafflehq.lightdeck.data.connection.RouteState

interface ThermostatControl {
    suspend fun readStatus(address: String): ValveStatusDto

    suspend fun setTarget(address: String, celsius: Double): ValveStatusDto

    suspend fun setStage(address: String, stage: HeatingStage): ValveStatusDto

    suspend fun startBoost(address: String, durationSeconds: Int): ValveStatusDto

    suspend fun stopBoost(address: String): ValveStatusDto

    suspend fun readCalibration(address: String): ValveCalibration

    suspend fun setTemperatureOffset(address: String, celsius: Double): ValveCalibration

    suspend fun calibrateValve(address: String): ValveStatusDto

    suspend fun syncClock(address: String): ValveStatusDto
}

class DirectThermostatControl(
    private val client: ShellyValveClient,
    private val now: () -> ClockTime = { ClockTime.system() },
) : ThermostatControl {
    override suspend fun syncClock(address: String) = client.setClock(address, now())

    override suspend fun readStatus(address: String) = client.readStatus(address)

    override suspend fun setTarget(address: String, celsius: Double) = client.setTarget(address, celsius)

    override suspend fun setStage(address: String, stage: HeatingStage) = client.setStage(address, stage)

    override suspend fun startBoost(address: String, durationSeconds: Int) = client.startBoost(address, durationSeconds)

    override suspend fun stopBoost(address: String) = client.stopBoost(address)

    override suspend fun readCalibration(address: String) = client.readCalibration(address)

    override suspend fun setTemperatureOffset(address: String, celsius: Double) = client.setOffset(address, celsius)

    override suspend fun calibrateValve(address: String) = client.calibrate(address)
}

class GuardedThermostatControl(
    private val delegate: ThermostatControl,
    private val locks: HeatingLocks,
) : ThermostatControl by delegate {
    override suspend fun setTarget(address: String, celsius: Double): ValveStatusDto {
        locks.check(address, HeatingRequest.Target(celsius))
        return delegate.setTarget(address, celsius)
    }

    override suspend fun setStage(address: String, stage: HeatingStage): ValveStatusDto {
        locks.check(address, HeatingRequest.Stage(stage.level))
        return delegate.setStage(address, stage)
    }

    override suspend fun startBoost(address: String, durationSeconds: Int): ValveStatusDto {
        locks.check(address, HeatingRequest.Boost)
        return delegate.startBoost(address, durationSeconds)
    }

    override suspend fun calibrateValve(address: String): ValveStatusDto {
        locks.check(address, HeatingRequest.Calibrate)
        return delegate.calibrateValve(address)
    }
}

class ServerThermostatControl(
    private val api: HomeServerApi,
    private val onValve: (ValveDto) -> Unit = {},
) : ThermostatControl {
    override suspend fun readStatus(address: String) = status { api.refreshValve(address) }

    override suspend fun setTarget(address: String, celsius: Double) = status { api.setValveTarget(address, celsius) }

    override suspend fun setStage(address: String, stage: HeatingStage) = status { api.setValveStage(address, stage.level) }

    override suspend fun startBoost(address: String, durationSeconds: Int) = status { api.startBoost(address, durationSeconds) }

    override suspend fun stopBoost(address: String) = status { api.stopBoost(address) }

    override suspend fun readCalibration(address: String) = calibration { api.readOffset(address) }

    override suspend fun setTemperatureOffset(address: String, celsius: Double) = calibration { api.setOffset(address, celsius) }

    override suspend fun calibrateValve(address: String) = status { api.calibrateValve(address) }

    override suspend fun syncClock(address: String) = status { api.syncValveClock(address) }

    private suspend fun status(call: suspend () -> ValveDto): ValveStatusDto = valve(call).requireStatus()

    private suspend fun calibration(call: suspend () -> ValveDto): ValveCalibration {
        val valve = valve(call)
        val offset = valve.temperatureOffset ?: throw ValveException(ValveError.PROTOCOL, "offset missing")
        return ValveCalibration(valve.requireStatus(), offset)
    }

    private suspend fun valve(call: suspend () -> ValveDto): ValveDto = try {
        call().also(onValve)
    } catch (error: ServerException) {
        throw error.toValveException()
    }

    private fun ValveDto.requireStatus(): ValveStatusDto =
        status ?: throw ValveException(ValveError.UNREACHABLE, lastError)
}

fun ServerException.toValveException(): ValveException {
    val error = when (code) {
        ServerException.NETWORK, ErrorCodes.VALVE_UNREACHABLE -> ValveError.UNREACHABLE
        ErrorCodes.BLUETOOTH_UNAVAILABLE -> ValveError.BLUETOOTH_UNAVAILABLE
        ErrorCodes.NOT_FOUND -> ValveError.UNKNOWN_VALVE
        ErrorCodes.VALVE_ERROR -> ValveError.PROTOCOL
        ErrorCodes.HEATING_LOCKED -> ValveError.LOCKED
        else -> ValveError.REJECTED
    }
    val detail = if (error == ValveError.LOCKED) details.joinToString() else details.firstOrNull() ?: code
    return ValveException(error, detail, this)
}

class RoutedThermostatControl(
    private val routes: Map<ControlRoute, ThermostatControl>,
    private val routesFor: suspend (String) -> Set<ControlRoute>,
    private val state: RouteState = RouteState(),
) : ThermostatControl {
    override suspend fun readStatus(address: String) = call(address) { it.readStatus(address) }

    override suspend fun setTarget(address: String, celsius: Double) = call(address) { it.setTarget(address, celsius) }

    override suspend fun setStage(address: String, stage: HeatingStage) = call(address) { it.setStage(address, stage) }

    override suspend fun startBoost(address: String, durationSeconds: Int) =
        call(address) { it.startBoost(address, durationSeconds) }

    override suspend fun stopBoost(address: String) = call(address) { it.stopBoost(address) }

    override suspend fun readCalibration(address: String) = call(address) { it.readCalibration(address) }

    override suspend fun setTemperatureOffset(address: String, celsius: Double) =
        call(address) { it.setTemperatureOffset(address, celsius) }

    override suspend fun calibrateValve(address: String) = call(address) { it.calibrateValve(address) }

    override suspend fun syncClock(address: String) = call(address) { it.syncClock(address) }

    private suspend fun <T> call(address: String, block: suspend (ThermostatControl) -> T): T {
        val available = routes.filterKeys { it in routesFor(address) }
        if (available.isEmpty()) throw ValveException(ValveError.UNKNOWN_VALVE, address)
        return state.call(available, block)
    }
}
