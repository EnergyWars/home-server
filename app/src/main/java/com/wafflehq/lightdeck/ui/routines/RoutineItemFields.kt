package com.wafflehq.lightdeck.ui.routines

import com.wafflehq.homeserver.shared.model.Brightness
import com.wafflehq.homeserver.shared.routine.ContactTrigger
import com.wafflehq.homeserver.shared.routine.HumidityTrigger
import com.wafflehq.homeserver.shared.routine.BrightnessTrigger
import com.wafflehq.homeserver.shared.routine.ContactCondition
import com.wafflehq.homeserver.shared.routine.HumidityCondition
import com.wafflehq.homeserver.shared.routine.BrightnessCondition
import java.time.LocalTime
import com.wafflehq.lib.quickpicker.ConfigurableTimeField
import com.wafflehq.homeserver.shared.util.TimeOfDay
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.homeserver.shared.routine.ValveStageAction
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.light.LightOptions
import com.wafflehq.lightdeck.domain.routine.RoutineDescriber
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.routine.ActionDto
import com.wafflehq.homeserver.shared.routine.ButtonEvents
import com.wafflehq.homeserver.shared.routine.ButtonTrigger
import com.wafflehq.homeserver.shared.routine.Comparison
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.ConditionGroup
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
import com.wafflehq.lightdeck.ui.components.ChoiceField
import com.wafflehq.lightdeck.ui.components.VariableNumberField
import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.homeserver.shared.routine.VariableBound
import com.wafflehq.homeserver.shared.routine.VariableSlots
import com.wafflehq.homeserver.shared.routine.Variables
import com.wafflehq.lightdeck.ui.components.RefChoiceField
import com.wafflehq.lightdeck.ui.components.SwitchLine
import com.wafflehq.lightdeck.ui.components.WeekdayPicker

object ItemFieldTags {
    const val REF = "item_ref"
    const val NUMBER = "item_number"
    const val TIME = "item_time"
    const val TIME_TO = "item_time_to"
    const val STAGE = "field_stage"
    const val SWITCH = "item_switch"
    const val COMPARISON = "item_comparison"
    const val TARGET_TYPE = "item_target_type"
    const val SOURCE = "item_source"
    const val CHOICE = "item_choice"
    const val BRIGHTNESS = "item_brightness"
    const val MIREK = "item_mirek"
    const val EFFECT = "item_effect"
}

private const val SECONDS_PER_MINUTE = 60

@Composable
fun TriggerFields(trigger: TriggerDto, refs: RoutineReferences, onChange: (TriggerDto) -> Unit) {
    val bind = { slot: String -> binding(trigger, slot, refs) { onChange(Variables.bind(trigger, slot, it, refs.variableValues)) } }
    when (trigger) {
        is TimeTrigger -> {
            TimeField(R.string.field_time, trigger.at, ItemFieldTags.TIME) { onChange(trigger.copy(at = it)) }
            WeekdayPicker(trigger.days, { onChange(trigger.copy(days = it)) })
        }
        is SunTrigger -> {
            ChoiceField(
                stringResource(R.string.field_sun_event), SunEvent.entries, trigger.event,
                { UiText.Res(if (it == SunEvent.SUNRISE) R.string.sun_sunrise else R.string.sun_sunset) },
                { onChange(trigger.copy(event = it)) }, tag = ItemFieldTags.CHOICE,
            )
            IntField(stringResource(R.string.field_offset_minutes), trigger.offsetMinutes, bind(VariableSlots.OFFSET_MINUTES)) {
                onChange(trigger.copy(offsetMinutes = it))
            }
            WeekdayPicker(trigger.days, { onChange(trigger.copy(days = it)) })
        }
        is IntervalTrigger -> IntField(stringResource(R.string.field_minutes), trigger.minutes, bind(VariableSlots.MINUTES)) {
            onChange(trigger.copy(minutes = it))
        }
        is MotionTrigger -> RefField(R.string.field_sensor, refs.motionSensors, trigger.sensorId) { onChange(trigger.copy(sensorId = it)) }
        is NoMotionTrigger -> {
            RefField(R.string.field_sensor, refs.motionSensors, trigger.sensorId) { onChange(trigger.copy(sensorId = it)) }
            IntField(stringResource(R.string.field_minutes), trigger.minutes, bind(VariableSlots.MINUTES)) { onChange(trigger.copy(minutes = it)) }
        }
        is LightLevelTrigger -> {
            RefField(R.string.field_sensor, refs.lightLevelSensors, trigger.sensorId) { onChange(trigger.copy(sensorId = it)) }
            ComparisonField(trigger.comparison) { onChange(trigger.copy(comparison = it)) }
            DecimalField(stringResource(R.string.field_lux), trigger.lux, bind(VariableSlots.LUX)) { onChange(trigger.copy(lux = it)) }
        }
        is TemperatureTrigger -> {
            SourceField(trigger.source) { onChange(trigger.copy(source = it, sourceId = refs.temperatureSources(it).firstOrNull()?.id.orEmpty())) }
            RefField(R.string.field_source, refs.temperatureSources(trigger.source), trigger.sourceId) { onChange(trigger.copy(sourceId = it)) }
            ComparisonField(trigger.comparison) { onChange(trigger.copy(comparison = it)) }
            DecimalField(stringResource(R.string.field_celsius), trigger.celsius, bind(VariableSlots.CELSIUS)) { onChange(trigger.copy(celsius = it)) }
        }
        is ButtonTrigger -> {
            RefField(R.string.field_button, refs.buttons, trigger.buttonId) {
                onChange(trigger.copy(buttonId = it, event = if (refs.isBluetoothSensor(it)) ButtonEvents.SHORT_RELEASE else trigger.event))
            }
            val events = if (refs.isBluetoothSensor(trigger.buttonId)) listOf(ButtonEvents.SHORT_RELEASE) else ButtonEvents.ALL
            ChoiceField(
                stringResource(R.string.field_button_event), events, trigger.event, RoutineDescriber::buttonEvent,
                { onChange(trigger.copy(event = it)) }, tag = ItemFieldTags.CHOICE,
            )
        }
        is LightStateTrigger -> TargetFields(trigger.targetType, trigger.targetId, trigger.on, refs) { type, id, on ->
            onChange(LightStateTrigger(type, id, on))
        }
        is ContactTrigger -> {
            RefField(R.string.field_sensor, refs.contactSensors, trigger.sensorId) { onChange(trigger.copy(sensorId = it)) }
            SwitchLine(stringResource(R.string.field_is_open), trigger.open, { onChange(trigger.copy(open = it)) }, tag = ItemFieldTags.SWITCH)
            IntField(stringResource(R.string.field_open_minutes), trigger.minutes, bind(VariableSlots.MINUTES)) { onChange(trigger.copy(minutes = it)) }
        }
        is HumidityTrigger -> {
            RefField(R.string.field_sensor, refs.humiditySensors, trigger.sensorId) { onChange(trigger.copy(sensorId = it)) }
            ComparisonField(trigger.comparison) { onChange(trigger.copy(comparison = it)) }
            IntField(stringResource(R.string.field_humidity), trigger.percent, bind(VariableSlots.PERCENT)) { onChange(trigger.copy(percent = it)) }
        }
        is BrightnessTrigger -> {
            RefField(R.string.field_sensor, refs.brightnessSensors, trigger.sensorId) { onChange(trigger.copy(sensorId = it)) }
            BrightnessField(trigger.brightness) { onChange(trigger.copy(brightness = it)) }
        }
    }
}

@Composable
fun ConditionFields(condition: ConditionDto, refs: RoutineReferences, onChange: (ConditionDto) -> Unit) {
    val bind = { slot: String -> binding(condition, slot, refs) { onChange(Variables.bind(condition, slot, it, refs.variableValues)) } }
    when (condition) {
        is ConditionGroup -> Unit
        is TimeWindowCondition -> {
            TimeField(R.string.field_from, condition.from, ItemFieldTags.TIME) { onChange(condition.copy(from = it)) }
            TimeField(R.string.field_to, condition.to, ItemFieldTags.TIME_TO) { onChange(condition.copy(to = it)) }
        }
        is WeekdayCondition -> WeekdayPicker(condition.days, { onChange(condition.copy(days = it)) })
        is DayPhaseCondition -> ChoiceField(
            stringResource(R.string.field_day_phase), DayPhase.entries, condition.phase,
            { UiText.Res(if (it == DayPhase.DAYLIGHT) R.string.day_phase_daylight else R.string.day_phase_dark) },
            { onChange(condition.copy(phase = it)) }, tag = ItemFieldTags.CHOICE,
        )
        is LightLevelCondition -> {
            RefField(R.string.field_sensor, refs.lightLevelSensors, condition.sensorId) { onChange(condition.copy(sensorId = it)) }
            ComparisonField(condition.comparison) { onChange(condition.copy(comparison = it)) }
            DecimalField(stringResource(R.string.field_lux), condition.lux, bind(VariableSlots.LUX)) { onChange(condition.copy(lux = it)) }
        }
        is LightStateCondition -> TargetFields(condition.targetType, condition.targetId, condition.on, refs) { type, id, on ->
            onChange(LightStateCondition(type, id, on))
        }
        is MotionStateCondition -> {
            RefField(R.string.field_sensor, refs.motionSensors, condition.sensorId) { onChange(condition.copy(sensorId = it)) }
            SwitchLine(stringResource(R.string.field_motion_detected), condition.motion, { onChange(condition.copy(motion = it)) }, tag = ItemFieldTags.SWITCH)
        }
        is TemperatureCondition -> {
            SourceField(condition.source) { onChange(condition.copy(source = it, sourceId = refs.temperatureSources(it).firstOrNull()?.id.orEmpty())) }
            RefField(R.string.field_source, refs.temperatureSources(condition.source), condition.sourceId) { onChange(condition.copy(sourceId = it)) }
            ComparisonField(condition.comparison) { onChange(condition.copy(comparison = it)) }
            DecimalField(stringResource(R.string.field_celsius), condition.celsius, bind(VariableSlots.CELSIUS)) { onChange(condition.copy(celsius = it)) }
        }
        is ContactCondition -> {
            RefField(R.string.field_sensor, refs.contactSensors, condition.sensorId) { onChange(condition.copy(sensorId = it)) }
            SwitchLine(stringResource(R.string.field_is_open), condition.open, { onChange(condition.copy(open = it)) }, tag = ItemFieldTags.SWITCH)
        }
        is HumidityCondition -> {
            RefField(R.string.field_sensor, refs.humiditySensors, condition.sensorId) { onChange(condition.copy(sensorId = it)) }
            ComparisonField(condition.comparison) { onChange(condition.copy(comparison = it)) }
            IntField(stringResource(R.string.field_humidity), condition.percent, bind(VariableSlots.PERCENT)) { onChange(condition.copy(percent = it)) }
        }
        is BrightnessCondition -> {
            RefField(R.string.field_sensor, refs.brightnessSensors, condition.sensorId) { onChange(condition.copy(sensorId = it)) }
            BrightnessField(condition.brightness) { onChange(condition.copy(brightness = it)) }
        }
    }
}

@Composable
fun ActionFields(action: ActionDto, refs: RoutineReferences, onChange: (ActionDto) -> Unit) {
    val bind = { slot: String -> binding(action, slot, refs) { onChange(Variables.bind(action, slot, it, refs.variableValues)) } }
    when (action) {
        is LightAction -> {
            TargetTypeField(action.targetType) { onChange(action.copy(targetType = it, targetId = refs.targets(it).firstOrNull()?.id.orEmpty())) }
            RefField(R.string.field_target, refs.targets(action.targetType), action.targetId) { onChange(action.copy(targetId = it)) }
            CommandFields(action.command, bind) { onChange(action.copy(command = it)) }
        }
        is SceneAction -> {
            RefField(R.string.field_scene, refs.scenes, action.sceneId) { onChange(action.copy(sceneId = it)) }
            OptionalField(
                stringResource(R.string.field_brightness_optional), action.brightness, bind(VariableSlots.BRIGHTNESS),
                ItemFieldTags.BRIGHTNESS,
            ) { onChange(action.copy(brightness = it)) }
        }
        is ValveTargetAction -> {
            RefField(R.string.field_valve, refs.valves, action.address) { onChange(action.copy(address = it)) }
            DecimalField(stringResource(R.string.field_celsius), action.celsius, bind(VariableSlots.CELSIUS)) { onChange(action.copy(celsius = it)) }
        }
        is ValveBoostAction -> {
            RefField(R.string.field_valve, refs.valves, action.address) { onChange(action.copy(address = it)) }
            IntField(stringResource(R.string.field_minutes), action.durationSeconds / SECONDS_PER_MINUTE, bind(VariableSlots.DURATION_MINUTES)) {
                onChange(action.copy(durationSeconds = it * SECONDS_PER_MINUTE))
            }
        }
        is ValveBoostStopAction -> RefField(R.string.field_valve, refs.valves, action.address) { onChange(action.copy(address = it)) }
        is ValvePositionAction -> {
            RefField(R.string.field_valve, refs.valves, action.address) { onChange(action.copy(address = it)) }
            IntField(stringResource(R.string.field_percent), action.percent, bind(VariableSlots.PERCENT)) { onChange(action.copy(percent = it)) }
        }
        is ValveStageAction -> {
            RefField(R.string.field_valve, refs.valves, action.address) { onChange(action.copy(address = it)) }
            ChoiceField(
                stringResource(R.string.field_stage), HeatingStage.entries.map { it.level }, action.stage,
                { UiText.Res(R.string.field_stage_option, it) },
                { onChange(action.copy(stage = it)) }, tag = ItemFieldTags.STAGE,
            )
        }
        is ValveThermostatAction -> RefField(R.string.field_valve, refs.valves, action.address) { onChange(action.copy(address = it)) }
        is ValveLockAction -> {
            RefField(R.string.field_valve, refs.valves, action.address) { onChange(action.copy(address = it)) }
            SwitchLine(stringResource(R.string.field_lock_enabled), action.locked, { onChange(action.copy(locked = it)) }, tag = ItemFieldTags.SWITCH)
        }
        is MotionSensorAction -> {
            RefField(R.string.field_sensor, refs.hueMotionSensors, action.sensorId) { onChange(action.copy(sensorId = it)) }
            SwitchLine(stringResource(R.string.field_sensor_enabled), action.enabled, { onChange(action.copy(enabled = it)) }, tag = ItemFieldTags.SWITCH)
        }
        is DelayAction -> IntField(stringResource(R.string.field_seconds), action.seconds, bind(VariableSlots.SECONDS)) { onChange(action.copy(seconds = it)) }
    }
}

@Composable
private fun CommandFields(command: LightCommandDto, bind: (String) -> FieldBinding, onChange: (LightCommandDto) -> Unit) {
    SwitchLine(stringResource(R.string.light_power), command.on != false, { onChange(command.copy(on = it)) }, tag = ItemFieldTags.SWITCH)
    if (command.on != false) {
        OptionalField(stringResource(R.string.field_brightness_optional), command.brightness, bind(VariableSlots.BRIGHTNESS), ItemFieldTags.BRIGHTNESS) {
            onChange(command.copy(brightness = it))
        }
        OptionalField(stringResource(R.string.field_mirek_optional), command.mirek, bind(VariableSlots.MIREK), ItemFieldTags.MIREK, decimal = false) {
            onChange(command.copy(mirek = it?.toInt()))
        }
        val effects = listOf<String?>(null) + EFFECTS
        ChoiceField(
            stringResource(R.string.light_effect), effects, command.effect,
            { it?.let(LightOptions::effectLabel) ?: UiText.Res(R.string.field_unchanged) },
            { onChange(command.copy(effect = it)) }, tag = ItemFieldTags.EFFECT,
        )
    }
}

private val EFFECTS = listOf(LightOptions.NO_EFFECT, "candle", "fire", "prism", "sparkle", "opal", "glisten", "underwater", "cosmos", "sunbeam", "enchant")

@Composable
private fun TargetFields(type: TargetType, id: String, on: Boolean, refs: RoutineReferences, onChange: (TargetType, String, Boolean) -> Unit) {
    TargetTypeField(type) { onChange(it, refs.targets(it).firstOrNull()?.id.orEmpty(), on) }
    RefField(R.string.field_target, refs.targets(type), id) { onChange(type, it, on) }
    SwitchLine(stringResource(R.string.field_is_on), on, { onChange(type, id, it) }, tag = ItemFieldTags.SWITCH)
}

@Composable
private fun TimeField(labelRes: Int, value: String, tag: String, onChange: (String) -> Unit) {
    val time = TimeOfDay.parse(value)
    ConfigurableTimeField(
        time = time ?: LocalTime.MIDNIGHT,
        label = stringResource(labelRes),
        useQuickTimeInput = true,
        onTimeChange = { onChange(TimeOfDay.format(it)) },
        modifier = Modifier.testTag(tag).fillMaxWidth(),
        isError = time == null,
    )
}

@Composable
private fun TargetTypeField(type: TargetType, onChange: (TargetType) -> Unit) {
    ChoiceField(
        stringResource(R.string.field_target_type), TargetType.entries, type,
        { UiText.Res(if (it == TargetType.LIGHT) R.string.target_light else R.string.target_group) },
        onChange, tag = ItemFieldTags.TARGET_TYPE,
    )
}

@Composable
private fun SourceField(source: TemperatureSource, onChange: (TemperatureSource) -> Unit) {
    ChoiceField(
        stringResource(R.string.field_source_type), TemperatureSource.entries, source,
        {
            UiText.Res(
                when (it) {
                    TemperatureSource.HUE_SENSOR -> R.string.source_hue_sensor
                    TemperatureSource.VALVE -> R.string.source_valve
                    TemperatureSource.BLE_SENSOR -> R.string.source_room_sensor
                },
            )
        },
        onChange, tag = ItemFieldTags.SOURCE,
    )
}

@Composable
private fun BrightnessField(brightness: Brightness, onChange: (Brightness) -> Unit) {
    ChoiceField(
        stringResource(R.string.field_brightness_level), Brightness.entries, brightness,
        { UiText.Res(RoutineDescriber.brightnessLabel(it)) },
        onChange, tag = ItemFieldTags.CHOICE,
    )
}

@Composable
private fun ComparisonField(comparison: Comparison, onChange: (Comparison) -> Unit) {
    ChoiceField(
        stringResource(R.string.field_comparison), Comparison.entries, comparison,
        { UiText.Res(if (it == Comparison.BELOW) R.string.comparison_below else R.string.comparison_above) },
        onChange, tag = ItemFieldTags.COMPARISON,
    )
}

@Composable
private fun RefField(labelRes: Int, options: List<com.wafflehq.lightdeck.domain.routine.RefOption>, selected: String, onChange: (String) -> Unit) {
    if (options.isEmpty()) {
        androidx.compose.material3.Text(stringResource(R.string.field_no_options))
        return
    }
    RefChoiceField(stringResource(labelRes), options, selected, onChange, tag = ItemFieldTags.REF)
}

internal class FieldBinding(val variables: List<VariableDto>, val variableId: String?, val onVariable: (String?) -> Unit)

private fun binding(item: Any, slot: String, refs: RoutineReferences, onVariable: (String?) -> Unit) =
    FieldBinding(refs.variables, (item as? VariableBound)?.vars?.get(slot), onVariable)

@Composable
private fun IntField(label: String, value: Int, binding: FieldBinding, onChange: (Int) -> Unit) {
    OptionalField(label, value, binding, ItemFieldTags.NUMBER, decimal = false) { it?.let { number -> onChange(number.toInt()) } }
}

@Composable
private fun DecimalField(label: String, value: Double, binding: FieldBinding, onChange: (Double) -> Unit) {
    OptionalField(label, value, binding, ItemFieldTags.NUMBER) { it?.let(onChange) }
}

@Composable
private fun OptionalField(label: String, value: Number?, binding: FieldBinding, tag: String, decimal: Boolean = true, onChange: (Double?) -> Unit) {
    VariableNumberField(
        label = label,
        value = value,
        onValue = onChange,
        variables = binding.variables,
        variableId = binding.variableId,
        onVariable = binding.onVariable,
        decimal = decimal,
        tag = tag,
    )
}

