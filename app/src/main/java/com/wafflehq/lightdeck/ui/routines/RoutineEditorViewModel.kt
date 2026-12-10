package com.wafflehq.lightdeck.ui.routines

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.repository.HomeDataRepository
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RoutineAiGenerator
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.homeserver.shared.routine.ActionDto
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.RoutineBranchDto
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.routine.RoutineIssue
import com.wafflehq.homeserver.shared.routine.RoutineValidator
import com.wafflehq.homeserver.shared.routine.TriggerDto
import com.wafflehq.homeserver.shared.routine.Variables
import com.wafflehq.lightdeck.ui.components.ServerViewModel
import com.wafflehq.lib.gemini.GeminiError
import com.wafflehq.lib.gemini.GeminiGateway
import com.wafflehq.lib.gemini.GeminiResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class Section { TRIGGER, ACTION }

data class EditorState(
    val routine: RoutineDto = RoutineDto(name = ""),
    val loaded: Boolean = false,
    val issues: List<RoutineIssue> = emptyList(),
    val saved: Boolean = false,
)

data class AiState(val running: Boolean = false, val error: GeminiError? = null)

@HiltViewModel
class RoutineEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val api: HomeServerApi,
    private val repository: HomeDataRepository,
    private val generator: RoutineAiGenerator,
    gateway: GeminiGateway,
) : ServerViewModel() {

    private val routineId: String? = savedStateHandle.get<String>(ARG_ID)?.takeIf { it != NEW_ID }

    private val state = MutableStateFlow(EditorState(loaded = routineId == null))
    val editor: StateFlow<EditorState> = state.asStateFlow()

    val references: StateFlow<RoutineReferences> = repository.data
        .map { RoutineReferences(it.snapshot, it.valves, it.sensors, it.variables) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, RoutineReferences(null, null))

    val aiConfigured: StateFlow<Boolean> = gateway.isConfigured.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val aiState = MutableStateFlow(AiState())
    val ai: StateFlow<AiState> = aiState.asStateFlow()

    val isNew: Boolean get() = routineId == null

    init {
        launchCall {
            if (repository.data.value.status == null) {
                repository.tryRefreshAll()
            } else {
                repository.refreshSensors()
                repository.refreshVariables()
            }
            routineId?.let { id -> state.update { it.copy(routine = api.routine(id), loaded = true) } }
        }
    }

    fun setName(name: String) = edit { it.copy(name = name.take(RoutineValidator.MAX_NAME_LENGTH)) }

    fun setEnabled(enabled: Boolean) = edit { it.copy(enabled = enabled) }

    fun setCooldown(seconds: Int) = edit { it.copy(cooldownSeconds = seconds.coerceIn(0, RoutineValidator.MAX_COOLDOWN_SECONDS)) }

    fun bindVariable(slot: String, id: String?) = edit { Variables.bind(it, slot, id, references.value.variableValues) }

    fun putTrigger(index: Int?, trigger: TriggerDto) = edit { it.copy(triggers = it.triggers.put(index, trigger)) }

    fun setConditions(branch: Int, conditions: List<ConditionDto>) =
        if (branch == 0) edit { it.copy(conditions = conditions) } else editBranch(branch) { it.copy(conditions = conditions) }

    fun putAction(index: Int?, action: ActionDto) = edit { it.copy(actions = it.actions.put(index, action)) }

    fun remove(section: Section, index: Int) = edit {
        when (section) {
            Section.TRIGGER -> it.copy(triggers = it.triggers.without(index))
            Section.ACTION -> it.copy(actions = it.actions.without(index))
        }
    }

    fun addBranch() = edit { it.copy(branches = it.branches + RoutineBranchDto()) }

    fun removeBranch(branch: Int) = edit { it.copy(branches = it.branches.without(branch - 1)) }

    fun putBranchTrigger(branch: Int, index: Int?, trigger: TriggerDto) =
        editBranch(branch) { it.copy(triggers = it.triggers.put(index, trigger)) }

    fun removeBranchItem(branch: Int, section: Section, index: Int) = editBranch(branch) {
        when (section) {
            Section.TRIGGER -> it.copy(triggers = it.triggers.without(index))
            Section.ACTION -> it
        }
    }

    fun move(index: Int, offset: Int) = edit { routine ->
        val target = index + offset
        if (target !in routine.actions.indices || index !in routine.actions.indices) return@edit routine
        val actions = routine.actions.toMutableList()
        actions.add(target, actions.removeAt(index))
        routine.copy(actions = actions)
    }

    fun save() {
        val routine = state.value.routine.copy(name = state.value.routine.name.trim())
        val issues = RoutineValidator.validate(routine)
        state.update { it.copy(issues = issues) }
        if (issues.isNotEmpty()) {
            showError(UiText.Res(R.string.editor_invalid))
            return
        }
        launchCall {
            val saved = if (routineId == null) api.createRoutine(routine) else api.updateRoutine(routine.copy(id = routineId))
            state.update { it.copy(routine = saved, saved = true) }
        }
    }

    fun generate(description: String) {
        if (description.isBlank() || aiState.value.running) return
        aiState.value = AiState(running = true)
        viewModelScope.launch {
            val data = repository.data.value
            when (val result = generator.generate(description, data.snapshot, data.valves, data.sensors)) {
                is GeminiResult.Success -> {
                    state.update { it.copy(routine = result.value.copy(id = it.routine.id), issues = RoutineValidator.validate(result.value)) }
                    aiState.value = AiState()
                }
                is GeminiResult.Failure -> aiState.value = AiState(error = result.error)
            }
        }
    }

    fun dismissAiError() {
        aiState.update { it.copy(error = null) }
    }

    private fun edit(transform: (RoutineDto) -> RoutineDto) {
        state.update { current ->
            val routine = transform(current.routine)
            current.copy(routine = routine, issues = if (current.issues.isEmpty()) emptyList() else RoutineValidator.validate(routine))
        }
    }

    private fun editBranch(branch: Int, transform: (RoutineBranchDto) -> RoutineBranchDto) = edit { routine ->
        val current = routine.branches.getOrNull(branch - 1) ?: return@edit routine
        routine.copy(branches = routine.branches.put(branch - 1, transform(current)))
    }

    private fun <T> List<T>.put(index: Int?, item: T): List<T> =
        if (index == null || index !in indices) this + item else toMutableList().also { it[index] = item }

    private fun <T> List<T>.without(index: Int): List<T> = filterIndexed { position, _ -> position != index }

    companion object {
        const val ARG_ID = "routineId"
        const val NEW_ID = "new"
    }
}
