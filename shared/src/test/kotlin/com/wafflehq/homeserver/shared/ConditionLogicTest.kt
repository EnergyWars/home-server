package com.wafflehq.homeserver.shared

import com.wafflehq.homeserver.shared.heating.ConditionResult
import com.wafflehq.homeserver.shared.heating.ConditionResult.MET
import com.wafflehq.homeserver.shared.heating.ConditionResult.NOT_MET
import com.wafflehq.homeserver.shared.heating.ConditionResult.UNKNOWN
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.ConditionGroup
import com.wafflehq.homeserver.shared.routine.ConditionLogic
import com.wafflehq.homeserver.shared.routine.ContactCondition
import com.wafflehq.homeserver.shared.routine.DayPhase
import com.wafflehq.homeserver.shared.routine.DayPhaseCondition
import com.wafflehq.homeserver.shared.routine.LightAction
import com.wafflehq.homeserver.shared.routine.LogicOperator
import com.wafflehq.homeserver.shared.routine.MotionTrigger
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.routine.RoutineIssue
import com.wafflehq.homeserver.shared.routine.RoutineIssueCode
import com.wafflehq.homeserver.shared.routine.RoutinePart
import com.wafflehq.homeserver.shared.routine.RoutineValidator
import com.wafflehq.homeserver.shared.routine.TargetType
import com.wafflehq.homeserver.shared.routine.TimeWindowCondition
import com.wafflehq.homeserver.shared.util.ApiJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConditionLogicTest {

    private val a = ContactCondition("a", open = true)
    private val b = ContactCondition("b", open = true)
    private val c = ContactCondition("c", open = true)

    private fun evaluate(operator: LogicOperator, vararg results: ConditionResult): ConditionResult {
        val conditions: List<ConditionDto> = results.indices.map { ContactCondition("s$it", open = true) }
        val byId: Map<ConditionDto, ConditionResult> = conditions.zip(results.toList()).toMap()
        return ConditionLogic.evaluate(ConditionGroup(operator, conditions)) { byId.getValue(it) }
    }

    @Test
    fun `all needs every condition`() {
        assertEquals(MET, evaluate(LogicOperator.ALL, MET, MET))
        assertEquals(NOT_MET, evaluate(LogicOperator.ALL, MET, NOT_MET))
        assertEquals(NOT_MET, evaluate(LogicOperator.ALL, UNKNOWN, NOT_MET))
        assertEquals(UNKNOWN, evaluate(LogicOperator.ALL, MET, UNKNOWN))
        assertEquals(MET, evaluate(LogicOperator.ALL))
    }

    @Test
    fun `any needs one condition`() {
        assertEquals(MET, evaluate(LogicOperator.ANY, NOT_MET, MET))
        assertEquals(MET, evaluate(LogicOperator.ANY, UNKNOWN, MET))
        assertEquals(NOT_MET, evaluate(LogicOperator.ANY, NOT_MET, NOT_MET))
        assertEquals(UNKNOWN, evaluate(LogicOperator.ANY, NOT_MET, UNKNOWN))
        assertEquals(NOT_MET, evaluate(LogicOperator.ANY))
    }

    @Test
    fun `none negates any`() {
        assertEquals(MET, evaluate(LogicOperator.NONE, NOT_MET))
        assertEquals(NOT_MET, evaluate(LogicOperator.NONE, MET))
        assertEquals(NOT_MET, evaluate(LogicOperator.NONE, UNKNOWN, MET))
        assertEquals(UNKNOWN, evaluate(LogicOperator.NONE, NOT_MET, UNKNOWN))
        assertEquals(MET, evaluate(LogicOperator.NONE))
    }

    @Test
    fun `evaluation stops at the first decisive result`() {
        val asked = mutableListOf<ConditionDto>()
        val results: Map<ConditionDto, ConditionResult> = mapOf(a to NOT_MET, b to MET, c to MET)
        val anyResult = ConditionLogic.evaluate(ConditionGroup(LogicOperator.ANY, listOf(a, b, c))) { asked += it; results.getValue(it) }
        assertEquals(MET, anyResult)
        assertEquals(listOf<ConditionDto>(a, b), asked)

        asked.clear()
        val allResult = ConditionLogic.evaluate(ConditionGroup(LogicOperator.ALL, listOf(a, b, c))) { asked += it; results.getValue(it) }
        assertEquals(NOT_MET, allResult)
        assertEquals(listOf<ConditionDto>(a), asked)
    }

    @Test
    fun `nested groups combine to complex expressions`() {
        val results: Map<ConditionDto, ConditionResult> = mapOf(a to MET, b to NOT_MET, c to NOT_MET)
        lateinit var resolve: (ConditionDto) -> ConditionResult
        resolve = { condition ->
            if (condition is ConditionGroup) ConditionLogic.evaluate(condition, resolve) else results.getValue(condition)
        }
        val aAndNotBOrC = ConditionGroup(
            LogicOperator.ALL,
            listOf(a, ConditionGroup(LogicOperator.NONE, listOf(ConditionGroup(LogicOperator.ANY, listOf(b, c))))),
        )
        assertEquals(MET, resolve(aAndNotBOrC))
        assertEquals(NOT_MET, resolve(aAndNotBOrC.copy(operator = LogicOperator.NONE)))
    }

    @Test
    fun `leaves and size walk nested groups`() {
        val nested = ConditionGroup(LogicOperator.ANY, listOf(a, ConditionGroup(LogicOperator.ALL, listOf(b, c))))
        assertEquals(listOf<ConditionDto>(a, b, c), ConditionLogic.leaves(listOf(nested)))
        assertEquals(listOf<ConditionDto>(a), ConditionLogic.leaves(listOf(a)))
        assertEquals(5, ConditionLogic.size(nested))
        assertEquals(1, ConditionLogic.size(a))
    }

    @Test
    fun `groups round trip through json`() {
        val routine = RoutineDto(
            name = "Logic",
            triggers = listOf(MotionTrigger("m")),
            conditions = listOf(ConditionGroup(LogicOperator.NONE, listOf(a, ConditionGroup(LogicOperator.ANY, listOf(DayPhaseCondition(DayPhase.DARK)))))),
            actions = listOf(LightAction(TargetType.GROUP, "g", LightCommandDto(on = true))),
        )
        val text = ApiJson.encodeToString(RoutineDto.serializer(), routine)
        assertTrue("\"type\":\"group\"" in text)
        assertEquals(routine, ApiJson.decodeFromString(RoutineDto.serializer(), text))
        val minimal = ApiJson.decodeFromString(ConditionDto.serializer(), """{"type":"group"}""")
        assertEquals(ConditionGroup(), minimal)
    }

    @Test
    fun `validator checks groups recursively`() {
        assertNull(RoutineValidator.conditionIssue(ConditionGroup(LogicOperator.ANY, listOf(a, b))))
        assertEquals(RoutineIssueCode.EMPTY_GROUP, RoutineValidator.conditionIssue(ConditionGroup()))
        assertEquals(
            RoutineIssueCode.EMPTY_GROUP,
            RoutineValidator.conditionIssue(ConditionGroup(LogicOperator.ALL, listOf(a, ConditionGroup(LogicOperator.ANY)))),
        )
        assertEquals(
            RoutineIssueCode.MISSING_REFERENCE,
            RoutineValidator.conditionIssue(ConditionGroup(LogicOperator.ANY, listOf(a, ContactCondition(" ", true)))),
        )
        assertEquals(
            RoutineIssueCode.INVALID_TIME,
            RoutineValidator.conditionIssue(ConditionGroup(LogicOperator.NONE, listOf(TimeWindowCondition("25:00", "07:00")))),
        )
    }

    @Test
    fun `validator limits nesting depth and size`() {
        fun nested(levels: Int): ConditionDto = if (levels == 0) a else ConditionGroup(LogicOperator.ALL, listOf(nested(levels - 1)))
        assertNull(RoutineValidator.conditionIssue(nested(RoutineValidator.MAX_GROUP_DEPTH)))
        assertEquals(RoutineIssueCode.GROUP_TOO_DEEP, RoutineValidator.conditionIssue(nested(RoutineValidator.MAX_GROUP_DEPTH + 1)))
        val atLimit = ConditionGroup(LogicOperator.ANY, List(RoutineValidator.MAX_GROUP_SIZE - 1) { a })
        assertNull(RoutineValidator.conditionIssue(atLimit))
        assertEquals(RoutineIssueCode.TOO_MANY_ENTRIES, RoutineValidator.conditionIssue(atLimit.copy(conditions = atLimit.conditions + b)))
    }

    @Test
    fun `routine validation reports group issues at the condition`() {
        val routine = RoutineDto(
            name = "Logic",
            triggers = listOf(MotionTrigger("m")),
            conditions = listOf(a, ConditionGroup(LogicOperator.ANY)),
            actions = listOf(LightAction(TargetType.GROUP, "g", LightCommandDto(on = true))),
        )
        assertEquals(
            listOf(RoutineIssue(RoutineIssueCode.EMPTY_GROUP, RoutinePart.CONDITION, 1)),
            RoutineValidator.validate(routine),
        )
    }
}
