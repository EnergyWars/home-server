package com.wafflehq.lightdeck.data.trv

import com.wafflehq.homeserver.core.valve.ValveCalibration
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ThermostatClient(
    private val control: ThermostatControl,
    private val listener: TrvStatusListener = TrvStatusListener.None,
    private val direct: ThermostatControl = control,
) {
    private val mutex = Mutex()

    suspend fun readStatus(address: String): ValveStatusDto = session({ it }) { control.readStatus(address) }

    suspend fun verifyOnPhone(address: String): ValveStatusDto = session({ it }) { direct.readStatus(address) }

    suspend fun setTarget(address: String, celsius: Double): ValveStatusDto =
        session({ it }) { control.setTarget(address, celsius) }

    suspend fun startBoost(address: String, durationSeconds: Int): ValveStatusDto =
        session({ it }) { control.startBoost(address, durationSeconds) }

    suspend fun stopBoost(address: String): ValveStatusDto = session({ it }) { control.stopBoost(address) }

    suspend fun readCalibration(address: String): ValveCalibration =
        session(ValveCalibration::status) { control.readCalibration(address) }

    suspend fun setTemperatureOffset(address: String, celsius: Double): ValveCalibration =
        session(ValveCalibration::status) { control.setTemperatureOffset(address, celsius) }

    suspend fun deviceChanged() = listener.onDeviceChanged()

    suspend fun forget() = mutex.withLock { listener.onRemoved() }

    private suspend fun <T : Any> session(statusOf: (T) -> ValveStatusDto, command: suspend () -> T): T =
        mutex.withLock {
            try {
                command().also { listener.onStatus(statusOf(it)) }
            } catch (error: ValveException) {
                listener.onFailure(error.error)
                throw error
            }
        }
}
