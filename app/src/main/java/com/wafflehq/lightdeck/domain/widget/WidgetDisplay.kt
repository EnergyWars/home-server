package com.wafflehq.lightdeck.domain.widget

enum class WidgetConnection { UNKNOWN, CONNECTED, OFFLINE, ERROR, NOT_CONFIGURED }

enum class WidgetStatus { ON, OFF, UNKNOWN, OFFLINE, ERROR, NOT_CONFIGURED, FAILED }

data class WidgetState(
    val on: Boolean? = null,
    val connection: WidgetConnection = WidgetConnection.UNKNOWN,
    val cooldownUntil: Long = 0L,
    val cooldownSeconds: Int = 0,
) {
    fun isCoolingDown(now: Long): Boolean = cooldownSeconds > 0 && cooldownUntil > now
}

data class WidgetDisplay(val status: WidgetStatus, val cooldownSeconds: Int = 0) {
    val clickable: Boolean get() = status != WidgetStatus.FAILED

    val tapOnlyFetches: Boolean get() = status == WidgetStatus.OFFLINE || status == WidgetStatus.ERROR

    val active: Boolean get() = status == WidgetStatus.ON

    companion object {
        fun of(state: WidgetState, now: Long): WidgetDisplay = when {
            state.isCoolingDown(now) -> WidgetDisplay(WidgetStatus.FAILED, state.cooldownSeconds)
            state.connection == WidgetConnection.OFFLINE -> WidgetDisplay(WidgetStatus.OFFLINE)
            state.connection == WidgetConnection.ERROR -> WidgetDisplay(WidgetStatus.ERROR)
            state.connection == WidgetConnection.NOT_CONFIGURED -> WidgetDisplay(WidgetStatus.NOT_CONFIGURED)
            state.connection == WidgetConnection.CONNECTED && state.on == true -> WidgetDisplay(WidgetStatus.ON)
            state.connection == WidgetConnection.CONNECTED && state.on == false -> WidgetDisplay(WidgetStatus.OFF)
            else -> WidgetDisplay(WidgetStatus.UNKNOWN)
        }
    }
}
