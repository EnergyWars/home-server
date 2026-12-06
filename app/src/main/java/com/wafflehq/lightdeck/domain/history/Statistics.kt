package com.wafflehq.lightdeck.domain.history

import java.time.Instant
import java.time.ZoneId

data class LevelSegment(val start: Long, val end: Long, val level: Int) {
    val duration: Long get() = end - start
}

enum class LevelBucket(val range: IntRange) {
    OFF(0..0),
    DIM(1..25),
    SOFT(26..50),
    BRIGHT(51..75),
    FULL(76..100);

    companion object {
        fun of(level: Int): LevelBucket = entries.first { level in it.range }
    }
}

data class LightSession(
    val start: Long,
    val end: Long?,
    val durationMillis: Long,
    val turnedOnBy: ChangeSource,
    val turnedOffBy: ChangeSource?,
) {
    val isOngoing: Boolean get() = end == null
}

data class LightStatistics(
    val lightId: String,
    val name: String,
    val segments: List<LevelSegment>,
    val onMillis: Long,
    val trackedMillis: Long,
    val averageLevel: Float?,
    val switchOnBySource: Map<ChangeSource, Int>,
    val bucketMillis: Map<LevelBucket, Long>,
    val sessions: List<LightSession> = emptyList(),
) {
    val switchOnCount: Int get() = switchOnBySource.values.sum()
    val offMillis: Long get() = trackedMillis - onMillis
    val onShare: Float get() = if (trackedMillis == 0L) 0f else onMillis.toFloat() / trackedMillis
}

data class DayUsage(val dayStart: Long, val onMillis: Long)

data class Statistics(
    val from: Long,
    val to: Long,
    val lights: List<LightStatistics>,
    val daily: List<DayUsage>,
    val hourlyOnMillis: List<Long>,
    val recentChanges: List<LightEvent>,
) {
    val totalOnMillis: Long get() = lights.sumOf { it.onMillis }
    val isEmpty: Boolean get() = lights.isEmpty()
    val switchOnBySource: Map<ChangeSource, Int>
        get() = lights.flatMap { it.switchOnBySource.entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.sum() }
}

object StatisticsCalculator {

    fun calculate(events: List<LightEvent>, from: Long, to: Long, zone: ZoneId): Statistics {
        val perLight = events.groupBy { it.lightId }.mapNotNull { (_, list) ->
            lightStatistics(list.sortedBy { it.timestamp }, from, to)
        }.sortedBy { it.name.lowercase() }
        val daily = days(from, to, zone).map { (dayStart, dayEnd) ->
            DayUsage(dayStart, perLight.sumOf { light -> overlapOn(light.segments, dayStart, dayEnd) })
        }
        val hourly = LongArray(HOURS_PER_DAY)
        perLight.forEach { light ->
            light.segments.filter { it.level > 0 }.forEach { segment ->
                forEachHourSlice(segment.start, segment.end, zone) { hour, millis -> hourly[hour] += millis }
            }
        }
        val recent = events.filter { it.timestamp in from until to }.sortedByDescending { it.timestamp }.take(RECENT_LIMIT)
        return Statistics(from, to, perLight, daily, hourly.toList(), recent)
    }

    private fun lightStatistics(events: List<LightEvent>, from: Long, to: Long): LightStatistics? {
        val relevant = events.filter { it.timestamp < to }
        if (relevant.isEmpty()) return null
        val segments = ArrayList<LevelSegment>()
        relevant.forEachIndexed { index, event ->
            val start = maxOf(event.timestamp, from)
            val end = minOf(relevant.getOrNull(index + 1)?.timestamp ?: to, to)
            if (end > start) segments += LevelSegment(start, end, event.level)
        }
        val onSegments = segments.filter { it.level > 0 }
        val onMillis = onSegments.sumOf { it.duration }
        val buckets = LevelBucket.entries.associateWith { bucket ->
            segments.filter { LevelBucket.of(it.level) == bucket }.sumOf { it.duration }
        }
        val switchOns = relevant.filterIndexed { index, event ->
            event.timestamp >= from && event.isOn && (index == 0 || !relevant[index - 1].isOn)
        }.groupingBy { it.source }.eachCount()
        return LightStatistics(
            lightId = relevant.last().lightId,
            name = relevant.last().lightName,
            segments = segments,
            onMillis = onMillis,
            trackedMillis = segments.sumOf { it.duration },
            averageLevel = if (onMillis == 0L) null else onSegments.sumOf { it.level * it.duration }.toFloat() / onMillis,
            switchOnBySource = switchOns,
            bucketMillis = buckets,
            sessions = sessions(relevant, from, to),
        )
    }

    private fun sessions(events: List<LightEvent>, from: Long, to: Long): List<LightSession> {
        val result = ArrayList<LightSession>()
        var openIndex = -1
        events.forEachIndexed { index, event ->
            if (event.isOn && openIndex < 0) {
                openIndex = index
            } else if (!event.isOn && openIndex >= 0) {
                if (event.timestamp > from) result += session(events[openIndex], event, to)
                openIndex = -1
            }
        }
        if (openIndex >= 0) result += session(events[openIndex], null, to)
        return result.sortedByDescending { it.start }
    }

    private fun session(on: LightEvent, off: LightEvent?, to: Long) = LightSession(
        start = on.timestamp,
        end = off?.timestamp,
        durationMillis = (off?.timestamp ?: to) - on.timestamp,
        turnedOnBy = on.source,
        turnedOffBy = off?.source,
    )

    private fun overlapOn(segments: List<LevelSegment>, start: Long, end: Long): Long =
        segments.filter { it.level > 0 }.sumOf { (minOf(it.end, end) - maxOf(it.start, start)).coerceAtLeast(0) }

    private fun days(from: Long, to: Long, zone: ZoneId): List<Pair<Long, Long>> {
        val result = ArrayList<Pair<Long, Long>>()
        var day = Instant.ofEpochMilli(from).atZone(zone).toLocalDate()
        while (true) {
            val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
            if (start >= to) break
            val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            result += start to end
            day = day.plusDays(1)
        }
        return result
    }

    private fun forEachHourSlice(start: Long, end: Long, zone: ZoneId, action: (Int, Long) -> Unit) {
        var cursor = start
        while (cursor < end) {
            val moment = Instant.ofEpochMilli(cursor).atZone(zone)
            val next = moment.truncatedTo(java.time.temporal.ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
            val sliceEnd = minOf(next, end)
            action(moment.hour, sliceEnd - cursor)
            cursor = sliceEnd
        }
    }

    private const val HOURS_PER_DAY = 24
    const val RECENT_LIMIT = 40
}
