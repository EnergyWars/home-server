package com.wafflehq.lightdeck.domain.model

data class MotionSensor(
    val id: String,
    val deviceId: String,
    val name: String,
    val enabled: Boolean,
    val motionDetected: Boolean?,
)

data class TemperatureReading(
    val id: String,
    val deviceId: String,
    val name: String,
    val celsius: Double?,
)

data class LightLevelReading(
    val id: String,
    val deviceId: String,
    val name: String,
    val lux: Int?,
)

data class DeviceBattery(
    val deviceId: String,
    val name: String,
    val percent: Int,
    val low: Boolean,
)
