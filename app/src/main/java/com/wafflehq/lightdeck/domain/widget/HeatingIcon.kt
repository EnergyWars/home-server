package com.wafflehq.lightdeck.domain.widget

import com.wafflehq.homeserver.shared.model.HeatingMode

enum class HeatingIconKind { HEATING, OFF, IDLE, LOCKED, ERROR }

data class HeatingIcon(
    val kind: HeatingIconKind,
    val stage: Int? = null,
    val targetCelsius: Double? = null,
    val sending: Boolean = false,
) {
    companion object {
        fun of(display: HeatingWidgetDisplay): HeatingIcon {
            if (!display.showsValues) {
                val broken = display.status != HeatingWidgetStatus.NOT_CONFIGURED && display.status != HeatingWidgetStatus.UNKNOWN
                return HeatingIcon(if (broken) HeatingIconKind.ERROR else HeatingIconKind.IDLE)
            }
            val stage = display.stage?.level.takeIf { display.mode == HeatingMode.STAGE }
            val target = display.targetCelsius.takeIf { display.mode == HeatingMode.TEMPERATURE }
            val current = display.currentCelsius
            val kind = when {
                display.status == HeatingWidgetStatus.LOCKED -> HeatingIconKind.LOCKED
                stage == 0 -> HeatingIconKind.OFF
                stage != null || display.boostActive -> HeatingIconKind.HEATING
                target != null && current != null && target > current -> HeatingIconKind.HEATING
                else -> HeatingIconKind.IDLE
            }
            return HeatingIcon(kind, stage, target, display.status == HeatingWidgetStatus.SENDING)
        }
    }
}
