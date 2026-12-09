package com.wafflehq.lightdeck.data.widget

import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.data.history.SnapshotObserver
import com.wafflehq.lightdeck.data.trv.ThermostatDirectory
import com.wafflehq.lightdeck.domain.group.orderedForDisplay
import com.wafflehq.lightdeck.domain.history.ChangeOrigin
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.widget.WidgetRoom

interface DashboardWidgetHost {
    suspend fun refresh()

    suspend fun anyPlaced(): Boolean
}

class DashboardSnapshotObserver(
    private val store: DashboardWidgetStore,
    private val host: DashboardWidgetHost,
) : SnapshotObserver {
    override suspend fun onSnapshot(snapshot: HomeSnapshot, origin: ChangeOrigin) {
        val rooms = snapshot.groups.orderedForDisplay().map { WidgetRoom(it.id, it.name, it.isOn) }
        if (store.recordLights(rooms, snapshot.anyOn)) host.refresh()
    }

    override suspend fun onNotConfigured() {
        if (store.clearLights()) host.refresh()
    }
}

class DashboardWidgetTask(
    private val api: HomeServerApi,
    private val directory: ThermostatDirectory,
    private val heating: HeatingWidgetStore,
    private val store: DashboardWidgetStore,
    private val host: DashboardWidgetHost,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun refresh() {
        if (!host.anyPlaced()) return
        val climate = climateSensor()
        val valve = valvePercent()
        store.recordReadings(climate.value.orEmpty(), valve.value, clock(), keepClimate = !climate.known, keepValve = !valve.known)
        host.refresh()
    }

    private class Reading<T>(val value: T?, val known: Boolean)

    private suspend fun climateSensor(): Reading<List<SensorDto>> = try {
        Reading(api.sensors().filter { it.kind == SensorKind.CLIMATE && !it.stale }, known = true)
    } catch (_: ServerException) {
        Reading(null, known = false)
    }

    private suspend fun valvePercent(): Reading<Int> {
        val refreshed = directory.refresh()
        directory.selectedNow()?.serverValve?.status?.valvePercent?.let { return Reading(it, known = true) }
        val local = heating.current()
        val percent = local.valvePercent.takeIf { local.failure == null }
        return Reading(percent, known = percent != null || refreshed)
    }
}
