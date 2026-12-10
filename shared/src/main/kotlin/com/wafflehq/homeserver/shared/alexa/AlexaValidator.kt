package com.wafflehq.homeserver.shared.alexa

import com.wafflehq.homeserver.shared.model.ValveLimits

object AlexaValidator {
    private val fixedActions = setOf(
        AlexaActionType.LIGHT_ON,
        AlexaActionType.LIGHT_OFF,
        AlexaActionType.GROUP_ON,
        AlexaActionType.GROUP_OFF,
        AlexaActionType.SCENE_RECALL,
        AlexaActionType.VALVE_TARGET,
        AlexaActionType.VALVE_MIN_OPENING,
    )
    private val brightnessActions = setOf(
        AlexaActionType.LIGHT_BRIGHTNESS,
        AlexaActionType.GROUP_BRIGHTNESS,
        AlexaActionType.VALVE_MIN_OPENING,
    )

    private val colorActions = setOf(AlexaActionType.LIGHT_COLOR, AlexaActionType.GROUP_COLOR)
    private val colorTemperatureActions = setOf(
        AlexaActionType.LIGHT_COLOR_TEMPERATURE,
        AlexaActionType.GROUP_COLOR_TEMPERATURE,
    )

    fun allowedTypes(command: AlexaCommand): Set<AlexaActionType> = when (command) {
        AlexaCommand.ON, AlexaCommand.OFF -> fixedActions
        AlexaCommand.BRIGHTNESS -> brightnessActions
        AlexaCommand.COLOR -> colorActions
        AlexaCommand.COLOR_TEMPERATURE -> colorTemperatureActions
    }

    fun validate(config: AlexaConfigDto): List<String> = buildList {
        val bridgeName = config.bridgeName.trim()
        if (bridgeName.isEmpty() || bridgeName.length > AlexaLimits.MAX_NAME_LENGTH) add("bridgeName invalid")
        if (config.devices.size > AlexaLimits.MAX_DEVICES) add("too many devices")
        val names = HashSet<String>()
        val ids = HashSet<Int>()
        config.devices.forEachIndexed { index, device ->
            val label = "devices[$index]"
            val name = device.name.trim()
            if (name.isEmpty() || name.length > AlexaLimits.MAX_NAME_LENGTH) add("$label.name invalid")
            if (!names.add(name.lowercase())) add("$label.name duplicate")
            if (device.id < 0) add("$label.id invalid")
            if (device.id > 0 && !ids.add(device.id)) add("$label.id duplicate")
            if (device.allActions.isEmpty()) add("$label has no actions")
            AlexaCommand.entries.forEach { command ->
                val actions = device.actions(command)
                if (actions.size > AlexaLimits.MAX_ACTIONS_PER_COMMAND) add("$label.$command has too many actions")
                actions.forEachIndexed { actionIndex, action ->
                    addAll(validateAction(command, action).map { "$label.$command[$actionIndex] $it" })
                }
            }
        }
    }

    fun validateAction(command: AlexaCommand, action: AlexaActionDto): List<String> = buildList {
        if (action.type !in allowedTypes(command)) add("type not allowed")
        if (action.targetId.isBlank() || action.targetId.length > MAX_TARGET_LENGTH) add("targetId invalid")
        val value = action.value
        when (action.type) {
            AlexaActionType.VALVE_TARGET ->
                if (value == null || value.isNaN() || value !in ValveLimits.MIN_CELSIUS..ValveLimits.MAX_CELSIUS) {
                    add("value must be a temperature")
                }
            AlexaActionType.VALVE_MIN_OPENING -> {
                val required = command != AlexaCommand.BRIGHTNESS
                if (value == null && required) add("value required")
                if (value != null && (value.isNaN() || value !in 0.0..100.0)) add("value must be a percentage")
            }
            else -> if (value != null) add("value not allowed")
        }
    }

    private const val MAX_TARGET_LENGTH = 64
}
