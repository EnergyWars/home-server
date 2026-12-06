package com.wafflehq.lightdeck.data.history

import com.wafflehq.lightdeck.data.db.LightEventDao
import com.wafflehq.lightdeck.data.db.LightEventEntity
import com.wafflehq.lightdeck.domain.history.ChangeOrigin
import com.wafflehq.lightdeck.domain.history.ChangeSource
import com.wafflehq.lightdeck.domain.history.ExternalSwitchDetector
import com.wafflehq.lightdeck.domain.history.LightEvent
import com.wafflehq.lightdeck.domain.history.LightEventDetector
import com.wafflehq.lightdeck.domain.history.Statistics
import com.wafflehq.lightdeck.domain.history.StatisticsCalculator
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId

class LightHistoryRepository(
    private val dao: LightEventDao,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val notifier: LightSwitchNotifier = LightSwitchNotifier.None,
) : SnapshotObserver {

    private val mutex = Mutex()

    @Volatile
    private var lastObservedAt: Long? = null

    override suspend fun onSnapshot(snapshot: HomeSnapshot, origin: ChangeOrigin) {
        mutex.withLock {
            val now = clock()
            val previous = dao.latestPerLight().associate { it.lightId to it.toDomain() }
            val changes = LightEventDetector.changes(previous, snapshot, now, lastObservedAt, origin)
            if (changes.isNotEmpty()) dao.insertAll(changes.map { it.toEntity() })
            lastObservedAt = now
            notifier.notify(ExternalSwitchDetector.switches(previous, changes))
        }
    }

    fun observe(from: Long, to: Long = clock()): Flow<Statistics> =
        dao.observeBetween(from, Long.MAX_VALUE).map { inRange ->
            val baseline = dao.latestBefore(from).map { it.toDomain() }
            StatisticsCalculator.calculate(baseline + inRange.map { it.toDomain() }, from, to, zone())
        }

    suspend fun purgeOlderThan(before: Long) = dao.deleteOlderThan(before)

    private fun LightEventEntity.toDomain() = LightEvent(lightId, lightName, timestamp, level, runCatching { ChangeSource.valueOf(source) }.getOrDefault(ChangeSource.UNKNOWN))

    private fun LightEvent.toEntity() = LightEventEntity(lightId = lightId, lightName = lightName, timestamp = timestamp, level = level, source = source.name)
}
