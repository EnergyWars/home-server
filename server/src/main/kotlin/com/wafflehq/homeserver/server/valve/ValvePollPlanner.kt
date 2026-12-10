package com.wafflehq.homeserver.server.valve

import com.wafflehq.homeserver.shared.model.ValveStatusDto

object ValvePollPlanner {
    const val WAKE_MS = 30_000L
    const val MAX_IDLE_MINUTES = 5L
    private const val MINUTE_MS = 60_000L
    private val steps = longArrayOf(MINUTE_MS, MINUTE_MS, 2 * MINUTE_MS, 3 * MINUTE_MS)

    fun idleMs(configuredMinutes: Int): Long = configuredMinutes.coerceIn(1, MAX_IDLE_MINUTES.toInt()) * MINUTE_MS

    fun nextMs(unchangedReads: Int, idleMs: Long): Long =
        minOf(steps.getOrElse(unchangedReads) { idleMs }, idleMs)

    fun activityKey(status: ValveStatusDto): List<Any?> =
        listOf(status.valvePercent, status.targetCelsius, status.mode, status.stage, status.boostActive, status.thermostatEnabled)
}
