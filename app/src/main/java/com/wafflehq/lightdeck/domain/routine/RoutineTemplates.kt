package com.wafflehq.lightdeck.domain.routine

import com.wafflehq.homeserver.shared.model.Brightness
import com.wafflehq.homeserver.shared.routine.ContactTrigger
import com.wafflehq.homeserver.shared.routine.HumidityTrigger
import com.wafflehq.homeserver.shared.routine.BrightnessTrigger
import com.wafflehq.homeserver.shared.routine.ContactCondition
import com.wafflehq.homeserver.shared.routine.HumidityCondition
import com.wafflehq.homeserver.shared.routine.BrightnessCondition
import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.homeserver.shared.routine.ValveStageAction
import com.wafflehq.lightdeck.R
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.ValveLimits
import com.wafflehq.homeserver.shared.routine.ActionDto
import com.wafflehq.homeserver.shared.routine.ButtonEvents
import com.wafflehq.homeserver.shared.routine.ButtonTrigger
import com.wafflehq.homeserver.shared.routine.Comparison
import com.wafflehq.homeserver.shared.routine.ConditionDto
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
import com.wafflehq.homeserver.shared.routine.WeekdayCondition
import com.wafflehq.homeserver.shared.routine.Weekday
import kotlin.reflect.KClass

data class ItemType<T : Any>(val type: KClass<out T>, val labelRes: Int, val create: (RoutineReferences) -> T)

object RoutineTemplates {
    private const val DEFAULT_TIME = "07:00"
    private const val DEFAULT_EVENING = "22:00"
    private const val DEFAULT_INTERVAL = 30
    private const val DEFAULT_NO_MOTION = 5
    private const val DEFAULT_LUX = 20.0
    private const val DEFAULT_CELSIUS = 20.0
    private const val DEFAULT_DELAY = 60
    private const val DEFAULT_BRIGHTNESS = 80.0

    private fun first(refs: RoutineReferences, kind: RefKind): String = refs.options(kind).firstOrNull()?.id.orEmpty()

    private const val DEFAULT_HUMIDITY = 60

    val triggers: List<ItemType<TriggerDto>> = listOf(
        ItemType(TimeTrigger::class, R.string.trigger_time) { TimeTrigger(DEFAULT_TIME) },
        ItemType(SunTrigger::class, R.string.trigger_sun) { SunTrigger(SunEvent.SUNSET) },
        ItemType(IntervalTrigger::class, R.string.trigger_interval) { IntervalTrigger(DEFAULT_INTERVAL) },
        ItemType(MotionTrigger::class, R.string.trigger_motion) { MotionTrigger(first(it, RefKind.MOTION)) },
        ItemType(NoMotionTrigger::class, R.string.trigger_no_motion) { NoMotionTrigger(first(it, RefKind.MOTION), DEFAULT_NO_MOTION) },
        ItemType(LightLevelTrigger::class, R.string.trigger_light_level) {
            LightLevelTrigger(first(it, RefKind.LIGHT_LEVEL), Comparison.BELOW, DEFAULT_LUX)
        },
        ItemType(TemperatureTrigger::class, R.string.trigger_temperature) {
            TemperatureTrigger(TemperatureSource.HUE_SENSOR, first(it, RefKind.TEMPERATURE), Comparison.BELOW, DEFAULT_CELSIUS)
        },
        ItemType(ButtonTrigger::class, R.string.trigger_button) { ButtonTrigger(first(it, RefKind.BUTTON), ButtonEvents.SHORT_RELEASE) },
        ItemType(LightStateTrigger::class, R.string.trigger_light_state) {
            LightStateTrigger(TargetType.GROUP, first(it, RefKind.GROUP), true)
        },
        ItemType(ContactTrigger::class, R.string.trigger_contact) { ContactTrigger(first(it, RefKind.CONTACT), open = true) },
        ItemType(HumidityTrigger::class, R.string.trigger_humidity) {
            HumidityTrigger(first(it, RefKind.HUMIDITY), Comparison.ABOVE, DEFAULT_HUMIDITY)
        },
        ItemType(BrightnessTrigger::class, R.string.trigger_brightness) {
            BrightnessTrigger(first(it, RefKind.BRIGHTNESS), Brightness.DARK)
        },
    )

    val conditions: List<ItemType<ConditionDto>> = listOf(
        ItemType(TimeWindowCondition::class, R.string.condition_time_window) { TimeWindowCondition(DEFAULT_TIME, DEFAULT_EVENING) },
        ItemType(WeekdayCondition::class, R.string.condition_weekdays) { WeekdayCondition(Weekday.ALL) },
        ItemType(DayPhaseCondition::class, R.string.condition_day_phase) { DayPhaseCondition(DayPhase.DARK) },
        ItemType(LightLevelCondition::class, R.string.condition_light_level) {
            LightLevelCondition(first(it, RefKind.LIGHT_LEVEL), Comparison.BELOW, DEFAULT_LUX)
        },
        ItemType(LightStateCondition::class, R.string.condition_light_state) {
            LightStateCondition(TargetType.GROUP, first(it, RefKind.GROUP), false)
        },
        ItemType(MotionStateCondition::class, R.string.condition_motion_state) { MotionStateCondition(first(it, RefKind.MOTION), true) },
        ItemType(TemperatureCondition::class, R.string.condition_temperature) {
            TemperatureCondition(TemperatureSource.VALVE, first(it, RefKind.VALVE), Comparison.BELOW, DEFAULT_CELSIUS)
        },
        ItemType(ContactCondition::class, R.string.condition_contact) { ContactCondition(first(it, RefKind.CONTACT), open = true) },
        ItemType(HumidityCondition::class, R.string.condition_humidity) {
            HumidityCondition(first(it, RefKind.HUMIDITY), Comparison.ABOVE, DEFAULT_HUMIDITY)
        },
        ItemType(BrightnessCondition::class, R.string.condition_brightness) {
            BrightnessCondition(first(it, RefKind.BRIGHTNESS), Brightness.DARK)
        },
    )

    val actions: List<ItemType<ActionDto>> = listOf(
        ItemType(LightAction::class, R.string.action_light) {
            LightAction(TargetType.GROUP, first(it, RefKind.GROUP), LightCommandDto(on = true, brightness = DEFAULT_BRIGHTNESS))
        },
        ItemType(SceneAction::class, R.string.action_scene) { SceneAction(first(it, RefKind.SCENE)) },
        ItemType(ValveTargetAction::class, R.string.action_valve_target) { ValveTargetAction(first(it, RefKind.VALVE), DEFAULT_CELSIUS) },
        ItemType(ValveBoostAction::class, R.string.action_valve_boost) {
            ValveBoostAction(first(it, RefKind.VALVE), ValveLimits.DEFAULT_BOOST_SECONDS)
        },
        ItemType(ValveBoostStopAction::class, R.string.action_valve_boost_stop) { ValveBoostStopAction(first(it, RefKind.VALVE)) },
        ItemType(ValvePositionAction::class, R.string.action_valve_position) {
            ValvePositionAction(first(it, RefKind.VALVE), ValveLimits.DEFAULT_POSITION_PERCENT)
        },
        ItemType(ValveThermostatAction::class, R.string.action_valve_thermostat) { ValveThermostatAction(first(it, RefKind.VALVE)) },
        ItemType(ValveLockAction::class, R.string.action_valve_lock) { ValveLockAction(first(it, RefKind.VALVE), true) },
        ItemType(ValveStageAction::class, R.string.action_valve_stage) {
            ValveStageAction(first(it, RefKind.VALVE), HeatingStage.THREE.level)
        },
        ItemType(MotionSensorAction::class, R.string.action_motion_sensor) { MotionSensorAction(first(it, RefKind.HUE_MOTION), false) },
        ItemType(DelayAction::class, R.string.action_delay) { DelayAction(DEFAULT_DELAY) },
    )

    fun <T : Any> typeOf(types: List<ItemType<T>>, item: T): ItemType<T> = types.first { it.type.isInstance(item) }
}
