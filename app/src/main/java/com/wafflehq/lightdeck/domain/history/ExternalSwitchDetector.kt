package com.wafflehq.lightdeck.domain.history

object ExternalSwitchDetector {
    private val APP_SOURCES = setOf(ChangeSource.APP, ChangeSource.WIDGET)

    fun switches(previous: Map<String, LightEvent>, changes: List<LightEvent>): List<LightEvent> =
        changes.filter { change ->
            val last = previous[change.lightId]
            last != null && last.isOn != change.isOn && change.source !in APP_SOURCES
        }
}
