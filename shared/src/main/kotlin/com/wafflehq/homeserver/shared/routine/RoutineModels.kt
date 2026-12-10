package com.wafflehq.homeserver.shared.routine

import com.wafflehq.homeserver.shared.model.Brightness
import com.wafflehq.homeserver.shared.model.LightCommandDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class Weekday { MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY;

    companion object {
        val ALL: Set<Weekday> = entries.toSet()

        fun fromIsoNumber(day: Int): Weekday = entries[day - 1]
    }
}

@Serializable
enum class SunEvent { SUNRISE, SUNSET }

@Serializable
enum class Comparison { BELOW, ABOVE }

@Serializable
enum class TargetType { LIGHT, GROUP }

@Serializable
enum class TemperatureSource { HUE_SENSOR, VALVE, BLE_SENSOR }

@Serializable
enum class DayPhase { DAYLIGHT, DARK }

@Serializable
enum class LogicOperator { ALL, ANY, NONE }

interface VariableBound {
    val vars: Map<String, String>
}

@Serializable
sealed interface TriggerDto

@Serializable
@SerialName("time")
data class TimeTrigger(val at: String, val days: Set<Weekday> = Weekday.ALL) : TriggerDto

@Serializable
@SerialName("sun")
data class SunTrigger(
    val event: SunEvent,
    val offsetMinutes: Int = 0,
    val days: Set<Weekday> = Weekday.ALL,
    override val vars: Map<String, String> = emptyMap(),
) : TriggerDto, VariableBound

@Serializable
@SerialName("interval")
data class IntervalTrigger(val minutes: Int, override val vars: Map<String, String> = emptyMap()) : TriggerDto, VariableBound

@Serializable
@SerialName("motion")
data class MotionTrigger(val sensorId: String) : TriggerDto

@Serializable
@SerialName("no_motion")
data class NoMotionTrigger(
    val sensorId: String,
    val minutes: Int = 0,
    override val vars: Map<String, String> = emptyMap(),
) : TriggerDto, VariableBound

@Serializable
@SerialName("light_level")
data class LightLevelTrigger(
    val sensorId: String,
    val comparison: Comparison,
    val lux: Double,
    override val vars: Map<String, String> = emptyMap(),
) : TriggerDto, VariableBound

@Serializable
@SerialName("temperature")
data class TemperatureTrigger(
    val source: TemperatureSource,
    val sourceId: String,
    val comparison: Comparison,
    val celsius: Double,
    override val vars: Map<String, String> = emptyMap(),
) : TriggerDto, VariableBound

@Serializable
@SerialName("button")
data class ButtonTrigger(val buttonId: String, val event: String = ButtonEvents.SHORT_RELEASE) : TriggerDto

@Serializable
@SerialName("light_state")
data class LightStateTrigger(val targetType: TargetType, val targetId: String, val on: Boolean) : TriggerDto

@Serializable
@SerialName("contact")
data class ContactTrigger(
    val sensorId: String,
    val open: Boolean,
    val minutes: Int = 0,
    override val vars: Map<String, String> = emptyMap(),
) : TriggerDto, VariableBound

@Serializable
@SerialName("humidity")
data class HumidityTrigger(
    val sensorId: String,
    val comparison: Comparison,
    val percent: Int,
    override val vars: Map<String, String> = emptyMap(),
) : TriggerDto, VariableBound

@Serializable
@SerialName("brightness")
data class BrightnessTrigger(val sensorId: String, val brightness: Brightness) : TriggerDto

@Serializable
sealed interface ConditionDto

@Serializable
@SerialName("time_window")
data class TimeWindowCondition(val from: String, val to: String) : ConditionDto

@Serializable
@SerialName("weekdays")
data class WeekdayCondition(val days: Set<Weekday>) : ConditionDto

@Serializable
@SerialName("day_phase")
data class DayPhaseCondition(val phase: DayPhase) : ConditionDto

@Serializable
@SerialName("light_level")
data class LightLevelCondition(
    val sensorId: String,
    val comparison: Comparison,
    val lux: Double,
    override val vars: Map<String, String> = emptyMap(),
) : ConditionDto, VariableBound

@Serializable
@SerialName("light_state")
data class LightStateCondition(val targetType: TargetType, val targetId: String, val on: Boolean) : ConditionDto

@Serializable
@SerialName("motion_state")
data class MotionStateCondition(val sensorId: String, val motion: Boolean) : ConditionDto

@Serializable
@SerialName("temperature")
data class TemperatureCondition(
    val source: TemperatureSource,
    val sourceId: String,
    val comparison: Comparison,
    val celsius: Double,
    override val vars: Map<String, String> = emptyMap(),
) : ConditionDto, VariableBound

@Serializable
@SerialName("contact")
data class ContactCondition(val sensorId: String, val open: Boolean) : ConditionDto

@Serializable
@SerialName("humidity")
data class HumidityCondition(
    val sensorId: String,
    val comparison: Comparison,
    val percent: Int,
    override val vars: Map<String, String> = emptyMap(),
) : ConditionDto, VariableBound

@Serializable
@SerialName("brightness")
data class BrightnessCondition(val sensorId: String, val brightness: Brightness) : ConditionDto

@Serializable
@SerialName("group")
data class ConditionGroup(
    val operator: LogicOperator = LogicOperator.ALL,
    val conditions: List<ConditionDto> = emptyList(),
) : ConditionDto

@Serializable
sealed interface ActionDto

@Serializable
@SerialName("light")
data class LightAction(
    val targetType: TargetType,
    val targetId: String,
    val command: LightCommandDto,
    override val vars: Map<String, String> = emptyMap(),
) : ActionDto, VariableBound

@Serializable
@SerialName("scene")
data class SceneAction(
    val sceneId: String,
    val brightness: Double? = null,
    val transitionMs: Long? = null,
    override val vars: Map<String, String> = emptyMap(),
) : ActionDto, VariableBound

@Serializable
@SerialName("valve_target")
data class ValveTargetAction(
    val address: String,
    val celsius: Double,
    override val vars: Map<String, String> = emptyMap(),
) : ActionDto, VariableBound

@Serializable
@SerialName("valve_boost")
data class ValveBoostAction(
    val address: String,
    val durationSeconds: Int,
    override val vars: Map<String, String> = emptyMap(),
) : ActionDto, VariableBound

@Serializable
@SerialName("valve_boost_stop")
data class ValveBoostStopAction(val address: String) : ActionDto

@Serializable
@SerialName("valve_position")
data class ValvePositionAction(
    val address: String,
    val percent: Int,
    override val vars: Map<String, String> = emptyMap(),
) : ActionDto, VariableBound

@Serializable
@SerialName("valve_stage")
data class ValveStageAction(val address: String, val stage: Int) : ActionDto

@Serializable
@SerialName("valve_thermostat")
data class ValveThermostatAction(val address: String) : ActionDto

@Serializable
@SerialName("valve_lock")
data class ValveLockAction(val address: String, val locked: Boolean) : ActionDto

@Serializable
@SerialName("motion_sensor")
data class MotionSensorAction(val sensorId: String, val enabled: Boolean) : ActionDto

@Serializable
@SerialName("delay")
data class DelayAction(val seconds: Int, override val vars: Map<String, String> = emptyMap()) : ActionDto, VariableBound

@Serializable
data class RoutineBranchDto(
    val triggers: List<TriggerDto> = emptyList(),
    val conditions: List<ConditionDto> = emptyList(),
)

@Serializable
data class RoutineDto(
    val id: String = "",
    val name: String,
    val enabled: Boolean = true,
    val triggers: List<TriggerDto> = emptyList(),
    val conditions: List<ConditionDto> = emptyList(),
    val actions: List<ActionDto> = emptyList(),
    val cooldownSeconds: Int = 0,
    val lastRunAt: String? = null,
    val lastResult: String? = null,
    val branches: List<RoutineBranchDto> = emptyList(),
    override val vars: Map<String, String> = emptyMap(),
) : VariableBound {
    val allBranches: List<RoutineBranchDto> get() = listOf(RoutineBranchDto(triggers, conditions)) + branches
}

@Serializable
data class RoutineRunDto(val routineId: String, val started: Boolean, val reason: String? = null) {
    companion object {
        const val RESULT_OK = "ok"
    }
}

object ButtonEvents {
    const val INITIAL_PRESS = "initial_press"
    const val REPEAT = "repeat"
    const val SHORT_RELEASE = "short_release"
    const val LONG_PRESS = "long_press"
    const val LONG_RELEASE = "long_release"
    const val DOUBLE_SHORT_RELEASE = "double_short_release"

    val ALL = listOf(INITIAL_PRESS, REPEAT, SHORT_RELEASE, LONG_PRESS, LONG_RELEASE, DOUBLE_SHORT_RELEASE)
}
