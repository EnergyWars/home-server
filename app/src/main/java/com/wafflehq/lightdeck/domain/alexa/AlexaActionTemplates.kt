package com.wafflehq.lightdeck.domain.alexa

import com.wafflehq.homeserver.shared.alexa.AlexaActionDto
import com.wafflehq.homeserver.shared.alexa.AlexaActionType
import com.wafflehq.homeserver.shared.alexa.AlexaCommand
import com.wafflehq.homeserver.shared.alexa.AlexaLimits
import com.wafflehq.homeserver.shared.alexa.AlexaValidator
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.routine.RefKind
import com.wafflehq.lightdeck.domain.routine.RoutineReferences

object AlexaActionTemplates {
    fun types(command: AlexaCommand): List<AlexaActionType> = AlexaValidator.allowedTypes(command).toList()

    fun kind(type: AlexaActionType): RefKind = when (type) {
        AlexaActionType.LIGHT_ON, AlexaActionType.LIGHT_OFF, AlexaActionType.LIGHT_BRIGHTNESS,
        AlexaActionType.LIGHT_COLOR, AlexaActionType.LIGHT_COLOR_TEMPERATURE,
        -> RefKind.LIGHT
        AlexaActionType.GROUP_ON, AlexaActionType.GROUP_OFF, AlexaActionType.GROUP_BRIGHTNESS,
        AlexaActionType.GROUP_COLOR, AlexaActionType.GROUP_COLOR_TEMPERATURE,
        -> RefKind.GROUP
        AlexaActionType.SCENE_RECALL -> RefKind.SCENE
        AlexaActionType.VALVE_TARGET, AlexaActionType.VALVE_MIN_OPENING -> RefKind.VALVE
    }

    fun create(command: AlexaCommand, type: AlexaActionType, refs: RoutineReferences): AlexaActionDto = AlexaActionDto(
        type = type,
        targetId = refs.options(kind(type)).firstOrNull()?.id.orEmpty(),
        value = defaultValue(command, type),
    )

    fun defaultAction(command: AlexaCommand, refs: RoutineReferences): AlexaActionDto = create(command, types(command).first(), refs)

    fun isComplete(command: AlexaCommand, action: AlexaActionDto): Boolean = AlexaValidator.validateAction(command, action).isEmpty()

    fun label(type: AlexaActionType): Int = when (type) {
        AlexaActionType.LIGHT_ON -> R.string.alexa_type_light_on
        AlexaActionType.LIGHT_OFF -> R.string.alexa_type_light_off
        AlexaActionType.LIGHT_BRIGHTNESS -> R.string.alexa_type_light_brightness
        AlexaActionType.GROUP_ON -> R.string.alexa_type_group_on
        AlexaActionType.GROUP_OFF -> R.string.alexa_type_group_off
        AlexaActionType.GROUP_BRIGHTNESS -> R.string.alexa_type_group_brightness
        AlexaActionType.SCENE_RECALL -> R.string.alexa_type_scene
        AlexaActionType.VALVE_TARGET -> R.string.alexa_type_valve_target
        AlexaActionType.VALVE_MIN_OPENING -> R.string.alexa_type_valve_opening
        AlexaActionType.LIGHT_COLOR -> R.string.alexa_type_light_color
        AlexaActionType.GROUP_COLOR -> R.string.alexa_type_group_color
        AlexaActionType.LIGHT_COLOR_TEMPERATURE -> R.string.alexa_type_light_color_temperature
        AlexaActionType.GROUP_COLOR_TEMPERATURE -> R.string.alexa_type_group_color_temperature
    }

    fun commandLabel(command: AlexaCommand): Int = when (command) {
        AlexaCommand.ON -> R.string.alexa_command_on
        AlexaCommand.OFF -> R.string.alexa_command_off
        AlexaCommand.BRIGHTNESS -> R.string.alexa_command_brightness
        AlexaCommand.COLOR -> R.string.alexa_command_color
        AlexaCommand.COLOR_TEMPERATURE -> R.string.alexa_command_color_temperature
    }

    fun commandHint(command: AlexaCommand): Int = when (command) {
        AlexaCommand.ON -> R.string.alexa_command_on_hint
        AlexaCommand.OFF -> R.string.alexa_command_off_hint
        AlexaCommand.BRIGHTNESS -> R.string.alexa_command_brightness_hint
        AlexaCommand.COLOR -> R.string.alexa_command_color_hint
        AlexaCommand.COLOR_TEMPERATURE -> R.string.alexa_command_color_temperature_hint
    }

    private fun defaultValue(command: AlexaCommand, type: AlexaActionType): Double? = when (type) {
        AlexaActionType.VALVE_TARGET ->
            if (command == AlexaCommand.OFF) AlexaLimits.DEFAULT_OFF_CELSIUS else AlexaLimits.DEFAULT_ON_CELSIUS
        AlexaActionType.VALVE_MIN_OPENING -> if (command == AlexaCommand.BRIGHTNESS) null else 0.0
        else -> null
    }
}
