package com.wafflehq.homeserver.server

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

interface TimeSource {
    val zone: ZoneId

    fun now(): Instant

    fun localNow(): ZonedDateTime = now().atZone(zone)
}

class SystemTimeSource(override val zone: ZoneId = ZoneId.systemDefault()) : TimeSource {
    override fun now(): Instant = Instant.now()
}
