package com.wafflehq.homeserver.shared.model

import kotlinx.serialization.Serializable

@Serializable
enum class HistoryResolution { HOUR, DAY, FIVE_MINUTES, MINUTE }

@Serializable
data class LightHistoryDto(
    val lightId: String,
    val name: String,
    val onMillis: Long,
    val switchOns: Int,
    val bucketOnMillis: List<Long>,
)

@Serializable
data class LightHistoryReportDto(
    val from: Long,
    val to: Long,
    val resolution: HistoryResolution,
    val bucketStarts: List<Long>,
    val lights: List<LightHistoryDto>,
) {
    val totalOnMillis: Long get() = lights.sumOf { it.onMillis }

    fun bucketTotals(): List<Long> = bucketStarts.indices.map { index -> lights.sumOf { it.bucketOnMillis.getOrElse(index) { 0L } } }
}

@Serializable
data class ValveHistoryDto(
    val address: String,
    val name: String,
    val averagePercent: Double?,
    val maxPercent: Int?,
    val samples: Int,
    val bucketAveragePercent: List<Double?>,
)

@Serializable
data class ValveHistoryReportDto(
    val from: Long,
    val to: Long,
    val resolution: HistoryResolution,
    val bucketStarts: List<Long>,
    val valves: List<ValveHistoryDto>,
)

@Serializable
data class SensorHistoryDto(
    val address: String,
    val name: String,
    val kind: SensorKind,
    val bucketTemperature: List<Double?>,
    val bucketHumidity: List<Double?>,
    val bucketOpenMillis: List<Long>,
    val openings: Int,
)

@Serializable
data class SensorHistoryReportDto(
    val from: Long,
    val to: Long,
    val resolution: HistoryResolution,
    val bucketStarts: List<Long>,
    val sensors: List<SensorHistoryDto>,
)

object HistoryLimits {
    const val RETENTION_DAYS = 400
    const val MAX_BUCKETS = 1_000
    const val DAY_MILLIS = 24L * 60 * 60 * 1000
    const val HOUR_MILLIS = 60L * 60 * 1000
}
