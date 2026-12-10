package com.wafflehq.homeserver.server.variables

import com.wafflehq.homeserver.server.heating.HeatingLockService
import com.wafflehq.homeserver.server.persistence.RoutineRepository
import com.wafflehq.homeserver.server.persistence.VariableRepository
import com.wafflehq.homeserver.server.routine.RoutineEngine
import com.wafflehq.homeserver.shared.heating.HeatingLockValidator
import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.homeserver.shared.model.VariableValidator
import com.wafflehq.homeserver.shared.model.values
import com.wafflehq.homeserver.shared.routine.RoutineValidator
import com.wafflehq.homeserver.shared.routine.Variables
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface VariableSaveResult {
    data class Saved(val variables: List<VariableDto>) : VariableSaveResult

    data class Invalid(val details: List<String>) : VariableSaveResult
}

class VariableService(
    private val repository: VariableRepository,
    private val routines: RoutineRepository,
    private val locks: HeatingLockService,
    private val engine: RoutineEngine,
) {
    private val mutex = Mutex()

    @Volatile private var variables: List<VariableDto> = emptyList()

    suspend fun load() {
        variables = repository.load()
    }

    fun all(): List<VariableDto> = variables

    suspend fun <T> withValues(block: suspend (Map<String, Double>) -> T): T = mutex.withLock { block(variables.values()) }

    suspend fun save(next: List<VariableDto>): VariableSaveResult = mutex.withLock {
        val cleaned = next.map { it.copy(id = it.id.trim(), name = it.name.trim()) }
        val issues = VariableValidator.validate(cleaned)
        if (issues.isNotEmpty()) return@withLock VariableSaveResult.Invalid(issues.map { it.name })
        val values = cleaned.values()
        val changedRoutines = routines.all().mapNotNull { routine -> Variables.resolve(routine, values).takeIf { it != routine } }
        val changedLocks = locks.all().mapNotNull { lock -> Variables.resolve(lock, values).takeIf { it != lock } }
        val problems = changedRoutines.flatMap { routine -> RoutineValidator.validate(routine).map { "$ROUTINE ${routine.name}: $it" } } +
            changedLocks.flatMap { lock -> HeatingLockValidator.validate(lock).map { "$LOCK ${lock.name}: $it" } }
        if (problems.isNotEmpty()) return@withLock VariableSaveResult.Invalid(problems)
        repository.save(cleaned)
        variables = cleaned
        changedRoutines.forEach { routines.update(it.id, it) }
        changedLocks.forEach { locks.update(it.id, it) }
        if (changedRoutines.isNotEmpty()) engine.reload()
        VariableSaveResult.Saved(cleaned)
    }

    private companion object {
        const val ROUTINE = "routine"
        const val LOCK = "heating lock"
    }
}
