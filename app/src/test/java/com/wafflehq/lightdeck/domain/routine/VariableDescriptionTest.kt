package com.wafflehq.lightdeck.domain.routine

import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.homeserver.shared.routine.Comparison
import com.wafflehq.homeserver.shared.routine.ConditionGroup
import com.wafflehq.homeserver.shared.routine.IntervalTrigger
import com.wafflehq.homeserver.shared.routine.LogicOperator
import com.wafflehq.homeserver.shared.routine.TemperatureCondition
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import com.wafflehq.homeserver.shared.routine.ValveTargetAction
import com.wafflehq.homeserver.shared.routine.VariableSlots
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.testutil.ServerTestData
import org.junit.Assert.assertEquals
import org.junit.Test

class VariableDescriptionTest {
    private val temp = VariableDto("v1", "temp", 21.0)
    private val refs = RoutineReferences(null, listOf(ServerTestData.valve), variables = listOf(temp))
    private val describer = RoutineDescriber(refs)
    private val address = ServerTestData.VALVE_ADDRESS

    @Test
    fun `references expose variable values and labels`() {
        assertEquals(mapOf("v1" to 21.0), refs.variableValues)
        assertEquals(UiText.Plain("temp"), refs.variableLabel("v1"))
        assertEquals(UiText.Res(R.string.variable_unknown), refs.variableLabel("gone"))
        assertEquals(emptyList<VariableDto>(), RoutineReferences(null, null).variables)
    }

    @Test
    fun `descriptions name the variables in use`() {
        val plain = ValveTargetAction(address, 21.0)
        val bound = plain.copy(vars = mapOf(VariableSlots.CELSIUS to "v1"))
        assertEquals(UiText.Res(R.string.desc_with_variables, describer.action(plain), UiText.Joined(listOf(UiText.Plain("temp")))), describer.action(bound))

        val trigger = IntervalTrigger(5, mapOf(VariableSlots.MINUTES to "gone"))
        assertEquals(
            UiText.Res(R.string.desc_with_variables, describer.trigger(IntervalTrigger(5)), UiText.Joined(listOf(UiText.Res(R.string.variable_unknown)))),
            describer.trigger(trigger),
        )

        val condition = TemperatureCondition(TemperatureSource.VALVE, address, Comparison.BELOW, 21.0)
        assertEquals(R.string.desc_condition_temperature, (describer.condition(condition) as UiText.Res).id)
        val group = ConditionGroup(LogicOperator.ANY, listOf(condition.copy(vars = mapOf(VariableSlots.CELSIUS to "v1")), condition))
        val text = describer.condition(group) as UiText.Res
        assertEquals(R.string.formula_group, text.id)
    }
}
