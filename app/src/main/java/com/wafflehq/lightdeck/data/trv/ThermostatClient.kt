package com.wafflehq.lightdeck.data.trv

import com.wafflehq.homeserver.core.valve.ValveCalibration
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.shared.model.HeatingMode
import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.lightdeck.domain.trv.TrvTemperature
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ThermostatClient(
    private val control: ThermostatControl,
    private val listener: TrvStatusListener = TrvStatusListener.None,
    private val direct: ThermostatControl = control,
    private val memory: TrvSettingsRepository,
    private val roomTemperature: suspend (String) -> Double? = { null },
) {
    private val mutex = Mutex()

    suspend fun readStatus(address: String): ValveStatusDto = session(address, { it }) { control.readStatus(address) }

    suspend fun verifyOnPhone(address: String): ValveStatusDto = session(address, { it }) { direct.readStatus(address) }

    suspend fun setTarget(address: String, celsius: Double): ValveStatusDto =
        session(address, { it }) { control.setTarget(address, celsius) }

    suspend fun setStage(address: String, stage: HeatingStage): ValveStatusDto =
        session(address, { it }) { control.setStage(address, stage) }

    suspend fun comfortTarget(address: String): Double = memory.comfortTarget(address) ?: TrvTemperature.DEFAULT_CELSIUS

    suspend fun lastBattery(address: String): Int? = memory.battery(address)

    suspend fun reportBattery(address: String, percent: Int) {
        memory.rememberBattery(address, percent)
        listener.onBattery(percent)
    }

    suspend fun startBoost(address: String, durationSeconds: Int): ValveStatusDto =
        session(address, { it }) { control.startBoost(address, durationSeconds) }

    suspend fun stopBoost(address: String): ValveStatusDto = session(address, { it }) { control.stopBoost(address) }

    suspend fun readCalibration(address: String): ValveCalibration =
        session(address, ValveCalibration::status) { control.readCalibration(address) }

    suspend fun setTemperatureOffset(address: String, celsius: Double): ValveCalibration =
        session(address, ValveCalibration::status) { control.setTemperatureOffset(address, celsius) }

    suspend fun calibrateValve(address: String): ValveStatusDto = session(address, { it }) { control.calibrateValve(address) }

    suspend fun syncClock(address: String): ValveStatusDto = session(address, { it }) { control.syncClock(address) }

    suspend fun deviceChanged() = listener.onDeviceChanged()

    suspend fun forget() = mutex.withLock { listener.onRemoved() }

    private suspend fun <T : Any> session(
        address: String,
        statusOf: (T) -> ValveStatusDto,
        command: suspend () -> T,
    ): T =
        mutex.withLock {
            try {
                command().also {
                    val status = statusOf(it)
                    remember(address, status)
                    listener.onStatus(status)
                    listener.onRoomTemperature(roomTemperature(address))
                }
            } catch (error: ValveException) {
                listener.onFailure(error.error)
                throw error
            }
        }

    private suspend fun remember(address: String, status: ValveStatusDto) {
        val target = status.targetCelsius ?: return
        if (status.mode == HeatingMode.TEMPERATURE) memory.rememberComfortTarget(address, target)
    }
}
