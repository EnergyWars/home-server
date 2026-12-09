package com.wafflehq.lightdeck.data.widget

import com.wafflehq.lightdeck.data.history.HistorySync

interface WidgetRefreshScheduler {
    fun ensureRunning()

    fun refreshIn(delayMillis: Long)

    fun scheduleNext()

    companion object {
        const val INTERVAL_MILLIS = 60_000L
    }
}

fun interface WidgetPresence {
    suspend fun anyPlaced(): Boolean
}

class WidgetRefreshTask(
    private val presence: WidgetPresence,
    private val sync: HistorySync,
    private val store: WidgetStateStore,
    private val refresher: WidgetRefresher,
    private val scheduler: WidgetRefreshScheduler,
    private val clock: () -> Long = System::currentTimeMillis,
    private val readings: suspend () -> Unit = {},
) {
    suspend fun run() {
        if (!presence.anyPlaced()) return
        if (store.clearExpiredCooldowns(clock())) refresher.refresh()
        sync.refresh()
        readings()
        scheduler.scheduleNext()
    }
}
