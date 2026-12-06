package com.wafflehq.homeserver.server.testutil

import com.wafflehq.homeserver.server.TimeSource
import com.wafflehq.homeserver.server.persistence.Database
import com.wafflehq.homeserver.server.persistence.Migrations
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.TestScope

fun migratedDatabase(): Database = Database.inMemory(Dispatchers.Unconfined).also { Migrations.migrate(it) }

class MutableTime(var instant: Instant, override val zone: ZoneId = ZoneId.of("Europe/Berlin")) : TimeSource {
    override fun now(): Instant = instant

    fun advanceSeconds(seconds: Long) {
        instant = instant.plusSeconds(seconds)
    }
}

class VirtualTime(
    private val scope: TestScope,
    private val origin: Instant,
    override val zone: ZoneId = ZoneId.of("Europe/Berlin"),
) : TimeSource {
    override fun now(): Instant = origin.plusMillis(scope.testScheduler.currentTime)
}
