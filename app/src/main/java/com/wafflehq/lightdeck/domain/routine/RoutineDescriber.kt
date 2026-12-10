package com.wafflehq.lightdeck.domain.routine

import com.wafflehq.homeserver.shared.model.Brightness
import com.wafflehq.homeserver.shared.routine.ContactTrigger
import com.wafflehq.homeserver.shared.routine.HumidityTrigger
import com.wafflehq.homeserver.shared.routine.BrightnessTrigger
import com.wafflehq.homeserver.shared.routine.ContactCondition
import com.wafflehq.homeserver.shared.routine.HumidityCondition
import com.wafflehq.homeserver.shared.routine.BrightnessCondition
import com.wafflehq.homeserver.shared.routine.ValveStageAction
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.light.LightOptions
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.routine.ActionDto
import com.wafflehq.homeserver.shared.routine.ButtonEvents
import com.wafflehq.homeserver.shared.routine.ButtonTrigger
import com.wafflehq.homeserver.shared.routine.Comparison
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.ConditionGroup
import com.wafflehq.homeserver.shared.routine.LogicOperator
import com.wafflehq.homeserver.shared.routine.DayPhase
import com.wafflehq.homeserver.shared.routine.DayPhaseCondition
import com.wafflehq.homeserver.shared.routine.DelayAction
import com.wafflehq.homeserver.shared.routine.IntervalTrigger
import com.wafflehq.homeserver.shared.routine.LightAction
import com.wafflehq.homeserver.shared.routine.LightLevelCondition
import com.wafflehq.homeserver.shared.routine.LightLevelTrigger
import com.wafflehq.homeserver.shared.routine.LightStateCondition
import com.wafflehq.homeserver.shared.routine.LightStateTrigger
import com.wafflehq.homeserver.shared.routine.MotionSensorAction
import com.wafflehq.homeserver.shared.routine.MotionStateCondition
import com.wafflehq.homeserver.shared.routine.MotionTrigger
import com.wafflehq.homeserver.shared.routine.NoMotionTrigger
import com.wafflehq.homeserver.shared.routine.SceneAction
import com.wafflehq.homeserver.shared.routine.SunEvent
import com.wafflehq.homeserver.shared.routine.SunTrigger
import com.wafflehq.homeserver.shared.routine.TargetType
import com.wafflehq.homeserver.shared.routine.TemperatureCondition
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import com.wafflehq.homeserver.shared.routine.TemperatureTrigger
import com.wafflehq.homeserver.shared.routine.TimeTrigger
import com.wafflehq.homeserver.shared.routine.TimeWindowCondition
import com.wafflehq.homeserver.shared.routine.TriggerDto
import com.wafflehq.homeserver.shared.routine.ValveBoostAction
import com.wafflehq.homeserver.shared.routine.ValveBoostStopAction
import com.wafflehq.homeserver.shared.routine.ValveLockAction
import com.wafflehq.homeserver.shared.routine.ValvePositionAction
import com.wafflehq.homeserver.shared.routine.ValveThermostatAction
import com.wafflehq.homeserver.shared.routine.ValveTargetAction
import com.wafflehq.homeserver.shared.routine.VariableBound
import com.wafflehq.homeserver.shared.routine.Weekday
import com.wafflehq.homeserver.shared.routine.WeekdayCondition
import java.util.Locale

class RoutineDescriber(private val refs: RoutineReferences) {

    fun trigger(trigger: TriggerDto): UiText = withVariables(triggerText(trigger), trigger)

    fun condition(condition: ConditionDto): UiText = withVariables(conditionText(condition), condition)

    fun action(action: ActionDto): UiText = withVariables(actionText(action), action)

    private fun withVariables(text: UiText, item: Any): UiText {
        val ids = (item as? VariableBound)?.vars?.values?.distinct().orEmpty()
        if (ids.isEmpty()) return text
        return UiText.Res(R.string.desc_with_variables, text, UiText.Joined(ids.map(refs::variableLabel)))
    }

    private fun triggerText(trigger: TriggerDto): UiText = when (trigger) {
        is TimeTrigger -> UiText.Res(R.string.desc_trigger_time, trigger.at, days(trigger.days))
        is SunTrigger -> UiText.Res(R.string.desc_trigger_sun, sunEvent(trigger.event), offset(trigger.offsetMinutes), days(trigger.days))
        is IntervalTrigger -> UiText.Res(R.string.desc_trigger_interval, trigger.minutes)
        is MotionTrigger -> UiText.Res(R.string.desc_trigger_motion, refs.label(RefKind.MOTION, trigger.sensorId))
        is NoMotionTrigger -> UiText.Res(R.string.desc_trigger_no_motion, refs.label(RefKind.MOTION, trigger.sensorId), trigger.minutes)
        is LightLevelTrigger -> UiText.Res(
            R.string.desc_trigger_light_level, refs.label(RefKind.LIGHT_LEVEL, trigger.sensorId), comparison(trigger.comparison), number(trigger.lux),
        )
        is TemperatureTrigger -> UiText.Res(
            R.string.desc_trigger_temperature, temperatureSource(trigger.source, trigger.sourceId), comparison(trigger.comparison), number(trigger.celsius),
        )
        is ButtonTrigger -> UiText.Res(R.string.desc_trigger_button, refs.label(RefKind.BUTTON, trigger.buttonId), buttonEvent(trigger.event))
        is LightStateTrigger -> UiText.Res(R.string.desc_trigger_light_state, target(trigger.targetType, trigger.targetId), onOff(trigger.on))
        is ContactTrigger -> if (trigger.minutes > 0) {
            UiText.Res(R.string.desc_trigger_contact_minutes, refs.label(RefKind.CONTACT, trigger.sensorId), openClosed(trigger.open), trigger.minutes)
        } else {
            UiText.Res(R.string.desc_trigger_contact, refs.label(RefKind.CONTACT, trigger.sensorId), openClosed(trigger.open))
        }
        is HumidityTrigger -> UiText.Res(
            R.string.desc_trigger_humidity, refs.label(RefKind.HUMIDITY, trigger.sensorId), comparison(trigger.comparison), trigger.percent,
        )
        is BrightnessTrigger -> UiText.Res(R.string.desc_trigger_brightness, refs.label(RefKind.BRIGHTNESS, trigger.sensorId), brightness(trigger.brightness))
    }

    private fun conditionText(condition: ConditionDto): UiText = when (condition) {
        is TimeWindowCondition -> UiText.Res(R.string.desc_condition_time, condition.from, condition.to)
        is WeekdayCondition -> UiText.Res(R.string.desc_condition_weekdays, days(condition.days))
        is DayPhaseCondition -> UiText.Res(if (condition.phase == DayPhase.DAYLIGHT) R.string.desc_condition_daylight else R.string.desc_condition_dark)
        is LightLevelCondition -> UiText.Res(
            R.string.desc_condition_light_level, refs.label(RefKind.LIGHT_LEVEL, condition.sensorId), comparison(condition.comparison), number(condition.lux),
        )
        is LightStateCondition -> UiText.Res(R.string.desc_condition_light_state, target(condition.targetType, condition.targetId), onOff(condition.on))
        is MotionStateCondition -> UiText.Res(
            if (condition.motion) R.string.desc_condition_motion else R.string.desc_condition_no_motion, refs.label(RefKind.MOTION, condition.sensorId),
        )
        is TemperatureCondition -> UiText.Res(
            R.string.desc_condition_temperature, temperatureSource(condition.source, condition.sourceId), comparison(condition.comparison), number(condition.celsius),
        )
        is ContactCondition -> UiText.Res(R.string.desc_condition_contact, refs.label(RefKind.CONTACT, condition.sensorId), openClosed(condition.open))
        is HumidityCondition -> UiText.Res(
            R.string.desc_condition_humidity, refs.label(RefKind.HUMIDITY, condition.sensorId), comparison(condition.comparison), condition.percent,
        )
        is BrightnessCondition -> UiText.Res(
            R.string.desc_condition_brightness, refs.label(RefKind.BRIGHTNESS, condition.sensorId), brightness(condition.brightness),
        )
        is ConditionGroup -> when {
            condition.conditions.isEmpty() -> UiText.Res(R.string.desc_condition_group_empty)
            condition.operator == LogicOperator.NONE -> formula(condition)
            else -> UiText.Res(R.string.formula_group, formula(condition))
        }
    }

    fun formula(group: ConditionGroup): UiText {
        if (group.conditions.isEmpty()) return UiText.Res(R.string.desc_condition_group_empty)
        val joiner = if (group.operator == LogicOperator.ALL) R.string.formula_and else R.string.formula_or
        val inner = group.conditions.map(::condition).reduce { combined, part -> UiText.Res(joiner, combined, part) }
        return if (group.operator == LogicOperator.NONE) UiText.Res(R.string.formula_not, inner) else inner
    }

    private fun actionText(action: ActionDto): UiText = when (action) {
        is LightAction -> UiText.Res(R.string.desc_action_light, target(action.targetType, action.targetId), command(action.command))
        is SceneAction -> UiText.Res(R.string.desc_action_scene, refs.label(RefKind.SCENE, action.sceneId))
        is ValveTargetAction -> UiText.Res(R.string.desc_action_valve_target, refs.label(RefKind.VALVE, action.address), number(action.celsius))
        is ValveBoostAction -> UiText.Res(R.string.desc_action_valve_boost, refs.label(RefKind.VALVE, action.address), action.durationSeconds / SECONDS_PER_MINUTE)
        is ValveBoostStopAction -> UiText.Res(R.string.desc_action_valve_boost_stop, refs.label(RefKind.VALVE, action.address))
        is ValveStageAction -> UiText.Res(R.string.desc_action_valve_stage, refs.label(RefKind.VALVE, action.address), action.stage)
        is ValvePositionAction -> UiText.Res(R.string.desc_action_valve_position, refs.label(RefKind.VALVE, action.address), action.percent)
        is ValveThermostatAction -> UiText.Res(R.string.desc_action_valve_thermostat, refs.label(RefKind.VALVE, action.address))
        is ValveLockAction -> UiText.Res(
            if (action.locked) R.string.desc_action_valve_lock_on else R.string.desc_action_valve_lock_off,
            refs.label(RefKind.VALVE, action.address),
        )
        is MotionSensorAction -> UiText.Res(
            if (action.enabled) R.string.desc_action_sensor_on else R.string.desc_action_sensor_off, refs.label(RefKind.HUE_MOTION, action.sensorId),
        )
        is DelayAction -> UiText.Res(R.string.desc_action_delay, action.seconds)
    }

    fun command(command: LightCommandDto): UiText {
        val parts = buildList {
            command.on?.let { add(onOff(it)) }
            command.brightness?.let { add(UiText.Res(R.string.desc_cmd_brightness, it.toInt())) }
            command.mirek?.let { add(UiText.Res(R.string.desc_cmd_mirek, it)) }
            command.xy?.let { add(UiText.Res(R.string.desc_cmd_color)) }
            command.gradient?.let { add(UiText.Res(R.string.desc_cmd_gradient)) }
            command.effect?.let { add(LightOptions.effectLabel(it)) }
            command.timedEffect?.let { add(LightOptions.effectLabel(it)) }
            command.alert?.let { add(UiText.Res(R.string.desc_cmd_alert)) }
            command.signal?.let { add(LightOptions.signalLabel(it)) }
        }
        return UiText.Joined(parts)
    }

    private fun days(days: Set<Weekday>): UiText = when (days) {
        Weekday.ALL -> UiText.Res(R.string.days_all)
        WORKDAYS -> UiText.Res(R.string.days_workdays)
        WEEKEND -> UiText.Res(R.string.days_weekend)
        else -> UiText.Joined(Weekday.entries.filter { it in days }.map { UiText.Res(weekdayShort(it)) })
    }

    private fun target(type: TargetType, id: String): UiText =
        refs.label(if (type == TargetType.LIGHT) RefKind.LIGHT else RefKind.GROUP, id)

    private fun temperatureSource(source: TemperatureSource, id: String): UiText =
        refs.label(refs.temperatureKind(source), id)

    private fun sunEvent(event: SunEvent): UiText = UiText.Res(if (event == SunEvent.SUNRISE) R.string.sun_sunrise else R.string.sun_sunset)

    private fun offset(minutes: Int): UiText = when {
        minutes == 0 -> UiText.Res(R.string.desc_offset_none)
        minutes > 0 -> UiText.Res(R.string.desc_offset_after, minutes)
        else -> UiText.Res(R.string.desc_offset_before, -minutes)
    }

    private fun comparison(comparison: Comparison): UiText =
        UiText.Res(if (comparison == Comparison.BELOW) R.string.comparison_below else R.string.comparison_above)

    private fun openClosed(open: Boolean): UiText = UiText.Res(if (open) R.string.state_open else R.string.state_closed)

    private fun brightness(brightness: Brightness): UiText = UiText.Res(brightnessLabel(brightness))

    private fun onOff(on: Boolean): UiText = UiText.Res(if (on) R.string.state_on else R.string.state_off)

    companion object {
        private const val SECONDS_PER_MINUTE = 60
        val WORKDAYS = setOf(Weekday.MONDAY, Weekday.TUESDAY, Weekday.WEDNESDAY, Weekday.THURSDAY, Weekday.FRIDAY)
        val WEEKEND = setOf(Weekday.SATURDAY, Weekday.SUNDAY)

        fun number(value: Double): String =
            if (value % 1.0 == 0.0) value.toLong().toString() else String.format(Locale.getDefault(), "%.1f", value)

        fun operatorLabel(operator: LogicOperator): Int = when (operator) {
            LogicOperator.ALL -> R.string.logic_all
            LogicOperator.ANY -> R.string.logic_any
            LogicOperator.NONE -> R.string.logic_none
        }

        fun groupOperatorLabel(operator: LogicOperator): Int = when (operator) {
            LogicOperator.ALL -> R.string.group_operator_all
            LogicOperator.ANY -> R.string.group_operator_any
            LogicOperator.NONE -> R.string.group_operator_none
        }

        fun connectorLabel(operator: LogicOperator): Int =
            if (operator == LogicOperator.ALL) R.string.connector_and else R.string.connector_or

        fun brightnessLabel(brightness: Brightness): Int = when (brightness) {
            Brightness.DARK -> R.string.brightness_dark
            Brightness.TWILIGHT -> R.string.brightness_twilight
            Brightness.BRIGHT -> R.string.brightness_bright
        }

        fun weekdayShort(day: Weekday): Int = when (day) {
            Weekday.MONDAY -> R.string.weekday_mon
            Weekday.TUESDAY -> R.string.weekday_tue
            Weekday.WEDNESDAY -> R.string.weekday_wed
            Weekday.THURSDAY -> R.string.weekday_thu
            Weekday.FRIDAY -> R.string.weekday_fri
            Weekday.SATURDAY -> R.string.weekday_sat
            Weekday.SUNDAY -> R.string.weekday_sun
        }

        fun buttonEvent(event: String): UiText = when (event) {
            ButtonEvents.INITIAL_PRESS -> UiText.Res(R.string.button_event_initial_press)
            ButtonEvents.REPEAT -> UiText.Res(R.string.button_event_repeat)
            ButtonEvents.SHORT_RELEASE -> UiText.Res(R.string.button_event_short_release)
            ButtonEvents.LONG_PRESS -> UiText.Res(R.string.button_event_long_press)
            ButtonEvents.LONG_RELEASE -> UiText.Res(R.string.button_event_long_release)
            ButtonEvents.DOUBLE_SHORT_RELEASE -> UiText.Res(R.string.button_event_double_short_release)
            else -> UiText.Plain(event)
        }
    }
}
