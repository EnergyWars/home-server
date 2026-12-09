package com.wafflehq.lightdeck.domain.widget

import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.homeserver.shared.model.HeatingMode
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.lightdeck.domain.trv.TrvTemperature

data class HeatingWidgetState(
    val currentCelsius: Double? = null,
    val targetCelsius: Double? = null,
    val boostActive: Boolean = false,
    val failure: ValveError? = null,
    val updatedAt: Long = 0L,
    val pendingTarget: Double? = null,
    val pendingBoost: Boolean? = null,
    val revision: Long = 0L,
    val minValvePercent: Int? = null,
    val thermostatEnabled: Boolean = true,
    val batteryPercent: Int? = null,
    val roomCelsius: Double? = null,
    val pendingStage: Int? = null,
    val valvePercent: Int? = null,
) {
    val hasPendingCommand: Boolean get() = pendingTarget != null || pendingBoost != null || pendingStage != null
}

enum class HeatingWidgetStatus {
    NOT_CONFIGURED,
    UNKNOWN,
    READY,
    SENDING,
    UNREACHABLE,
    BLUETOOTH_OFF,
    NEEDS_APP,
    ERROR,
    LOCKED,
}

data class HeatingWidgetDisplay(
    val status: HeatingWidgetStatus,
    val targetCelsius: Double? = null,
    val currentCelsius: Double? = null,
    val boostActive: Boolean = false,
    val updatedAt: Long = 0L,
    val mode: HeatingMode = HeatingMode.TEMPERATURE,
    val stage: HeatingStage? = null,
    val batteryPercent: Int? = null,
) {
    val showsValues: Boolean
        get() = status in setOf(HeatingWidgetStatus.READY, HeatingWidgetStatus.SENDING, HeatingWidgetStatus.LOCKED)

    val opensApp: Boolean get() = status == HeatingWidgetStatus.NOT_CONFIGURED || status == HeatingWidgetStatus.NEEDS_APP

    val canColder: Boolean
        get() = showsValues && (leavesMode || targetCelsius != null && targetCelsius > TrvTemperature.MIN_CELSIUS)

    val canWarmer: Boolean
        get() = showsValues && status != HeatingWidgetStatus.LOCKED &&
            (leavesMode || targetCelsius != null && targetCelsius < TrvTemperature.MAX_CELSIUS)

    val leavesMode: Boolean get() = mode != HeatingMode.TEMPERATURE

    companion object {
        fun of(configured: Boolean, state: HeatingWidgetState): HeatingWidgetDisplay {
            if (!configured) return HeatingWidgetDisplay(HeatingWidgetStatus.NOT_CONFIGURED)
            val battery = state.batteryPercent
            if (!state.hasPendingCommand) {
                state.failure?.takeIf { it != ValveError.LOCKED || state.updatedAt == 0L }
                    ?.let { return HeatingWidgetDisplay(statusOf(it), batteryPercent = battery) }
                if (state.updatedAt == 0L) return HeatingWidgetDisplay(HeatingWidgetStatus.UNKNOWN, batteryPercent = battery)
            }
            val confirmed = ValveStatusDto(
                targetCelsius = state.targetCelsius,
                minValvePercent = state.minValvePercent,
                thermostatEnabled = state.thermostatEnabled,
            )
            val leaving = state.pendingTarget != null
            val requested = state.pendingStage?.let(HeatingStage::ofLevel)
            return HeatingWidgetDisplay(
                mode = when {
                    requested != null -> HeatingMode.STAGE
                    leaving -> HeatingMode.TEMPERATURE
                    else -> confirmed.mode
                },
                stage = requested ?: confirmed.stage.takeUnless { leaving },
                batteryPercent = battery,
                status = when {
                    state.hasPendingCommand -> HeatingWidgetStatus.SENDING
                    state.failure == ValveError.LOCKED -> HeatingWidgetStatus.LOCKED
                    else -> HeatingWidgetStatus.READY
                },
                targetCelsius = state.pendingTarget ?: state.targetCelsius,
                currentCelsius = state.roomCelsius ?: state.currentCelsius,
                boostActive = state.pendingBoost ?: state.boostActive,
                updatedAt = state.updatedAt,
            )
        }

        private fun statusOf(error: ValveError): HeatingWidgetStatus = when (error) {
            ValveError.UNREACHABLE -> HeatingWidgetStatus.UNREACHABLE
            ValveError.BLUETOOTH_OFF -> HeatingWidgetStatus.BLUETOOTH_OFF
            ValveError.PERMISSION_MISSING,
            ValveError.NOT_PAIRED,
            ValveError.PAIRING_FAILED,
            ValveError.BLUETOOTH_UNAVAILABLE,
            -> HeatingWidgetStatus.NEEDS_APP
            ValveError.PROTOCOL, ValveError.REJECTED, ValveError.UNKNOWN_VALVE -> HeatingWidgetStatus.ERROR
            ValveError.LOCKED -> HeatingWidgetStatus.LOCKED
        }
    }
}
