package com.wafflehq.lightdeck.domain.widget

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
) {
    val hasPendingCommand: Boolean get() = pendingTarget != null || pendingBoost != null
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
}

data class HeatingWidgetDisplay(
    val status: HeatingWidgetStatus,
    val targetCelsius: Double? = null,
    val currentCelsius: Double? = null,
    val boostActive: Boolean = false,
    val updatedAt: Long = 0L,
) {
    val showsValues: Boolean get() = status == HeatingWidgetStatus.READY || status == HeatingWidgetStatus.SENDING

    val opensApp: Boolean get() = status == HeatingWidgetStatus.NOT_CONFIGURED || status == HeatingWidgetStatus.NEEDS_APP

    val canColder: Boolean get() = showsValues && targetCelsius != null && targetCelsius > TrvTemperature.MIN_CELSIUS

    val canWarmer: Boolean get() = showsValues && targetCelsius != null && targetCelsius < TrvTemperature.MAX_CELSIUS

    companion object {
        fun of(configured: Boolean, state: HeatingWidgetState): HeatingWidgetDisplay {
            if (!configured) return HeatingWidgetDisplay(HeatingWidgetStatus.NOT_CONFIGURED)
            if (!state.hasPendingCommand) {
                state.failure?.let { return HeatingWidgetDisplay(statusOf(it)) }
                if (state.updatedAt == 0L) return HeatingWidgetDisplay(HeatingWidgetStatus.UNKNOWN)
            }
            return HeatingWidgetDisplay(
                status = if (state.hasPendingCommand) HeatingWidgetStatus.SENDING else HeatingWidgetStatus.READY,
                targetCelsius = state.pendingTarget ?: state.targetCelsius,
                currentCelsius = state.currentCelsius,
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
        }
    }
}
