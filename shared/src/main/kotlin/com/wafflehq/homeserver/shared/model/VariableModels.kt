package com.wafflehq.homeserver.shared.model

import kotlinx.serialization.Serializable

@Serializable
data class VariableDto(val id: String, val name: String, val value: Double)

@Serializable
enum class VariableIssue { ID_INVALID, NAME_BLANK, NAME_TOO_LONG, DUPLICATE_ID, DUPLICATE_NAME, VALUE_INVALID, TOO_MANY }

object VariableValidator {
    const val MAX_NAME_LENGTH = 40
    const val MAX_ID_LENGTH = 64
    const val MAX_VARIABLES = 100
    const val MAX_ABS_VALUE = 1_000_000.0

    fun validate(variables: List<VariableDto>): List<VariableIssue> = buildList {
        if (variables.size > MAX_VARIABLES) add(VariableIssue.TOO_MANY)
        variables.forEach { variable ->
            if (variable.id.isBlank() || variable.id.length > MAX_ID_LENGTH) add(VariableIssue.ID_INVALID)
            val name = variable.name.trim()
            if (name.isEmpty()) add(VariableIssue.NAME_BLANK)
            if (name.length > MAX_NAME_LENGTH) add(VariableIssue.NAME_TOO_LONG)
            if (!variable.value.isFinite() || kotlin.math.abs(variable.value) > MAX_ABS_VALUE) add(VariableIssue.VALUE_INVALID)
        }
        if (variables.map { it.id }.toSet().size != variables.size) add(VariableIssue.DUPLICATE_ID)
        if (variables.map { it.name.trim().lowercase() }.toSet().size != variables.size) add(VariableIssue.DUPLICATE_NAME)
    }.distinct()
}

fun List<VariableDto>.values(): Map<String, Double> = associate { it.id to it.value }
