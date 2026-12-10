package com.wafflehq.lightdeck.domain.alexa

import com.wafflehq.homeserver.shared.alexa.AlexaActionDto
import com.wafflehq.homeserver.shared.alexa.AlexaActionType
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import kotlin.math.roundToInt

class AlexaDescriber(private val refs: RoutineReferences) {
    fun action(action: AlexaActionDto): UiText {
        val target = refs.label(AlexaActionTemplates.kind(action.type), action.targetId)
        val value = action.value
        return when (action.type) {
            AlexaActionType.LIGHT_ON -> UiText.Res(R.string.alexa_action_light_on, target)
            AlexaActionType.LIGHT_OFF -> UiText.Res(R.string.alexa_action_light_off, target)
            AlexaActionType.LIGHT_BRIGHTNESS -> UiText.Res(R.string.alexa_action_light_brightness, target)
            AlexaActionType.GROUP_ON -> UiText.Res(R.string.alexa_action_group_on, target)
            AlexaActionType.GROUP_OFF -> UiText.Res(R.string.alexa_action_group_off, target)
            AlexaActionType.GROUP_BRIGHTNESS -> UiText.Res(R.string.alexa_action_group_brightness, target)
            AlexaActionType.SCENE_RECALL -> UiText.Res(R.string.alexa_action_scene, target)
            AlexaActionType.VALVE_TARGET -> UiText.Res(R.string.alexa_action_valve_target, target, value ?: 0.0)
            AlexaActionType.LIGHT_COLOR -> UiText.Res(R.string.alexa_action_light_color, target)
            AlexaActionType.GROUP_COLOR -> UiText.Res(R.string.alexa_action_group_color, target)
            AlexaActionType.LIGHT_COLOR_TEMPERATURE -> UiText.Res(R.string.alexa_action_light_color_temperature, target)
            AlexaActionType.GROUP_COLOR_TEMPERATURE -> UiText.Res(R.string.alexa_action_group_color_temperature, target)
            AlexaActionType.VALVE_MIN_OPENING ->
                if (value == null) {
                    UiText.Res(R.string.alexa_action_valve_opening_alexa, target)
                } else {
                    UiText.Res(R.string.alexa_action_valve_opening, target, value.roundToInt())
                }
        }
    }
}
