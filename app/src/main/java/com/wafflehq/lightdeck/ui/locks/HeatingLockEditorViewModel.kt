package com.wafflehq.lightdeck.ui.locks

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.wafflehq.homeserver.shared.heating.HeatingLockIssue
import com.wafflehq.homeserver.shared.heating.HeatingLockValidator
import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.ContactCondition
import com.wafflehq.homeserver.shared.routine.RoutineValidator
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.repository.HomeDataRepository
import com.wafflehq.lightdeck.data.trv.Thermostat
import com.wafflehq.lightdeck.data.trv.ThermostatDirectory
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RefKind
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.lightdeck.ui.components.ServerViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

data class LockEditorState(
    val lock: HeatingLockDto = HeatingLockDto(name = "", conditions = emptyList()),
    val allThermostats: Boolean = true,
    val loaded: Boolean = false,
    val issues: List<HeatingLockIssue> = emptyList(),
    val saved: Boolean = false,
)

@HiltViewModel
class HeatingLockEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val api: HomeServerApi,
    private val repository: HomeDataRepository,
    directory: ThermostatDirectory,
) : ServerViewModel() {

    private val lockId: String? = savedStateHandle.get<String>(ARG_ID)?.takeIf { it != NEW_ID }

    private val state = MutableStateFlow(LockEditorState())
    val editor: StateFlow<LockEditorState> = state.asStateFlow()

    val references: StateFlow<RoutineReferences> = repository.data
        .map { RoutineReferences(it.snapshot, it.valves, it.sensors) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, RoutineReferences(null, null))

    val thermostats: StateFlow<List<Thermostat>> = directory.thermostats

    val isNew: Boolean get() = lockId == null

    init {
        launchCall {
            if (repository.data.value.status == null) repository.tryRefreshAll() else repository.refreshSensors()
            if (lockId == null) {
                prefill()
            } else {
                val lock = api.heatingLocks().firstOrNull { it.id == lockId }
                if (lock == null) {
                    showError(UiText.Res(R.string.error_not_found))
                } else {
                    state.value = LockEditorState(lock, allThermostats = lock.valves.isEmpty(), loaded = true)
                }
            }
        }
    }

    fun setName(name: String) = edit { it.copy(name = name.take(RoutineValidator.MAX_NAME_LENGTH)) }

    fun update(transform: (HeatingLockDto) -> HeatingLockDto) = edit(transform)

    fun putCondition(index: Int?, condition: ConditionDto) = edit {
        val conditions = if (index == null || index !in it.conditions.indices) {
            it.conditions + condition
        } else {
            it.conditions.toMutableList().also { list -> list[index] = condition }
        }
        it.copy(conditions = conditions)
    }

    fun removeCondition(index: Int) = edit { it.copy(conditions = it.conditions.filterIndexed { position, _ -> position != index }) }

    fun setAllThermostats(all: Boolean) {
        state.update { it.copy(allThermostats = all) }
    }

    fun toggleThermostat(address: String, selected: Boolean) = edit { lock ->
        val others = lock.valves.filterNot { it.equals(address, ignoreCase = true) }
        lock.copy(valves = if (selected) others + address else others)
    }

    fun save() {
        val current = state.value
        val lock = current.lock.copy(
            name = current.lock.name.trim(),
            valves = if (current.allThermostats) emptyList() else current.lock.valves,
        )
        val issues = HeatingLockValidator.validate(lock) +
            listOfNotNull(HeatingLockIssue.MISSING_VALVE.takeIf { !current.allThermostats && lock.valves.isEmpty() })
        state.update { it.copy(issues = issues.distinct()) }
        if (issues.isNotEmpty()) {
            showError(UiText.Res(R.string.lock_invalid))
            return
        }
        launchCall {
            if (lockId == null) api.createHeatingLock(lock) else api.updateHeatingLock(lock.copy(id = lockId))
            state.update { it.copy(saved = true) }
        }
    }

    private fun prefill() {
        val refs = RoutineReferences(null, null, repository.data.value.sensors)
        val conditions = listOfNotNull(refs.options(RefKind.CONTACT).firstOrNull()?.let { ContactCondition(it.id, open = true) })
        state.update { it.copy(lock = it.lock.copy(conditions = conditions), loaded = true) }
    }

    private fun edit(transform: (HeatingLockDto) -> HeatingLockDto) {
        state.update { it.copy(lock = transform(it.lock), issues = emptyList()) }
    }

    companion object {
        const val ARG_ID = "lockId"
        const val NEW_ID = "new"
    }
}
