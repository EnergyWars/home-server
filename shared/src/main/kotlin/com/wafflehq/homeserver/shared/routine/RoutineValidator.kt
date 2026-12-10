package com.wafflehq.homeserver.shared.routine

import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.ValveLimits
import com.wafflehq.homeserver.shared.util.TimeOfDay
import kotlinx.serialization.Serializable

@Serializable
enum class RoutineIssueCode {
    NAME_BLANK,
    NAME_TOO_LONG,
    NO_TRIGGER,
    NO_ACTION,
    TOO_MANY_ENTRIES,
    INVALID_TIME,
    NO_DAYS,
    OFFSET_OUT_OF_RANGE,
    INTERVAL_OUT_OF_RANGE,
    MINUTES_OUT_OF_RANGE,
    MISSING_REFERENCE,
    VALUE_OUT_OF_RANGE,
    UNKNOWN_BUTTON_EVENT,
    EMPTY_LIGHT_COMMAND,
    DELAY_OUT_OF_RANGE,
    COOLDOWN_OUT_OF_RANGE,
    EMPTY_GROUP,
    GROUP_TOO_DEEP,
    UNKNOWN_VARIABLE,
}

@Serializable
enum class RoutinePart { ROUTINE, TRIGGER, CONDITION, ACTION }

@Serializable
data class RoutineIssue(val code: RoutineIssueCode, val part: RoutinePart, val index: Int = -1, val branch: Int = 0) {
    override fun toString(): String {
        val location = if (index < 0) "$part" else "$part[$index]"
        return if (branch == 0) "$location: $code" else "BRANCH[$branch] $location: $code"
    }
}

object RoutineValidator {
    const val MAX_NAME_LENGTH = 80
    const val MAX_ENTRIES = 32
    const val MAX_SUN_OFFSET_MINUTES = 240
    const val MIN_INTERVAL_MINUTES = 1
    const val MAX_INTERVAL_MINUTES = 1440
    const val MAX_NO_MOTION_MINUTES = 1440
    const val MAX_DELAY_SECONDS = 86_400
    const val MAX_COOLDOWN_SECONDS = 86_400
    const val MAX_LUX = 100_000.0
    const val MIN_CELSIUS = -40.0
    const val MAX_CELSIUS = 60.0
    const val MAX_GROUP_DEPTH = 4
    const val MAX_GROUP_SIZE = 64

    fun validate(routine: RoutineDto, variables: Map<String, Double>): List<RoutineIssue> =
        listOfNotNull(RoutineIssue(RoutineIssueCode.UNKNOWN_VARIABLE, RoutinePart.ROUTINE).takeIf { Variables.hasUnknown(routine, variables) }) +
            validate(Variables.resolve(routine, variables))

    fun validate(routine: RoutineDto): List<RoutineIssue> = buildList {
        val name = routine.name.trim()
        if (name.isEmpty()) add(RoutineIssue(RoutineIssueCode.NAME_BLANK, RoutinePart.ROUTINE))
        if (name.length > MAX_NAME_LENGTH) add(RoutineIssue(RoutineIssueCode.NAME_TOO_LONG, RoutinePart.ROUTINE))
        routine.allBranches.forEachIndexed { branch, entry ->
            if (entry.triggers.isEmpty()) add(RoutineIssue(RoutineIssueCode.NO_TRIGGER, RoutinePart.ROUTINE, branch = branch))
        }
        if (routine.actions.isEmpty()) add(RoutineIssue(RoutineIssueCode.NO_ACTION, RoutinePart.ROUTINE))
        val lists = routine.allBranches.flatMap { listOf(it.triggers, it.conditions) } + listOf(routine.actions, routine.branches)
        if (lists.any { it.size > MAX_ENTRIES }) {
            add(RoutineIssue(RoutineIssueCode.TOO_MANY_ENTRIES, RoutinePart.ROUTINE))
        }
        if (routine.cooldownSeconds !in 0..MAX_COOLDOWN_SECONDS) {
            add(RoutineIssue(RoutineIssueCode.COOLDOWN_OUT_OF_RANGE, RoutinePart.ROUTINE))
        }
        routine.allBranches.forEachIndexed { branch, entry ->
            entry.triggers.forEachIndexed { index, trigger ->
                triggerIssue(trigger)?.let { add(RoutineIssue(it, RoutinePart.TRIGGER, index, branch)) }
            }
            entry.conditions.forEachIndexed { index, condition ->
                conditionIssue(condition)?.let { add(RoutineIssue(it, RoutinePart.CONDITION, index, branch)) }
            }
        }
        routine.actions.forEachIndexed { index, action ->
            actionIssue(action)?.let { add(RoutineIssue(it, RoutinePart.ACTION, index)) }
        }
    }

    private fun triggerIssue(trigger: TriggerDto): RoutineIssueCode? = when (trigger) {
        is TimeTrigger -> timeIssue(trigger.at) ?: daysIssue(trigger.days)
        is SunTrigger -> when {
            trigger.offsetMinutes !in -MAX_SUN_OFFSET_MINUTES..MAX_SUN_OFFSET_MINUTES -> RoutineIssueCode.OFFSET_OUT_OF_RANGE
            else -> daysIssue(trigger.days)
        }
        is IntervalTrigger ->
            RoutineIssueCode.INTERVAL_OUT_OF_RANGE.takeIf { trigger.minutes !in MIN_INTERVAL_MINUTES..MAX_INTERVAL_MINUTES }
        is MotionTrigger -> referenceIssue(trigger.sensorId)
        is NoMotionTrigger -> referenceIssue(trigger.sensorId)
            ?: RoutineIssueCode.MINUTES_OUT_OF_RANGE.takeIf { trigger.minutes !in 0..MAX_NO_MOTION_MINUTES }
        is LightLevelTrigger -> referenceIssue(trigger.sensorId) ?: luxIssue(trigger.lux)
        is TemperatureTrigger -> referenceIssue(trigger.sourceId) ?: celsiusIssue(trigger.celsius)
        is ButtonTrigger -> referenceIssue(trigger.buttonId)
            ?: RoutineIssueCode.UNKNOWN_BUTTON_EVENT.takeIf { trigger.event !in ButtonEvents.ALL }
        is LightStateTrigger -> referenceIssue(trigger.targetId)
        is ContactTrigger -> referenceIssue(trigger.sensorId)
            ?: RoutineIssueCode.MINUTES_OUT_OF_RANGE.takeIf { trigger.minutes !in 0..MAX_NO_MOTION_MINUTES }
        is HumidityTrigger -> referenceIssue(trigger.sensorId) ?: humidityIssue(trigger.percent)
        is BrightnessTrigger -> referenceIssue(trigger.sensorId)
    }

    fun conditionIssue(condition: ConditionDto): RoutineIssueCode? =
        if (ConditionLogic.size(condition) > MAX_GROUP_SIZE) RoutineIssueCode.TOO_MANY_ENTRIES else conditionIssue(condition, 1)

    private fun conditionIssue(condition: ConditionDto, depth: Int): RoutineIssueCode? = when (condition) {
        is TimeWindowCondition -> timeIssue(condition.from) ?: timeIssue(condition.to)
        is WeekdayCondition -> daysIssue(condition.days)
        is DayPhaseCondition -> null
        is LightLevelCondition -> referenceIssue(condition.sensorId) ?: luxIssue(condition.lux)
        is LightStateCondition -> referenceIssue(condition.targetId)
        is MotionStateCondition -> referenceIssue(condition.sensorId)
        is TemperatureCondition -> referenceIssue(condition.sourceId) ?: celsiusIssue(condition.celsius)
        is ContactCondition -> referenceIssue(condition.sensorId)
        is HumidityCondition -> referenceIssue(condition.sensorId) ?: humidityIssue(condition.percent)
        is BrightnessCondition -> referenceIssue(condition.sensorId)
        is ConditionGroup -> when {
            depth > MAX_GROUP_DEPTH -> RoutineIssueCode.GROUP_TOO_DEEP
            condition.conditions.isEmpty() -> RoutineIssueCode.EMPTY_GROUP
            else -> condition.conditions.firstNotNullOfOrNull { conditionIssue(it, depth + 1) }
        }
    }

    private fun actionIssue(action: ActionDto): RoutineIssueCode? = when (action) {
        is LightAction -> referenceIssue(action.targetId) ?: lightCommandIssue(action.command)
        is SceneAction -> referenceIssue(action.sceneId)
            ?: RoutineIssueCode.VALUE_OUT_OF_RANGE.takeIf { action.brightness != null && action.brightness !in 0.0..100.0 }
        is ValveTargetAction -> referenceIssue(action.address)
            ?: RoutineIssueCode.VALUE_OUT_OF_RANGE.takeIf {
                action.celsius !in ValveLimits.MIN_CELSIUS..ValveLimits.MAX_CELSIUS
            }
        is ValveBoostAction -> referenceIssue(action.address)
            ?: RoutineIssueCode.VALUE_OUT_OF_RANGE.takeIf { action.durationSeconds !in 1..ValveLimits.MAX_BOOST_SECONDS }
        is ValveBoostStopAction -> referenceIssue(action.address)
        is ValvePositionAction -> referenceIssue(action.address)
            ?: RoutineIssueCode.VALUE_OUT_OF_RANGE.takeIf { !ValveLimits.isPositionAllowed(action.percent) }
        is ValveStageAction -> referenceIssue(action.address)
            ?: RoutineIssueCode.VALUE_OUT_OF_RANGE.takeIf { HeatingStage.ofLevel(action.stage) == null }
        is ValveThermostatAction -> referenceIssue(action.address)
        is ValveLockAction -> referenceIssue(action.address)
        is MotionSensorAction -> referenceIssue(action.sensorId)
        is DelayAction -> RoutineIssueCode.DELAY_OUT_OF_RANGE.takeIf { action.seconds !in 1..MAX_DELAY_SECONDS }
    }

    fun lightCommandIssue(command: LightCommandDto): RoutineIssueCode? = when {
        command.isEmpty -> RoutineIssueCode.EMPTY_LIGHT_COMMAND
        command.brightness != null && command.brightness !in 0.0..100.0 -> RoutineIssueCode.VALUE_OUT_OF_RANGE
        command.brightnessDelta != null && command.brightnessDelta !in -100.0..100.0 -> RoutineIssueCode.VALUE_OUT_OF_RANGE
        command.mirek != null && command.mirek !in MIN_MIREK..MAX_MIREK -> RoutineIssueCode.VALUE_OUT_OF_RANGE
        command.xy != null && (command.xy.x !in 0.0..1.0 || command.xy.y !in 0.0..1.0) -> RoutineIssueCode.VALUE_OUT_OF_RANGE
        command.gradient?.any { it.x !in 0.0..1.0 || it.y !in 0.0..1.0 } == true -> RoutineIssueCode.VALUE_OUT_OF_RANGE
        command.transitionMs != null && command.transitionMs !in 0..MAX_TRANSITION_MS -> RoutineIssueCode.VALUE_OUT_OF_RANGE
        command.dynamicsSpeed != null && command.dynamicsSpeed !in 0.0..1.0 -> RoutineIssueCode.VALUE_OUT_OF_RANGE
        else -> null
    }

    private fun timeIssue(text: String): RoutineIssueCode? =
        RoutineIssueCode.INVALID_TIME.takeIf { TimeOfDay.parse(text) == null }

    private fun daysIssue(days: Set<Weekday>): RoutineIssueCode? = RoutineIssueCode.NO_DAYS.takeIf { days.isEmpty() }

    private fun referenceIssue(id: String): RoutineIssueCode? =
        RoutineIssueCode.MISSING_REFERENCE.takeIf { id.isBlank() }

    private fun humidityIssue(percent: Int): RoutineIssueCode? =
        RoutineIssueCode.VALUE_OUT_OF_RANGE.takeIf { percent !in 0..100 }

    private fun luxIssue(lux: Double): RoutineIssueCode? =
        RoutineIssueCode.VALUE_OUT_OF_RANGE.takeIf { lux !in 0.0..MAX_LUX }

    private fun celsiusIssue(celsius: Double): RoutineIssueCode? =
        RoutineIssueCode.VALUE_OUT_OF_RANGE.takeIf { celsius !in MIN_CELSIUS..MAX_CELSIUS }

    const val MIN_MIREK = 50
    const val MAX_MIREK = 1000
    const val MAX_TRANSITION_MS = 6_000_000L
}
