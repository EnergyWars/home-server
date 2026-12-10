package com.wafflehq.homeserver.server.history

import com.wafflehq.homeserver.server.TimeSource
import com.wafflehq.homeserver.server.persistence.LightHistoryRepository
import com.wafflehq.homeserver.server.persistence.LightLevelRecord
import com.wafflehq.homeserver.server.persistence.SensorHistoryRepository
import com.wafflehq.homeserver.server.persistence.SensorRepository
import com.wafflehq.homeserver.server.persistence.SensorSampleRecord
import com.wafflehq.homeserver.shared.model.SensorHistoryReportDto
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.server.persistence.ValveHistoryRepository
import com.wafflehq.homeserver.server.persistence.ValveRepository
import com.wafflehq.homeserver.server.persistence.ValveSampleRecord
import com.wafflehq.homeserver.shared.model.HistoryLimits
import com.wafflehq.homeserver.shared.model.HistoryResolution
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightDto
import com.wafflehq.homeserver.shared.model.LightHistoryReportDto
import com.wafflehq.homeserver.shared.model.ValveHistoryReportDto
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.Instant
import kotlin.math.roundToInt

fun interface SensorSampleSink {
    suspend fun record(sample: SensorSampleRecord)

    companion object {
        val None = SensorSampleSink { }
    }
}

fun interface ValveSampleSink {
    suspend fun record(address: String, name: String, status: ValveStatusDto, at: Instant)

    companion object {
        val None = ValveSampleSink { _, _, _, _ -> }
    }
}

data class HistoryQuery(val from: Long, val to: Long, val resolution: HistoryResolution) {
    companion object {
        fun parse(from: String?, to: String?, resolution: String?, now: Long): HistoryQuery {
            val parsedResolution = resolution?.let { value ->
                HistoryResolution.entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
                    ?: throw IllegalArgumentException("unknown resolution")
            } ?: HistoryResolution.HOUR
            val end = to?.let { it.toLongOrNull() ?: throw IllegalArgumentException("invalid to") } ?: now
            val defaultSpan = when (parsedResolution) {
                HistoryResolution.HOUR, HistoryResolution.FIVE_MINUTES -> HistoryLimits.DAY_MILLIS
                HistoryResolution.MINUTE -> SIX_HOURS_MILLIS
                HistoryResolution.DAY -> WEEK_MILLIS
            }
            val start = from?.let { it.toLongOrNull() ?: throw IllegalArgumentException("invalid from") } ?: (end - defaultSpan)
            require(start < end) { "from must be before to" }
            require(end - start <= MAX_SPAN_MILLIS) { "range too long" }
            return HistoryQuery(start, end, parsedResolution)
        }

        private const val SIX_HOURS_MILLIS = 6 * HistoryLimits.HOUR_MILLIS
        private const val WEEK_MILLIS = 7 * HistoryLimits.DAY_MILLIS
        private const val MAX_SPAN_MILLIS = HistoryLimits.RETENTION_DAYS * HistoryLimits.DAY_MILLIS
    }
}

class HistoryService(
    private val lights: LightHistoryRepository,
    private val valves: ValveHistoryRepository,
    private val valveDirectory: ValveRepository,
    private val settings: SettingsRepository,
    private val time: TimeSource,
    private val sensors: SensorHistoryRepository,
    private val sensorDirectory: SensorRepository,
) : ValveSampleSink, SensorSampleSink {
    private val log = LoggerFactory.getLogger(HistoryService::class.java)
    private val lock = Mutex()
    private var lastRecords: MutableMap<String, LightLevelRecord>? = null
    private val valveLock = Mutex()
    private var lastValves: MutableMap<String, ValveSampleRecord>? = null

    @Volatile
    private var lightNames: Map<String, String> = emptyMap()

    fun start(scope: CoroutineScope, snapshots: Flow<HomeSnapshotDto>) {
        scope.launch {
            logged("Closing the light history gap") { closeLightGap() }
            launch {
                while (isActive) {
                    logged("Recording the history heartbeat") { heartbeat() }
                    delay(HEARTBEAT_INTERVAL_MS)
                }
            }
            snapshots.collect { snapshot ->
                logged("Recording light history") { recordLights(snapshot, time.now()) }
            }
        }
        scope.launch {
            while (isActive) {
                runCatching { prune() }.onFailure {
                    if (it is CancellationException) throw it
                    log.warn("Pruning history failed: {}", it.message)
                }
                delay(PRUNE_INTERVAL_MS)
            }
        }
    }

    private suspend fun logged(action: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            log.warn("{} failed: {}", action, error.message)
        }
    }

    suspend fun heartbeat() {
        settings.put(ALIVE_KEY, time.now().toEpochMilli().toString())
    }

    suspend fun closeLightGap() {
        val alive = settings.get(ALIVE_KEY)?.toLongOrNull() ?: return
        lock.withLock {
            val known = lights.latestPerLight().associateByTo(HashMap()) { it.lightId }
            val gaps = known.values
                .filter { it.level > 0 }
                .map { it.copy(timestamp = maxOf(alive, it.timestamp + 1), level = UNKNOWN_LEVEL) }
            lights.appendAll(gaps)
            gaps.forEach { known[it.lightId] = it }
            lastRecords = known
        }
    }

    suspend fun recordLights(snapshot: HomeSnapshotDto, at: Instant): Int {
        if (snapshot.lights.isEmpty()) return 0
        return lock.withLock {
            lightNames = snapshot.lights.associate { it.id to it.name }
            val known = lastRecords ?: lights.latestPerLight().associateByTo(HashMap()) { it.lightId }.also { lastRecords = it }
            val timestamp = at.toEpochMilli()
            val present = snapshot.lights.map { LightLevelRecord(it.id, it.name, timestamp, levelOf(it)) }
            val presentIds = present.map { it.lightId }.toSet()
            val removed = known.values.filter { it.lightId !in presentIds && it.level > 0 }.map { it.copy(timestamp = timestamp, level = 0) }
            val changes = present.filter { known[it.lightId]?.level != it.level } + removed
            lights.appendAll(changes)
            changes.forEach { known[it.lightId] = it }
            changes.size
        }
    }

    override suspend fun record(address: String, name: String, status: ValveStatusDto, at: Instant) {
        try {
            val record = ValveSampleRecord(address, name, at.toEpochMilli(), status.valvePercent, status.currentCelsius, status.targetCelsius)
            val write = valveLock.withLock {
                val known = lastValves ?: valves.latestPerValve(Long.MAX_VALUE).associateByTo(HashMap()) { it.address }.also { lastValves = it }
                val previous = known[address]
                val due = previous == null || previous.position != record.position || previous.targetCelsius != record.targetCelsius ||
                    record.timestamp - previous.timestamp >= TEMPERATURE_LOG_MS
                if (due) known[address] = record
                due
            }
            if (write) valves.append(record)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            log.warn("Recording valve history failed: {}", error.message)
        }
    }

    suspend fun lightReport(query: HistoryQuery): LightHistoryReportDto {
        val window = window(query)
        val records = lights.latestPerLight(window.from) + lights.between(window.from, window.to)
        return LightHistoryReportDto(
            from = window.from,
            to = window.to,
            resolution = query.resolution,
            bucketStarts = window.bucketStarts,
            lights = HistoryCalculator.lights(records, window, lightNames),
        )
    }

    suspend fun valveReport(query: HistoryQuery): ValveHistoryReportDto {
        val window = window(query)
        val records = valves.latestPerValve(window.from) + valves.between(window.from, window.to)
        val names = valveDirectory.all().associate { it.address to it.name }
        return ValveHistoryReportDto(
            from = window.from,
            to = window.to,
            resolution = query.resolution,
            bucketStarts = window.bucketStarts,
            valves = HistoryCalculator.valves(records, window, holdMillis(), names),
        )
    }

    override suspend fun record(sample: SensorSampleRecord) {
        try {
            sensors.append(sample)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            log.warn("Recording sensor history failed: {}", error.message)
        }
    }

    suspend fun sensorReport(query: HistoryQuery): SensorHistoryReportDto {
        val window = window(query)
        val records = sensors.latestPerSensor(window.from) + sensors.between(window.from, window.to)
        val known = sensorDirectory.all().associate { it.address to (it.name to it.kind) }
        return SensorHistoryReportDto(
            from = window.from,
            to = window.to,
            resolution = query.resolution,
            bucketStarts = window.bucketStarts,
            sensors = HistoryCalculator.sensors(records, window, SENSOR_HOLD_MILLIS, known),
        )
    }

    suspend fun prune(): Int {
        val cutoff = time.now().minus(Duration.ofDays(HistoryLimits.RETENTION_DAYS.toLong()))
        return lights.pruneBefore(cutoff) + valves.pruneBefore(cutoff) + sensors.pruneBefore(cutoff)
    }

    private fun window(query: HistoryQuery): HistoryWindow =
        HistoryWindow.of(query.from, query.to, query.resolution, time.zone, time.now().toEpochMilli())

    private suspend fun holdMillis(): Long =
        maxOf(settings.serverSettings().valvePollMinutes * 2L, MIN_HOLD_MINUTES) * MINUTE_MS

    companion object {
        private const val PRUNE_INTERVAL_MS = 6 * 60 * 60 * 1000L
        private const val HEARTBEAT_INTERVAL_MS = 5 * 60_000L
        private const val ALIVE_KEY = "history.aliveAt"
        const val UNKNOWN_LEVEL = -1
        private const val TEMPERATURE_LOG_MS = 5 * 60_000L - 30_000L
        private const val MIN_HOLD_MINUTES = 30L
        private const val MINUTE_MS = 60_000L
        private const val MAX_LEVEL = 100
        private const val SENSOR_HOLD_MILLIS = 60 * MINUTE_MS

        fun levelOf(light: LightDto): Int = when {
            !light.on || light.reachable == false -> 0
            else -> light.brightness?.roundToInt()?.coerceIn(1, MAX_LEVEL) ?: MAX_LEVEL
        }
    }
}
