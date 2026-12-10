package com.wafflehq.lightdeck.ui.variables

import com.wafflehq.homeserver.shared.heating.HeatingLockValidator
import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.homeserver.shared.model.values
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.routine.RoutineValidator
import com.wafflehq.homeserver.shared.routine.Variables
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.repository.HomeDataRepository
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.ui.components.ServerViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import javax.inject.Inject

data class VariablesState(val variables: List<VariableDto>? = null, val usage: Map<String, List<String>> = emptyMap())

@HiltViewModel
class VariablesViewModel @Inject constructor(
    private val api: HomeServerApi,
    private val repository: HomeDataRepository,
) : ServerViewModel() {

    private val state = MutableStateFlow(VariablesState())
    val uiState: StateFlow<VariablesState> = state.asStateFlow()

    private var routines: List<RoutineDto> = emptyList()
    private var locks: List<HeatingLockDto> = emptyList()

    fun refresh() = launchCall { load() }

    fun save(id: String?, name: String, value: Double) {
        val current = state.value.variables ?: return
        val variable = VariableDto(id ?: UUID.randomUUID().toString(), name.trim(), value)
        val next = if (current.any { it.id == variable.id }) current.map { if (it.id == variable.id) variable else it } else current + variable
        store(next)
    }

    fun delete(id: String) {
        val current = state.value.variables ?: return
        store(current.filterNot { it.id == id })
    }

    private fun store(next: List<VariableDto>) = launchCall {
        val conflicts = conflicts(next.values())
        if (conflicts.isNotEmpty()) {
            showError(UiText.Res(R.string.variables_conflict, conflicts.joinToString()))
            return@launchCall
        }
        api.saveVariables(next)
        load()
    }

    private suspend fun load() {
        val variables = api.variables()
        routines = api.routines()
        locks = api.heatingLocks()
        repository.setVariables(variables)
        state.value = VariablesState(variables, variables.associate { it.id to usage(it.id) })
    }

    private fun usage(id: String): List<String> =
        routines.filter { id in Variables.references(it) }.map { it.name } + locks.filter { id in Variables.references(it) }.map { it.name }

    private fun conflicts(values: Map<String, Double>): List<String> =
        routines.filter { routine -> Variables.resolve(routine, values).let { it != routine && RoutineValidator.validate(it).isNotEmpty() } }
            .map { it.name } +
            locks.filter { lock -> Variables.resolve(lock, values).let { it != lock && HeatingLockValidator.validate(it).isNotEmpty() } }
                .map { it.name }
}
