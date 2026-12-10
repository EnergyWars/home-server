package com.wafflehq.homeserver.server.history

import com.wafflehq.homeserver.server.persistence.LightLevelRecord
import com.wafflehq.homeserver.server.persistence.SensorSampleRecord
import com.wafflehq.homeserver.server.persistence.ValveSampleRecord
import com.wafflehq.homeserver.shared.model.HistoryLimits
import com.wafflehq.homeserver.shared.model.HistoryResolution
import com.wafflehq.homeserver.shared.model.LightHistoryDto
import com.wafflehq.homeserver.shared.model.SensorHistoryDto
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.homeserver.shared.model.ValveHistoryDto
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

data class HistoryWindow(val from: Long, val to: Long, val bucketStarts: List<Long>, val now: Long = to) {

    val end: Long get() = minOf(to, now)

    fun bucketEnd(index: Int): Long = bucketStarts.getOrNull(index + 1) ?: to

    fun firstBucketAt(time: Long): Int {
        val position = bucketStarts.binarySearch(time)
        return if (position >= 0) position else (-position - 2).coerceAtLeast(0)
    }

    fun forEachSlice(start: Long, end: Long, action: (Int, Long) -> Unit) {
        val clippedStart = maxOf(start, from)
        val clippedEnd = minOf(end, this.end)
        if (clippedEnd <= clippedStart) return
        var index = firstBucketAt(clippedStart)
        while (index < bucketStarts.size && bucketStarts[index] < clippedEnd) {
            val sliceStart = maxOf(clippedStart, bucketStarts[index])
            val sliceEnd = minOf(clippedEnd, bucketEnd(index))
            if (sliceEnd > sliceStart) action(index, sliceEnd - sliceStart)
            index++
        }
    }

    companion object {
        fun of(from: Long, to: Long, resolution: HistoryResolution, zone: ZoneId, now: Long = to): HistoryWindow {
            require(to > from) { "to must be after from" }
            val starts = ArrayList<Long>()
            var cursor = truncate(Instant.ofEpochMilli(from).atZone(zone), resolution)
            while (cursor.toInstant().toEpochMilli() < to) {
                require(starts.size < HistoryLimits.MAX_BUCKETS) { "too many buckets" }
                starts += cursor.toInstant().toEpochMilli()
                cursor = when (resolution) {
                    HistoryResolution.HOUR -> cursor.plusHours(1)
                    HistoryResolution.DAY -> cursor.toLocalDate().plusDays(1).atStartOfDay(zone)
                    HistoryResolution.FIVE_MINUTES -> cursor.plusMinutes(FIVE_MINUTES)
                    HistoryResolution.MINUTE -> cursor.plusMinutes(1)
                }
            }
            return HistoryWindow(from, to, starts, now)
        }

        private fun truncate(time: ZonedDateTime, resolution: HistoryResolution): ZonedDateTime = when (resolution) {
            HistoryResolution.HOUR -> time.truncatedTo(ChronoUnit.HOURS)
            HistoryResolution.DAY -> time.toLocalDate().atStartOfDay(time.zone)
            HistoryResolution.FIVE_MINUTES -> time.truncatedTo(ChronoUnit.MINUTES).let { it.minusMinutes((it.minute % FIVE_MINUTES.toInt()).toLong()) }
            HistoryResolution.MINUTE -> time.truncatedTo(ChronoUnit.MINUTES)
        }

        private const val FIVE_MINUTES = 5L
    }
}

object HistoryCalculator {

    fun lights(records: List<LightLevelRecord>, window: HistoryWindow, names: Map<String, String> = emptyMap()): List<LightHistoryDto> =
        records.groupBy { it.lightId }.map { (lightId, list) ->
            val sorted = list.sortedBy { it.timestamp }
            val buckets = LongArray(window.bucketStarts.size)
            var onMillis = 0L
            var switchOns = 0
            sorted.forEachIndexed { index, record ->
                val previous = sorted.getOrNull(index - 1)
                if (record.timestamp >= window.from && record.level > 0 && previous != null && previous.level == 0) switchOns++
                if (record.level <= 0) return@forEachIndexed
                val end = sorted.getOrNull(index + 1)?.timestamp ?: window.end
                window.forEachSlice(record.timestamp, end) { bucket, millis ->
                    buckets[bucket] += millis
                    onMillis += millis
                }
            }
            LightHistoryDto(lightId, names[lightId] ?: sorted.last().name, onMillis, switchOns, buckets.toList())
        }.sortedWith(compareByDescending<LightHistoryDto> { it.onMillis }.thenBy { it.name.lowercase() })

    fun valves(
        records: List<ValveSampleRecord>,
        window: HistoryWindow,
        holdMillis: Long,
        names: Map<String, String> = emptyMap(),
    ): List<ValveHistoryDto> =
        records.groupBy { it.address }.map { (address, list) ->
            val sorted = list.sortedBy { it.timestamp }
            val weighted = DoubleArray(window.bucketStarts.size)
            val covered = LongArray(window.bucketStarts.size)
            var maxPercent: Int? = null
            var samples = 0
            sorted.forEachIndexed { index, record ->
                if (record.timestamp >= window.from) samples++
                val position = record.position ?: return@forEachIndexed
                val next = sorted.getOrNull(index + 1)?.timestamp ?: Long.MAX_VALUE
                var contributed = false
                window.forEachSlice(record.timestamp, minOf(next, record.timestamp + holdMillis)) { bucket, millis ->
                    weighted[bucket] += position.toDouble() * millis
                    covered[bucket] += millis
                    contributed = true
                }
                if (contributed) maxPercent = maxOf(maxPercent ?: position, position)
            }
            val totalCovered = covered.sum()
            ValveHistoryDto(
                address = address,
                name = names[address] ?: sorted.last().name,
                averagePercent = if (totalCovered == 0L) null else round(weighted.sum() / totalCovered),
                maxPercent = maxPercent,
                samples = samples,
                bucketAveragePercent = weighted.indices.map { if (covered[it] == 0L) null else round(weighted[it] / covered[it]) },
            )
        }.sortedBy { it.name.lowercase() }

    fun sensors(
        records: List<SensorSampleRecord>,
        window: HistoryWindow,
        holdMillis: Long,
        sensors: Map<String, Pair<String, SensorKind>>,
    ): List<SensorHistoryDto> =
        records.groupBy { it.address }.mapNotNull { (address, list) ->
            val (name, kind) = sensors[address] ?: return@mapNotNull null
            val sorted = list.sortedBy { it.timestamp }
            val temperature = Series(window.bucketStarts.size)
            val humidity = Series(window.bucketStarts.size)
            val open = LongArray(window.bucketStarts.size)
            var openings = 0
            sorted.forEachIndexed { index, record ->
                val next = sorted.getOrNull(index + 1)?.timestamp
                if (record.contactOpen == true) {
                    val previous = sorted.getOrNull(index - 1)
                    if (record.timestamp >= window.from && previous?.contactOpen == false) openings++
                    val closed = minOf(next ?: window.end, record.timestamp + holdMillis)
                    window.forEachSlice(record.timestamp, closed) { bucket, millis -> open[bucket] += millis }
                }
                val held = minOf(next ?: Long.MAX_VALUE, record.timestamp + holdMillis)
                window.forEachSlice(record.timestamp, held) { bucket, millis ->
                    record.temperature?.let { temperature.add(bucket, it, millis) }
                    record.humidity?.let { humidity.add(bucket, it.toDouble(), millis) }
                }
            }
            SensorHistoryDto(address, name, kind, temperature.averages(), humidity.averages(), open.toList(), openings)
        }.sortedBy { it.name.lowercase() }

    private class Series(size: Int) {
        private val weighted = DoubleArray(size)
        private val covered = LongArray(size)

        fun add(bucket: Int, value: Double, millis: Long) {
            weighted[bucket] += value * millis
            covered[bucket] += millis
        }

        fun averages(): List<Double?> = weighted.indices.map { if (covered[it] == 0L) null else round(weighted[it] / covered[it]) }
    }

    private fun round(value: Double): Double = Math.round(value * 10.0) / 10.0
}
