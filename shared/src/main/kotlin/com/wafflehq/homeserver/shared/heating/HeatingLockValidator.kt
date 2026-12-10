package com.wafflehq.homeserver.shared.heating

import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.routine.RoutineValidator
import com.wafflehq.homeserver.shared.routine.Variables
import kotlinx.serialization.Serializable

@Serializable
enum class HeatingLockIssue {
    NAME_BLANK,
    NAME_TOO_LONG,
    NO_CONDITION,
    TOO_MANY_ENTRIES,
    INVALID_CONDITION,
    MISSING_VALVE,
    DELAY_OUT_OF_RANGE,
    UNKNOWN_VARIABLE,
}

object HeatingLockValidator {
    const val MAX_CONDITIONS = 16
    const val MAX_VALVES = 32
    const val MAX_DELAY_SECONDS = 3_600

    fun validate(lock: HeatingLockDto, variables: Map<String, Double>): List<HeatingLockIssue> =
        listOfNotNull(HeatingLockIssue.UNKNOWN_VARIABLE.takeIf { Variables.hasUnknown(lock, variables) }) +
            validate(Variables.resolve(lock, variables))

    fun validate(lock: HeatingLockDto): List<HeatingLockIssue> = buildList {
        val name = lock.name.trim()
        if (name.isEmpty()) add(HeatingLockIssue.NAME_BLANK)
        if (name.length > RoutineValidator.MAX_NAME_LENGTH) add(HeatingLockIssue.NAME_TOO_LONG)
        if (lock.conditions.isEmpty()) add(HeatingLockIssue.NO_CONDITION)
        if (lock.conditions.size > MAX_CONDITIONS || lock.valves.size > MAX_VALVES) add(HeatingLockIssue.TOO_MANY_ENTRIES)
        if (lock.conditions.any { RoutineValidator.conditionIssue(it) != null }) add(HeatingLockIssue.INVALID_CONDITION)
        if (lock.valves.any { it.isBlank() }) add(HeatingLockIssue.MISSING_VALVE)
        if (lock.delaySeconds !in 0..MAX_DELAY_SECONDS || lock.releaseDelaySeconds !in 0..MAX_DELAY_SECONDS) {
            add(HeatingLockIssue.DELAY_OUT_OF_RANGE)
        }
    }
}
