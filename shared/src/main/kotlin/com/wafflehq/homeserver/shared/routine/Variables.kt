package com.wafflehq.homeserver.shared.routine

import com.wafflehq.homeserver.shared.model.HeatingLockDto
import kotlin.math.roundToInt

object VariableSlots {
    const val OFFSET_MINUTES = "offsetMinutes"
    const val MINUTES = "minutes"
    const val LUX = "lux"
    const val CELSIUS = "celsius"
    const val PERCENT = "percent"
    const val BRIGHTNESS = "brightness"
    const val MIREK = "mirek"
    const val DURATION_MINUTES = "durationMinutes"
    const val SECONDS = "seconds"
    const val COOLDOWN_SECONDS = "cooldownSeconds"
    const val DELAY_SECONDS = "delaySeconds"
    const val RELEASE_DELAY_SECONDS = "releaseDelaySeconds"
}

object Variables {
    private const val SECONDS_PER_MINUTE = 60

    fun resolve(routine: RoutineDto, values: Map<String, Double>): RoutineDto = resolve(routine, values, routine.vars)

    fun resolve(lock: HeatingLockDto, values: Map<String, Double>): HeatingLockDto = resolve(lock, values, lock.vars)

    fun resolve(trigger: TriggerDto, values: Map<String, Double>): TriggerDto = resolve(trigger, values, null)

    fun resolve(condition: ConditionDto, values: Map<String, Double>): ConditionDto = resolve(condition, values, null)

    fun resolve(action: ActionDto, values: Map<String, Double>): ActionDto = resolve(action, values, null)

    fun bind(routine: RoutineDto, slot: String, id: String?, values: Map<String, Double>): RoutineDto =
        resolve(routine, values, routine.vars.with(slot, id))

    fun bind(lock: HeatingLockDto, slot: String, id: String?, values: Map<String, Double>): HeatingLockDto =
        resolve(lock, values, lock.vars.with(slot, id))

    fun bind(trigger: TriggerDto, slot: String, id: String?, values: Map<String, Double>): TriggerDto =
        resolve(trigger, values, bound(trigger).with(slot, id))

    fun bind(condition: ConditionDto, slot: String, id: String?, values: Map<String, Double>): ConditionDto =
        resolve(condition, values, bound(condition).with(slot, id))

    fun bind(action: ActionDto, slot: String, id: String?, values: Map<String, Double>): ActionDto =
        resolve(action, values, bound(action).with(slot, id))

    fun references(routine: RoutineDto): Set<String> = buildSet {
        addAll(routine.vars.values)
        routine.allBranches.forEach { branch ->
            branch.triggers.forEach { addAll(bound(it).values) }
            addAll(conditionReferences(branch.conditions))
        }
        routine.actions.forEach { addAll(bound(it).values) }
    }

    fun references(lock: HeatingLockDto): Set<String> = lock.vars.values.toSet() + conditionReferences(lock.conditions)

    fun hasUnknown(routine: RoutineDto, values: Map<String, Double>): Boolean = references(routine).any { it !in values }

    fun hasUnknown(lock: HeatingLockDto, values: Map<String, Double>): Boolean = references(lock).any { it !in values }

    private fun conditionReferences(conditions: List<ConditionDto>): Set<String> =
        ConditionLogic.leaves(conditions).flatMapTo(HashSet()) { bound(it).values }

    private fun bound(item: Any): Map<String, String> = (item as? VariableBound)?.vars.orEmpty()

    private fun Map<String, String>.with(slot: String, id: String?): Map<String, String> = if (id == null) this - slot else this + (slot to id)

    private fun resolve(routine: RoutineDto, values: Map<String, Double>, vars: Map<String, String>): RoutineDto {
        val lookup = Lookup(vars, values)
        return routine.copy(
            cooldownSeconds = lookup.int(VariableSlots.COOLDOWN_SECONDS) ?: routine.cooldownSeconds,
            triggers = routine.triggers.map { resolve(it, values) },
            conditions = routine.conditions.map { resolve(it, values) },
            actions = routine.actions.map { resolve(it, values) },
            branches = routine.branches.map { branch ->
                branch.copy(triggers = branch.triggers.map { resolve(it, values) }, conditions = branch.conditions.map { resolve(it, values) })
            },
            vars = lookup.kept,
        )
    }

    private fun resolve(lock: HeatingLockDto, values: Map<String, Double>, vars: Map<String, String>): HeatingLockDto {
        val lookup = Lookup(vars, values)
        return lock.copy(
            delaySeconds = lookup.int(VariableSlots.DELAY_SECONDS) ?: lock.delaySeconds,
            releaseDelaySeconds = lookup.int(VariableSlots.RELEASE_DELAY_SECONDS) ?: lock.releaseDelaySeconds,
            conditions = lock.conditions.map { resolve(it, values) },
            vars = lookup.kept,
        )
    }

    private fun resolve(trigger: TriggerDto, values: Map<String, Double>, vars: Map<String, String>?): TriggerDto = when (trigger) {
        is SunTrigger -> Lookup(vars ?: trigger.vars, values).let {
            trigger.copy(offsetMinutes = it.int(VariableSlots.OFFSET_MINUTES) ?: trigger.offsetMinutes, vars = it.kept)
        }
        is IntervalTrigger -> Lookup(vars ?: trigger.vars, values).let {
            trigger.copy(minutes = it.int(VariableSlots.MINUTES) ?: trigger.minutes, vars = it.kept)
        }
        is NoMotionTrigger -> Lookup(vars ?: trigger.vars, values).let {
            trigger.copy(minutes = it.int(VariableSlots.MINUTES) ?: trigger.minutes, vars = it.kept)
        }
        is LightLevelTrigger -> Lookup(vars ?: trigger.vars, values).let {
            trigger.copy(lux = it.number(VariableSlots.LUX) ?: trigger.lux, vars = it.kept)
        }
        is TemperatureTrigger -> Lookup(vars ?: trigger.vars, values).let {
            trigger.copy(celsius = it.number(VariableSlots.CELSIUS) ?: trigger.celsius, vars = it.kept)
        }
        is ContactTrigger -> Lookup(vars ?: trigger.vars, values).let {
            trigger.copy(minutes = it.int(VariableSlots.MINUTES) ?: trigger.minutes, vars = it.kept)
        }
        is HumidityTrigger -> Lookup(vars ?: trigger.vars, values).let {
            trigger.copy(percent = it.int(VariableSlots.PERCENT) ?: trigger.percent, vars = it.kept)
        }
        is TimeTrigger, is MotionTrigger, is ButtonTrigger, is LightStateTrigger, is BrightnessTrigger -> trigger
    }

    private fun resolve(condition: ConditionDto, values: Map<String, Double>, vars: Map<String, String>?): ConditionDto = when (condition) {
        is LightLevelCondition -> Lookup(vars ?: condition.vars, values).let {
            condition.copy(lux = it.number(VariableSlots.LUX) ?: condition.lux, vars = it.kept)
        }
        is TemperatureCondition -> Lookup(vars ?: condition.vars, values).let {
            condition.copy(celsius = it.number(VariableSlots.CELSIUS) ?: condition.celsius, vars = it.kept)
        }
        is HumidityCondition -> Lookup(vars ?: condition.vars, values).let {
            condition.copy(percent = it.int(VariableSlots.PERCENT) ?: condition.percent, vars = it.kept)
        }
        is ConditionGroup -> condition.copy(conditions = condition.conditions.map { resolve(it, values) })
        is TimeWindowCondition, is WeekdayCondition, is DayPhaseCondition, is LightStateCondition, is MotionStateCondition,
        is ContactCondition, is BrightnessCondition,
        -> condition
    }

    private fun resolve(action: ActionDto, values: Map<String, Double>, vars: Map<String, String>?): ActionDto = when (action) {
        is LightAction -> Lookup(vars ?: action.vars, values).let {
            val command = action.command.copy(
                brightness = it.number(VariableSlots.BRIGHTNESS) ?: action.command.brightness,
                mirek = it.int(VariableSlots.MIREK) ?: action.command.mirek,
            )
            action.copy(command = command, vars = it.kept)
        }
        is SceneAction -> Lookup(vars ?: action.vars, values).let {
            action.copy(brightness = it.number(VariableSlots.BRIGHTNESS) ?: action.brightness, vars = it.kept)
        }
        is ValveTargetAction -> Lookup(vars ?: action.vars, values).let {
            action.copy(celsius = it.number(VariableSlots.CELSIUS) ?: action.celsius, vars = it.kept)
        }
        is ValveBoostAction -> Lookup(vars ?: action.vars, values).let {
            action.copy(durationSeconds = it.int(VariableSlots.DURATION_MINUTES)?.times(SECONDS_PER_MINUTE) ?: action.durationSeconds, vars = it.kept)
        }
        is ValvePositionAction -> Lookup(vars ?: action.vars, values).let {
            action.copy(percent = it.int(VariableSlots.PERCENT) ?: action.percent, vars = it.kept)
        }
        is DelayAction -> Lookup(vars ?: action.vars, values).let {
            action.copy(seconds = it.int(VariableSlots.SECONDS) ?: action.seconds, vars = it.kept)
        }
        is ValveBoostStopAction, is ValveStageAction, is ValveThermostatAction, is ValveLockAction, is MotionSensorAction -> action
    }

    private class Lookup(vars: Map<String, String>, private val values: Map<String, Double>) {
        val kept: Map<String, String> = vars.filterValues { values[it]?.isFinite() == true }

        fun number(slot: String): Double? = kept[slot]?.let { values.getValue(it) }

        fun int(slot: String): Int? = number(slot)?.roundToInt()
    }
}
