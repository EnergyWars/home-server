package com.wafflehq.homeserver.shared.alexa

import kotlinx.serialization.Serializable

@Serializable
enum class AlexaCommand { ON, OFF, BRIGHTNESS }

@Serializable
enum class AlexaActionType {
    LIGHT_ON,
    LIGHT_OFF,
    LIGHT_BRIGHTNESS,
    GROUP_ON,
    GROUP_OFF,
    GROUP_BRIGHTNESS,
    SCENE_RECALL,
    VALVE_TARGET,
    VALVE_MIN_OPENING,
}

@Serializable
data class AlexaActionDto(
    val type: AlexaActionType,
    val targetId: String,
    val value: Double? = null,
)

@Serializable
data class AlexaDeviceDto(
    val id: Int = 0,
    val name: String,
    val onActions: List<AlexaActionDto> = emptyList(),
    val offActions: List<AlexaActionDto> = emptyList(),
    val brightnessActions: List<AlexaActionDto> = emptyList(),
) {
    fun actions(command: AlexaCommand): List<AlexaActionDto> = when (command) {
        AlexaCommand.ON -> onActions
        AlexaCommand.OFF -> offActions
        AlexaCommand.BRIGHTNESS -> brightnessActions
    }

    val allActions: List<AlexaActionDto> get() = onActions + offActions + brightnessActions

    val dimmable: Boolean get() = brightnessActions.isNotEmpty()
}

@Serializable
data class AlexaConfigDto(
    val enabled: Boolean = false,
    val bridgeName: String = AlexaLimits.DEFAULT_BRIDGE_NAME,
    val devices: List<AlexaDeviceDto> = emptyList(),
)

@Serializable
data class AlexaStateDto(
    val config: AlexaConfigDto,
    val listening: Boolean,
    val port: Int,
    val bridgeId: String,
)

object AlexaLimits {
    const val DEFAULT_BRIDGE_NAME = "Home Server"
    const val MAX_NAME_LENGTH = 32
    const val MAX_DEVICES = 50
    const val MAX_ACTIONS_PER_COMMAND = 8
    const val DEFAULT_ON_CELSIUS = 23.0
    const val DEFAULT_OFF_CELSIUS = 4.0
    const val MAX_BRIGHTNESS = 254
    const val MIN_BRIGHTNESS = 1

    fun percentOf(brightness: Int): Double =
        brightness.coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS) * 100.0 / MAX_BRIGHTNESS

    fun brightnessOf(percent: Double): Int =
        Math.round(percent.coerceIn(0.0, 100.0) * MAX_BRIGHTNESS / 100.0).toInt().coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS)
}
