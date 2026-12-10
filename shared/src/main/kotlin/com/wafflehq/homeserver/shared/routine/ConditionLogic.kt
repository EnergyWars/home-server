package com.wafflehq.homeserver.shared.routine

import com.wafflehq.homeserver.shared.heating.ConditionResult

object ConditionLogic {
    inline fun evaluate(group: ConditionGroup, result: (ConditionDto) -> ConditionResult): ConditionResult {
        val decisive = if (group.operator == LogicOperator.ALL) ConditionResult.NOT_MET else ConditionResult.MET
        var unknown = false
        for (condition in group.conditions) {
            when (result(condition)) {
                decisive -> return outcome(group.operator, decided = true)
                ConditionResult.UNKNOWN -> unknown = true
                else -> Unit
            }
        }
        return if (unknown) ConditionResult.UNKNOWN else outcome(group.operator, decided = false)
    }

    fun outcome(operator: LogicOperator, decided: Boolean): ConditionResult = when (operator) {
        LogicOperator.ANY -> if (decided) ConditionResult.MET else ConditionResult.NOT_MET
        LogicOperator.ALL, LogicOperator.NONE -> if (decided) ConditionResult.NOT_MET else ConditionResult.MET
    }

    fun leaves(conditions: List<ConditionDto>): List<ConditionDto> =
        conditions.flatMap { if (it is ConditionGroup) leaves(it.conditions) else listOf(it) }

    fun size(condition: ConditionDto): Int =
        if (condition is ConditionGroup) 1 + condition.conditions.sumOf(::size) else 1
}
