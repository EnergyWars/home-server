package com.wafflehq.lightdeck.ui.home

import com.wafflehq.lightdeck.domain.dashboard.DashboardCard
import com.wafflehq.lightdeck.domain.dashboard.DashboardItem
import com.wafflehq.lightdeck.domain.model.LightGroup
import com.wafflehq.lightdeck.ui.heating.HeatingUiState

data class DashboardClimate(val name: String?, val temperature: Double?, val humidity: Int?, val key: String = DashboardItem.THERMOSTAT_CLIMATE)

data class DashboardRoom(val group: LightGroup, val on: Boolean)

data class DashboardLights(val on: Boolean, val rooms: List<DashboardRoom>)

data class DashboardWindow(val name: String, val open: Boolean?, val key: String = "")

data class DashboardValve(val percent: Int?, val targetCelsius: Double?)

data class DashboardOption(val key: String, val name: String?)

data class DashboardState(
    val climates: List<DashboardClimate> = emptyList(),
    val windows: List<DashboardWindow> = emptyList(),
    val lights: DashboardLights? = null,
    val valve: DashboardValve? = null,
) {
    fun options(card: DashboardCard): List<DashboardOption> = when (card) {
        DashboardCard.CLIMATE -> climates.map { DashboardOption(it.key, it.name) }
        DashboardCard.WINDOWS -> windows.map { DashboardOption(it.key, it.name) }
        DashboardCard.LIGHTS -> lights?.let { current ->
            listOf(DashboardOption(DashboardItem.ALL_LIGHTS, null)) +
                current.rooms.map { DashboardOption(DashboardItem.room(it.group.id), it.group.name) }
        }.orEmpty()
        DashboardCard.VALVE -> emptyList()
    }

    companion object {
        fun of(home: HomeUiState, heating: HeatingUiState): DashboardState = DashboardState(
            climates = climates(heating),
            windows = heating.contactSensors.map { DashboardWindow(it.name, if (it.stale) null else it.reading.contactOpen, DashboardItem.window(it.address)) },
            lights = (home as? HomeUiState.Ready)?.let { ready ->
                DashboardLights(ready.anyOn, ready.groups.map { DashboardRoom(it.group, it.lightsOn > 0) })
            },
            valve = heating.device?.let { DashboardValve(heating.status?.valvePercent, heating.shownTarget) },
        )

        private fun climates(heating: HeatingUiState): List<DashboardClimate> {
            val sensors = heating.roomSensors
                .filter { !it.stale && (it.reading.temperature != null || it.reading.humidity != null) }
                .map { DashboardClimate(it.name, it.reading.temperature, it.reading.humidity, DashboardItem.climate(it.address)) }
            if (sensors.isNotEmpty()) return sensors
            val fallback = heating.effectiveCelsius ?: return emptyList()
            return listOf(DashboardClimate(null, fallback, null))
        }
    }
}
