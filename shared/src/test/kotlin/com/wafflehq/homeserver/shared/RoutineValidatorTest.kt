package com.wafflehq.homeserver.shared

import com.wafflehq.homeserver.shared.routine.RoutineBranchDto
import com.wafflehq.homeserver.shared.routine.ValveStageAction
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.XyColor
import com.wafflehq.homeserver.shared.routine.ActionDto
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
import com.wafflehq.homeserver.shared.routine.ValveThermostatAction
import com.wafflehq.homeserver.shared.routine.ValveTargetAction
import com.wafflehq.homeserver.shared.routine.WeekdayCondition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoutineValidatorTest {

    private val on = LightAction(TargetType.GROUP, "g1", LightCommandDto(on = true))

    private fun routine(
        triggers: List<TriggerDto> = listOf(MotionTrigger("m1")),
        conditions: List<ConditionDto> = emptyList(),
        actions: List<ActionDto> = listOf(on),
        name: String = "Flur",
        cooldown: Int = 0,
    ) = RoutineDto(name = name, triggers = triggers, conditions = conditions, actions = actions, cooldownSeconds = cooldown)

    private fun codes(routine: RoutineDto) = RoutineValidator.validate(routine).map { it.code }

    @Test
    fun `every variant needs a trigger and reports its own issues`() {
        val candidate = routine().copy(
            branches = listOf(
                RoutineBranchDto(),
                RoutineBranchDto(listOf(MotionTrigger(" ")), listOf(MotionStateCondition("", true))),
            ),
        )

        val issues = RoutineValidator.validate(candidate)

        assertEquals(
            listOf(
                RoutineIssue(RoutineIssueCode.NO_TRIGGER, RoutinePart.ROUTINE, branch = 1),
                RoutineIssue(RoutineIssueCode.MISSING_REFERENCE, RoutinePart.TRIGGER, 0, 2),
                RoutineIssue(RoutineIssueCode.MISSING_REFERENCE, RoutinePart.CONDITION, 0, 2),
            ),
            issues,
        )
        assertEquals("BRANCH[1] ROUTINE: NO_TRIGGER", issues.first().toString())
        assertEquals(3, candidate.allBranches.size)
    }

    @Test
    fun `valid routine has no issues`() {
        val valid = routine(
            triggers = listOf(
                TimeTrigger("07:30"),
                SunTrigger(SunEvent.SUNSET, -30),
                IntervalTrigger(15),
                MotionTrigger("m1"),
                NoMotionTrigger("m1", 5),
                LightLevelTrigger("l1", Comparison.BELOW, 20.0),
                TemperatureTrigger(TemperatureSource.VALVE, "AA:BB", Comparison.ABOVE, 22.0),
                ButtonTrigger("b1", "long_press"),
                LightStateTrigger(TargetType.LIGHT, "x", true),
            ),
            conditions = listOf(
                TimeWindowCondition("22:00", "06:00"),
                WeekdayCondition(setOf(com.wafflehq.homeserver.shared.routine.Weekday.MONDAY)),
                DayPhaseCondition(DayPhase.DARK),
                LightLevelCondition("l1", Comparison.BELOW, 10.0),
                LightStateCondition(TargetType.GROUP, "g1", false),
                MotionStateCondition("m1", true),
                TemperatureCondition(TemperatureSource.HUE_SENSOR, "t1", Comparison.BELOW, 18.0),
            ),
            actions = listOf(
                on,
                SceneAction("s1", 50.0),
                ValveTargetAction("AA:BB", 21.0),
                ValveBoostAction("AA:BB", 600),
                ValveBoostStopAction("AA:BB"),
                MotionSensorAction("m1", false),
                DelayAction(30),
            ),
        )
        assertEquals(emptyList(), RoutineValidator.validate(valid))
    }

    @Test
    fun `routine level issues are reported`() {
        val result = codes(routine(triggers = emptyList(), actions = emptyList(), name = " ", cooldown = -1))
        assertEquals(
            listOf(
                RoutineIssueCode.NAME_BLANK,
                RoutineIssueCode.NO_TRIGGER,
                RoutineIssueCode.NO_ACTION,
                RoutineIssueCode.COOLDOWN_OUT_OF_RANGE,
            ),
            result,
        )
        assertTrue(RoutineIssueCode.NAME_TOO_LONG in codes(routine(name = "x".repeat(81))))
        assertTrue(RoutineIssueCode.TOO_MANY_ENTRIES in codes(routine(actions = List(33) { on })))
    }

    @Test
    fun `trigger issues carry their index`() {
        val issues = RoutineValidator.validate(
            routine(
                triggers = listOf(
                    MotionTrigger("m1"),
                    TimeTrigger("25:00"),
                    TimeTrigger("07:00", emptySet()),
                    SunTrigger(SunEvent.SUNRISE, 500),
                    SunTrigger(SunEvent.SUNRISE, 0, emptySet()),
                    IntervalTrigger(0),
                    MotionTrigger(" "),
                    NoMotionTrigger("m1", -1),
                    LightLevelTrigger("l1", Comparison.ABOVE, -1.0),
                    TemperatureTrigger(TemperatureSource.HUE_SENSOR, "t", Comparison.ABOVE, 99.0),
                    ButtonTrigger("b1", "wiggle"),
                    LightStateTrigger(TargetType.GROUP, "", true),
                ),
            ),
        )
        assertEquals(
            listOf(
                RoutineIssue(RoutineIssueCode.INVALID_TIME, RoutinePart.TRIGGER, 1),
                RoutineIssue(RoutineIssueCode.NO_DAYS, RoutinePart.TRIGGER, 2),
                RoutineIssue(RoutineIssueCode.OFFSET_OUT_OF_RANGE, RoutinePart.TRIGGER, 3),
                RoutineIssue(RoutineIssueCode.NO_DAYS, RoutinePart.TRIGGER, 4),
                RoutineIssue(RoutineIssueCode.INTERVAL_OUT_OF_RANGE, RoutinePart.TRIGGER, 5),
                RoutineIssue(RoutineIssueCode.MISSING_REFERENCE, RoutinePart.TRIGGER, 6),
                RoutineIssue(RoutineIssueCode.MINUTES_OUT_OF_RANGE, RoutinePart.TRIGGER, 7),
                RoutineIssue(RoutineIssueCode.VALUE_OUT_OF_RANGE, RoutinePart.TRIGGER, 8),
                RoutineIssue(RoutineIssueCode.VALUE_OUT_OF_RANGE, RoutinePart.TRIGGER, 9),
                RoutineIssue(RoutineIssueCode.UNKNOWN_BUTTON_EVENT, RoutinePart.TRIGGER, 10),
                RoutineIssue(RoutineIssueCode.MISSING_REFERENCE, RoutinePart.TRIGGER, 11),
            ),
            issues,
        )
        assertEquals("TRIGGER[1]: INVALID_TIME", issues.first().toString())
    }

    @Test
    fun `condition issues are reported`() {
        val issues = codes(
            routine(
                conditions = listOf(
                    TimeWindowCondition("aa", "06:00"),
                    TimeWindowCondition("06:00", "6"),
                    WeekdayCondition(emptySet()),
                    LightLevelCondition("", Comparison.BELOW, 1.0),
                    LightLevelCondition("l", Comparison.BELOW, 200_000.0),
                    LightStateCondition(TargetType.LIGHT, "", true),
                    MotionStateCondition("", true),
                    TemperatureCondition(TemperatureSource.VALVE, "v", Comparison.BELOW, -50.0),
                ),
            ),
        )
        assertEquals(
            listOf(
                RoutineIssueCode.INVALID_TIME,
                RoutineIssueCode.INVALID_TIME,
                RoutineIssueCode.NO_DAYS,
                RoutineIssueCode.MISSING_REFERENCE,
                RoutineIssueCode.VALUE_OUT_OF_RANGE,
                RoutineIssueCode.MISSING_REFERENCE,
                RoutineIssueCode.MISSING_REFERENCE,
                RoutineIssueCode.VALUE_OUT_OF_RANGE,
            ),
            issues,
        )
    }

    @Test
    fun `action issues are reported`() {
        val issues = codes(
            routine(
                actions = listOf(
                    LightAction(TargetType.LIGHT, "l", LightCommandDto()),
                    SceneAction("s", 120.0),
                    SceneAction(""),
                    ValveTargetAction("v", 40.0),
                    ValveBoostAction("v", 0),
                    ValveBoostStopAction(""),
                    MotionSensorAction("", true),
                    DelayAction(0),
                ),
            ),
        )
        assertEquals(
            listOf(
                RoutineIssueCode.EMPTY_LIGHT_COMMAND,
                RoutineIssueCode.VALUE_OUT_OF_RANGE,
                RoutineIssueCode.MISSING_REFERENCE,
                RoutineIssueCode.VALUE_OUT_OF_RANGE,
                RoutineIssueCode.VALUE_OUT_OF_RANGE,
                RoutineIssueCode.MISSING_REFERENCE,
                RoutineIssueCode.MISSING_REFERENCE,
                RoutineIssueCode.DELAY_OUT_OF_RANGE,
            ),
            issues,
        )
    }

    @Test
    fun `valve stage actions are checked`() {
        assertEquals(emptyList(), codes(routine(actions = listOf(ValveStageAction("v", 0), ValveStageAction("v", 5)))))
        assertEquals(
            listOf(RoutineIssueCode.VALUE_OUT_OF_RANGE, RoutineIssueCode.VALUE_OUT_OF_RANGE, RoutineIssueCode.MISSING_REFERENCE),
            codes(routine(actions = listOf(ValveStageAction("v", 6), ValveStageAction("v", -1), ValveStageAction("", 1)))),
        )
    }

    @Test
    fun `valve position and lock actions are checked`() {
        val valid = codes(
            routine(
                actions = listOf(
                    ValvePositionAction("v", 0),
                    ValvePositionAction("v", 100),
                    ValveThermostatAction("v"),
                    ValveLockAction("v", true),
                ),
            ),
        )
        assertEquals(emptyList(), valid)
        val invalid = codes(
            routine(
                actions = listOf(
                    ValvePositionAction("v", 101),
                    ValvePositionAction("v", -1),
                    ValvePositionAction("", 10),
                    ValveThermostatAction(""),
                    ValveLockAction("", false),
                ),
            ),
        )
        assertEquals(
            listOf(
                RoutineIssueCode.VALUE_OUT_OF_RANGE,
                RoutineIssueCode.VALUE_OUT_OF_RANGE,
                RoutineIssueCode.MISSING_REFERENCE,
                RoutineIssueCode.MISSING_REFERENCE,
                RoutineIssueCode.MISSING_REFERENCE,
            ),
            invalid,
        )
    }

    @Test
    fun `light command ranges are checked`() {
        val out = RoutineIssueCode.VALUE_OUT_OF_RANGE
        assertNull(RoutineValidator.lightCommandIssue(LightCommandDto(on = false, transitionMs = 400)))
        assertEquals(out, RoutineValidator.lightCommandIssue(LightCommandDto(brightness = 101.0)))
        assertEquals(out, RoutineValidator.lightCommandIssue(LightCommandDto(brightnessDelta = -101.0)))
        assertEquals(out, RoutineValidator.lightCommandIssue(LightCommandDto(mirek = 10)))
        assertEquals(out, RoutineValidator.lightCommandIssue(LightCommandDto(xy = XyColor(1.2, 0.3))))
        assertEquals(out, RoutineValidator.lightCommandIssue(LightCommandDto(xy = XyColor(0.2, -0.3))))
        assertEquals(out, RoutineValidator.lightCommandIssue(LightCommandDto(gradient = listOf(XyColor(0.2, 2.0)))))
        assertEquals(out, RoutineValidator.lightCommandIssue(LightCommandDto(on = true, transitionMs = -1)))
        assertEquals(out, RoutineValidator.lightCommandIssue(LightCommandDto(dynamicsSpeed = 2.0)))
    }
}
