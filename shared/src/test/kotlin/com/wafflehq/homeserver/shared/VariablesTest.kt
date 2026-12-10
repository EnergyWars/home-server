package com.wafflehq.homeserver.shared

import com.wafflehq.homeserver.shared.heating.HeatingLockIssue
import com.wafflehq.homeserver.shared.heating.HeatingLockValidator
import com.wafflehq.homeserver.shared.model.Brightness
import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.homeserver.shared.model.VariableIssue
import com.wafflehq.homeserver.shared.model.VariableValidator
import com.wafflehq.homeserver.shared.model.values
import com.wafflehq.homeserver.shared.routine.ActionDto
import com.wafflehq.homeserver.shared.routine.BrightnessCondition
import com.wafflehq.homeserver.shared.routine.BrightnessTrigger
import com.wafflehq.homeserver.shared.routine.ButtonTrigger
import com.wafflehq.homeserver.shared.routine.Comparison
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.ConditionGroup
import com.wafflehq.homeserver.shared.routine.ContactCondition
import com.wafflehq.homeserver.shared.routine.ContactTrigger
import com.wafflehq.homeserver.shared.routine.DayPhase
import com.wafflehq.homeserver.shared.routine.DayPhaseCondition
import com.wafflehq.homeserver.shared.routine.DelayAction
import com.wafflehq.homeserver.shared.routine.HumidityCondition
import com.wafflehq.homeserver.shared.routine.HumidityTrigger
import com.wafflehq.homeserver.shared.routine.IntervalTrigger
import com.wafflehq.homeserver.shared.routine.LightAction
import com.wafflehq.homeserver.shared.routine.LightLevelCondition
import com.wafflehq.homeserver.shared.routine.LightLevelTrigger
import com.wafflehq.homeserver.shared.routine.LightStateCondition
import com.wafflehq.homeserver.shared.routine.LightStateTrigger
import com.wafflehq.homeserver.shared.routine.LogicOperator
import com.wafflehq.homeserver.shared.routine.MotionSensorAction
import com.wafflehq.homeserver.shared.routine.MotionStateCondition
import com.wafflehq.homeserver.shared.routine.MotionTrigger
import com.wafflehq.homeserver.shared.routine.NoMotionTrigger
import com.wafflehq.homeserver.shared.routine.RoutineBranchDto
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.routine.RoutineIssue
import com.wafflehq.homeserver.shared.routine.RoutineIssueCode
import com.wafflehq.homeserver.shared.routine.RoutinePart
import com.wafflehq.homeserver.shared.routine.RoutineValidator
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
import com.wafflehq.homeserver.shared.routine.ValveStageAction
import com.wafflehq.homeserver.shared.routine.ValveTargetAction
import com.wafflehq.homeserver.shared.routine.ValveThermostatAction
import com.wafflehq.homeserver.shared.routine.VariableSlots
import com.wafflehq.homeserver.shared.routine.Variables
import com.wafflehq.homeserver.shared.routine.Weekday
import com.wafflehq.homeserver.shared.routine.WeekdayCondition
import com.wafflehq.homeserver.shared.util.ApiJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class VariablesTest {
    private val values = mapOf("t" to 22.6, "n" to 7.4)

    private fun vars(slot: String, id: String = "t") = mapOf(slot to id)

    @Test
    fun `validator accepts a clean list and reports every problem once`() {
        assertEquals(emptyList(), VariableValidator.validate(listOf(VariableDto("a", "temp", 21.0), VariableDto("b", "Night", -3.5))))
        val issues = VariableValidator.validate(
            listOf(
                VariableDto(" ", " ", Double.NaN),
                VariableDto("x".repeat(VariableValidator.MAX_ID_LENGTH + 1), "n".repeat(VariableValidator.MAX_NAME_LENGTH + 1), 2e6),
                VariableDto("a", "Temp", 1.0),
                VariableDto("a", " temp ", 1.0),
            ),
        )
        assertEquals(
            listOf(
                VariableIssue.ID_INVALID, VariableIssue.NAME_BLANK, VariableIssue.VALUE_INVALID, VariableIssue.NAME_TOO_LONG,
                VariableIssue.DUPLICATE_ID, VariableIssue.DUPLICATE_NAME,
            ),
            issues,
        )
        val many = List(VariableValidator.MAX_VARIABLES + 1) { VariableDto("id$it", "name$it", it.toDouble()) }
        assertEquals(listOf(VariableIssue.TOO_MANY), VariableValidator.validate(many))
        assertEquals(listOf(VariableIssue.VALUE_INVALID), VariableValidator.validate(listOf(VariableDto("a", "b", Double.POSITIVE_INFINITY))))
    }

    @Test
    fun `variable list converts to values`() {
        assertEquals(mapOf("a" to 1.0, "b" to 2.0), listOf(VariableDto("a", "x", 1.0), VariableDto("b", "y", 2.0)).values())
    }

    @Test
    fun `triggers take the variable value and round whole numbers`() {
        assertEquals(SunTrigger(SunEvent.SUNSET, 23, vars = vars(VariableSlots.OFFSET_MINUTES)), resolve(SunTrigger(SunEvent.SUNSET, 0, vars = vars(VariableSlots.OFFSET_MINUTES))))
        assertEquals(IntervalTrigger(7, vars(VariableSlots.MINUTES, "n")), resolve(IntervalTrigger(1, vars(VariableSlots.MINUTES, "n"))))
        assertEquals(NoMotionTrigger("m", 23, vars(VariableSlots.MINUTES)), resolve(NoMotionTrigger("m", 1, vars(VariableSlots.MINUTES))))
        assertEquals(
            LightLevelTrigger("l", Comparison.BELOW, 22.6, vars(VariableSlots.LUX)),
            resolve(LightLevelTrigger("l", Comparison.BELOW, 1.0, vars(VariableSlots.LUX))),
        )
        assertEquals(
            TemperatureTrigger(TemperatureSource.VALVE, "v", Comparison.ABOVE, 22.6, vars(VariableSlots.CELSIUS)),
            resolve(TemperatureTrigger(TemperatureSource.VALVE, "v", Comparison.ABOVE, 1.0, vars(VariableSlots.CELSIUS))),
        )
        assertEquals(ContactTrigger("c", true, 7, vars(VariableSlots.MINUTES, "n")), resolve(ContactTrigger("c", true, 0, vars(VariableSlots.MINUTES, "n"))))
        assertEquals(
            HumidityTrigger("h", Comparison.ABOVE, 23, vars(VariableSlots.PERCENT)),
            resolve(HumidityTrigger("h", Comparison.ABOVE, 50, vars(VariableSlots.PERCENT))),
        )
        listOf(
            TimeTrigger("07:00"), MotionTrigger("m"), ButtonTrigger("b"), LightStateTrigger(TargetType.LIGHT, "l", true),
            BrightnessTrigger("s", Brightness.DARK),
        ).forEach { assertSame(it, resolve(it)) }
    }

    @Test
    fun `conditions take the variable value also inside groups`() {
        val temperature = TemperatureCondition(TemperatureSource.BLE_SENSOR, "s", Comparison.BELOW, 18.0, vars(VariableSlots.CELSIUS))
        val group = ConditionGroup(LogicOperator.ANY, listOf(temperature, ContactCondition("c", false)))
        val resolved = Variables.resolve(group, values) as ConditionGroup
        assertEquals(22.6, (resolved.conditions.first() as TemperatureCondition).celsius)
        assertEquals(
            LightLevelCondition("l", Comparison.ABOVE, 7.4, vars(VariableSlots.LUX, "n")),
            resolve(LightLevelCondition("l", Comparison.ABOVE, 0.0, vars(VariableSlots.LUX, "n"))),
        )
        assertEquals(
            HumidityCondition("h", Comparison.BELOW, 7, vars(VariableSlots.PERCENT, "n")),
            resolve(HumidityCondition("h", Comparison.BELOW, 60, vars(VariableSlots.PERCENT, "n"))),
        )
        listOf(
            TimeWindowCondition("07:00", "12:00"), WeekdayCondition(Weekday.ALL), DayPhaseCondition(DayPhase.DARK),
            LightStateCondition(TargetType.GROUP, "g", false), MotionStateCondition("m", true), ContactCondition("c", true),
            BrightnessCondition("s", Brightness.BRIGHT),
        ).forEach { assertSame(it, resolve(it)) }
    }

    @Test
    fun `actions take the variable value with boost given in minutes`() {
        val light = LightAction(TargetType.LIGHT, "l", LightCommandDto(on = true, brightness = 10.0, mirek = 300), mapOf(VariableSlots.BRIGHTNESS to "t", VariableSlots.MIREK to "n"))
        assertEquals(LightCommandDto(on = true, brightness = 22.6, mirek = 7), (resolve(light) as LightAction).command)
        val plainLight = LightAction(TargetType.LIGHT, "l", LightCommandDto(on = true, brightness = 10.0, mirek = 300))
        assertEquals(plainLight, resolve(plainLight))
        assertEquals(SceneAction("s", 22.6, vars = vars(VariableSlots.BRIGHTNESS)), resolve(SceneAction("s", null, vars = vars(VariableSlots.BRIGHTNESS))))
        assertEquals(ValveTargetAction("v", 22.6, vars(VariableSlots.CELSIUS)), resolve(ValveTargetAction("v", 20.0, vars(VariableSlots.CELSIUS))))
        assertEquals(
            ValveBoostAction("v", 420, vars(VariableSlots.DURATION_MINUTES, "n")),
            resolve(ValveBoostAction("v", 60, vars(VariableSlots.DURATION_MINUTES, "n"))),
        )
        assertEquals(ValvePositionAction("v", 23, vars(VariableSlots.PERCENT)), resolve(ValvePositionAction("v", 50, vars(VariableSlots.PERCENT))))
        assertEquals(DelayAction(7, vars(VariableSlots.SECONDS, "n")), resolve(DelayAction(1, vars(VariableSlots.SECONDS, "n"))))
        listOf(
            ValveBoostStopAction("v"), ValveStageAction("v", 2), ValveThermostatAction("v"), ValveLockAction("v", true),
            MotionSensorAction("m", false),
        ).forEach { assertSame(it, resolve(it)) }
    }

    @Test
    fun `unknown or invalid variables are dropped and the stored number stays`() {
        val missing = ValveTargetAction("v", 20.0, vars(VariableSlots.CELSIUS, "gone"))
        assertEquals(ValveTargetAction("v", 20.0), resolve(missing))
        val nan = ValveTargetAction("v", 20.0, vars(VariableSlots.CELSIUS, "nan"))
        assertEquals(ValveTargetAction("v", 20.0), Variables.resolve(nan, mapOf("nan" to Double.NaN)))
        val wrongSlot = ValveTargetAction("v", 20.0, vars(VariableSlots.PERCENT))
        assertEquals(wrongSlot, resolve(wrongSlot))
    }

    @Test
    fun `routine resolves cooldown and every branch`() {
        val routine = RoutineDto(
            name = "r",
            triggers = listOf(IntervalTrigger(1, vars(VariableSlots.MINUTES, "n"))),
            conditions = listOf(TemperatureCondition(TemperatureSource.VALVE, "v", Comparison.BELOW, 1.0, vars(VariableSlots.CELSIUS))),
            actions = listOf(DelayAction(1, vars(VariableSlots.SECONDS, "n"))),
            branches = listOf(
                RoutineBranchDto(
                    listOf(ContactTrigger("c", true, 0, vars(VariableSlots.MINUTES, "n"))),
                    listOf(HumidityCondition("h", Comparison.ABOVE, 1, vars(VariableSlots.PERCENT, "n"))),
                ),
            ),
            vars = vars(VariableSlots.COOLDOWN_SECONDS, "n"),
        )
        val resolved = Variables.resolve(routine, values)
        assertEquals(7, resolved.cooldownSeconds)
        assertEquals(7, (resolved.triggers.single() as IntervalTrigger).minutes)
        assertEquals(22.6, (resolved.conditions.single() as TemperatureCondition).celsius)
        assertEquals(7, (resolved.actions.single() as DelayAction).seconds)
        assertEquals(7, (resolved.branches.single().triggers.single() as ContactTrigger).minutes)
        assertEquals(7, (resolved.branches.single().conditions.single() as HumidityCondition).percent)
        assertEquals(setOf("n", "t"), Variables.references(routine))
        assertFalse(Variables.hasUnknown(routine, values))
        assertTrue(Variables.hasUnknown(routine, mapOf("n" to 1.0)))
    }

    @Test
    fun `heating lock resolves delays and conditions`() {
        val lock = HeatingLockDto(
            name = "l",
            conditions = listOf(ConditionGroup(LogicOperator.ALL, listOf(LightLevelCondition("l", Comparison.BELOW, 1.0, vars(VariableSlots.LUX))))),
            vars = mapOf(VariableSlots.DELAY_SECONDS to "n", VariableSlots.RELEASE_DELAY_SECONDS to "t"),
        )
        val resolved = Variables.resolve(lock, values)
        assertEquals(7, resolved.delaySeconds)
        assertEquals(23, resolved.releaseDelaySeconds)
        assertEquals(22.6, ((resolved.conditions.single() as ConditionGroup).conditions.single() as LightLevelCondition).lux)
        assertEquals(setOf("n", "t"), Variables.references(lock))
        assertFalse(Variables.hasUnknown(lock, values))
        assertTrue(Variables.hasUnknown(lock, emptyMap()))
        val unbound = Variables.resolve(lock, emptyMap())
        assertEquals(0, unbound.delaySeconds)
        assertEquals(emptyMap(), unbound.vars)
    }

    @Test
    fun `binding sets and clears a slot`() {
        val trigger: TriggerDto = TemperatureTrigger(TemperatureSource.VALVE, "v", Comparison.BELOW, 18.0)
        val bound = Variables.bind(trigger, VariableSlots.CELSIUS, "t", values) as TemperatureTrigger
        assertEquals(22.6, bound.celsius)
        assertEquals(vars(VariableSlots.CELSIUS), bound.vars)
        val cleared = Variables.bind(bound, VariableSlots.CELSIUS, null, values) as TemperatureTrigger
        assertEquals(22.6, cleared.celsius)
        assertEquals(emptyMap(), cleared.vars)
        val motion = MotionTrigger("m")
        assertSame(motion, Variables.bind(motion, VariableSlots.MINUTES, "n", values))

        val condition: ConditionDto = HumidityCondition("h", Comparison.ABOVE, 50)
        assertEquals(HumidityCondition("h", Comparison.ABOVE, 7, vars(VariableSlots.PERCENT, "n")), Variables.bind(condition, VariableSlots.PERCENT, "n", values))
        val action: ActionDto = ValvePositionAction("v", 50)
        assertEquals(ValvePositionAction("v", 7, vars(VariableSlots.PERCENT, "n")), Variables.bind(action, VariableSlots.PERCENT, "n", values))
        val routine = Variables.bind(RoutineDto(name = "r"), VariableSlots.COOLDOWN_SECONDS, "n", values)
        assertEquals(7, routine.cooldownSeconds)
        assertEquals(RoutineDto(name = "r", cooldownSeconds = 7), Variables.bind(routine, VariableSlots.COOLDOWN_SECONDS, null, values))
        val lock = Variables.bind(HeatingLockDto(name = "l"), VariableSlots.DELAY_SECONDS, "n", values)
        assertEquals(7, lock.delaySeconds)
        assertEquals(emptyMap(), Variables.bind(lock, VariableSlots.DELAY_SECONDS, null, values).vars)
    }

    @Test
    fun `validators report unknown variables and check resolved values`() {
        val routine = RoutineDto(
            name = "r",
            triggers = listOf(IntervalTrigger(5)),
            actions = listOf(ValveTargetAction("v", 20.0, vars(VariableSlots.CELSIUS, "hot"))),
        )
        assertEquals(emptyList(), RoutineValidator.validate(routine, mapOf("hot" to 25.0)))
        assertEquals(
            listOf(RoutineIssue(RoutineIssueCode.VALUE_OUT_OF_RANGE, RoutinePart.ACTION, 0)),
            RoutineValidator.validate(routine, mapOf("hot" to 45.0)),
        )
        assertEquals(listOf(RoutineIssue(RoutineIssueCode.UNKNOWN_VARIABLE, RoutinePart.ROUTINE)), RoutineValidator.validate(routine, emptyMap()))

        val lock = HeatingLockDto(name = "l", conditions = listOf(ContactCondition("c", true)), vars = vars(VariableSlots.DELAY_SECONDS, "d"))
        assertEquals(emptyList(), HeatingLockValidator.validate(lock, mapOf("d" to 60.0)))
        assertEquals(listOf(HeatingLockIssue.DELAY_OUT_OF_RANGE), HeatingLockValidator.validate(lock, mapOf("d" to 99_999.0)))
        assertEquals(listOf(HeatingLockIssue.UNKNOWN_VARIABLE), HeatingLockValidator.validate(lock, emptyMap()))
    }

    @Test
    fun `bindings survive serialization and are optional`() {
        val action = ValveTargetAction("v", 21.0, vars(VariableSlots.CELSIUS))
        val text = ApiJson.encodeToString(ActionDto.serializer(), action)
        assertEquals(action, ApiJson.decodeFromString(ActionDto.serializer(), text))
        assertEquals(ValveTargetAction("v", 21.0), ApiJson.decodeFromString(ActionDto.serializer(), """{"type":"valve_target","address":"v","celsius":21}"""))
    }

    private fun resolve(trigger: TriggerDto) = Variables.resolve(trigger, values)

    private fun resolve(condition: ConditionDto) = Variables.resolve(condition, values)

    private fun resolve(action: ActionDto) = Variables.resolve(action, values)
}
