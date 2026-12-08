package com.wafflehq.homeserver.shared.model

import kotlinx.serialization.Serializable

@Serializable
enum class SensorKind { CONTACT, CLIMATE }

@Serializable
enum class Brightness { DARK, TWILIGHT, BRIGHT }

@Serializable
data class SensorReadingDto(
    val contactOpen: Boolean? = null,
    val motion: Boolean? = null,
    val brightness: Brightness? = null,
    val temperature: Double? = null,
    val humidity: Int? = null,
    val lux: Double? = null,
    val batteryPercent: Int? = null,
    val batteryLow: Boolean? = null,
) {
    fun mergedWith(newer: SensorReadingDto): SensorReadingDto = SensorReadingDto(
        contactOpen = newer.contactOpen ?: contactOpen,
        motion = newer.motion ?: motion,
        brightness = newer.brightness ?: brightness,
        temperature = newer.temperature ?: temperature,
        humidity = newer.humidity ?: humidity,
        lux = newer.lux ?: lux,
        batteryPercent = newer.batteryPercent ?: batteryPercent,
        batteryLow = newer.batteryLow ?: batteryLow,
    )
}

@Serializable
data class SensorDto(
    val address: String,
    val name: String,
    val kind: SensorKind,
    val reading: SensorReadingDto = SensorReadingDto(),
    val rssi: Int? = null,
    val lastSeen: String? = null,
    val contactChangedAt: String? = null,
    val stale: Boolean = true,
)

@Serializable
data class SensorCandidateDto(
    val address: String,
    val kind: SensorKind,
    val name: String? = null,
    val rssi: Int? = null,
    val reading: SensorReadingDto = SensorReadingDto(),
)

@Serializable
data class AddSensorRequest(val address: String, val name: String, val kind: SensorKind)

@Serializable
data class RenameSensorRequest(val name: String)

@Serializable
data class ExternalSensorRequest(val sensorAddress: String? = null)

object SensorLimits {
    const val STALE_AFTER_MINUTES = 30L
    const val MAX_NAME_LENGTH = 60
}
