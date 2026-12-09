package com.wafflehq.homeserver.core.valve

import java.time.Instant
import java.time.ZoneId

data class ClockTime(val unixSeconds: Long, val offsetSeconds: Int) {
    companion object {
        fun of(instant: Instant, zone: ZoneId): ClockTime =
            ClockTime(instant.epochSecond, zone.rules.getOffset(instant).totalSeconds)

        fun system(): ClockTime = of(Instant.now(), ZoneId.systemDefault())
    }
}
