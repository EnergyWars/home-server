package com.wafflehq.lightdeck.data.widget

import com.wafflehq.lightdeck.data.history.HistorySync
import com.wafflehq.lightdeck.domain.group.GroupRole
import com.wafflehq.lightdeck.domain.widget.WidgetDisplay
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

class WidgetToggleController(
    private val service: WidgetToggleService,
    private val sync: HistorySync,
    private val store: WidgetStateStore,
    private val refresher: WidgetRefresher,
    private val scheduler: WidgetRefreshScheduler,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val inFlight = ConcurrentHashMap.newKeySet<GroupRole>()

    suspend fun onTap(role: GroupRole) {
        val now = clock()
        val display = WidgetDisplay.of(store.current(role), now)
        if (!display.clickable) return
        if (!inFlight.add(role)) return
        val result = try {
            if (display.tapOnlyFetches) {
                sync.refresh()
                return
            }
            service.toggle(role)
        } finally {
            inFlight.remove(role)
        }
        if (result is ToggleResult.Toggled) {
            scheduler.refreshIn(CONFIRM_DELAY_MILLIS)
        } else {
            coolDown(role)
        }
    }

    private suspend fun coolDown(role: GroupRole) {
        val until = clock() + COOLDOWN_MILLIS
        try {
            while (true) {
                val remaining = until - clock()
                if (remaining <= 0) break
                store.setCooldown(role, until, secondsLeft(remaining))
                refresher.refresh()
                delay((remaining - 1) % TICK_MILLIS + 1)
            }
        } finally {
            withContext(NonCancellable) {
                store.clearCooldown(role)
                refresher.refresh()
                scheduler.refreshIn(0)
            }
        }
    }

    private fun secondsLeft(remaining: Long): Int = ((remaining + TICK_MILLIS - 1) / TICK_MILLIS).toInt()

    companion object {
        const val COOLDOWN_MILLIS = 5_000L
        const val CONFIRM_DELAY_MILLIS = 3_000L
        private const val TICK_MILLIS = 1_000L
    }
}
