package com.wafflehq.lightdeck.ui.history

import com.wafflehq.homeserver.shared.model.SensorHistoryReportDto
import com.wafflehq.homeserver.shared.model.HistoryResolution
import com.wafflehq.homeserver.shared.model.LightHistoryReportDto
import com.wafflehq.homeserver.shared.model.ValveHistoryReportDto
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.ui.components.ServerViewModel
import com.wafflehq.lightdeck.ui.statistics.StatisticsRange
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

data class HistoryWindow(val from: Long, val to: Long, val resolution: HistoryResolution, val detail: HistoryResolution = resolution)

object HistoryRanges {
    fun window(range: StatisticsRange, now: Long, zone: ZoneId): HistoryWindow = when (range) {
        StatisticsRange.DAY -> HistoryWindow(now - range.millis, now, HistoryResolution.HOUR, HistoryResolution.FIVE_MINUTES)
        StatisticsRange.WEEK -> HistoryWindow(daysBack(now, zone, WEEK_DAYS), now, HistoryResolution.DAY)
        StatisticsRange.MONTH -> HistoryWindow(daysBack(now, zone, MONTH_DAYS), now, HistoryResolution.DAY)
    }

    private fun daysBack(now: Long, zone: ZoneId, days: Long): Long =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate().minusDays(days - 1).atStartOfDay(zone).toInstant().toEpochMilli()

    private const val WEEK_DAYS = 7L
    private const val MONTH_DAYS = 30L
}

data class ServerHistoryState(
    val range: StatisticsRange = StatisticsRange.DAY,
    val lights: LightHistoryReportDto? = null,
    val valves: ValveHistoryReportDto? = null,
    val sensors: SensorHistoryReportDto? = null,
) {
    val loaded: Boolean get() = lights != null && valves != null
}

@HiltViewModel
class ServerHistoryViewModel @Inject constructor(private val api: HomeServerApi) : ServerViewModel() {

    private val state = MutableStateFlow(ServerHistoryState())
    val history: StateFlow<ServerHistoryState> = state.asStateFlow()
    private var loading: Job? = null

    init {
        reload()
    }

    fun selectRange(range: StatisticsRange) {
        if (range == state.value.range && state.value.loaded) return
        state.value = ServerHistoryState(range)
        reload()
    }

    fun reload() {
        loading?.cancel()
        val range = state.value.range
        val window = HistoryRanges.window(range, System.currentTimeMillis(), ZoneId.systemDefault())
        loading = launchCall {
            val lights = api.lightHistory(window.from, window.to, window.resolution)
            val valves = api.valveHistory(window.from, window.to, window.detail)
            state.value = ServerHistoryState(range, lights, valves)
            val sensors = api.sensorHistory(window.from, window.to, window.detail)
            state.value = ServerHistoryState(range, lights, valves, sensors)
        }
    }
}
