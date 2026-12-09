package com.wafflehq.lightdeck.ui.routines

import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.repository.HomeData
import com.wafflehq.lightdeck.data.repository.HomeDataRepository
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.routine.RoutineRunDto
import com.wafflehq.lightdeck.ui.components.ServerViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

@HiltViewModel
class RoutinesViewModel @Inject constructor(
    private val api: HomeServerApi,
    private val repository: HomeDataRepository,
) : ServerViewModel() {

    private val routineState = MutableStateFlow<List<RoutineDto>?>(null)
    val routines: StateFlow<List<RoutineDto>?> = routineState.asStateFlow()
    val data: StateFlow<HomeData> = repository.data

    private val messageState = MutableStateFlow<UiText?>(null)
    val message: StateFlow<UiText?> = messageState.asStateFlow()

    private var runJob: Job? = null

    fun refresh() = launchCall {
        routineState.value = api.routines()
        if (repository.data.value.status == null) repository.tryRefreshAll()
    }

    fun setEnabled(routine: RoutineDto, enabled: Boolean) = launchCall(showBusy = false) {
        val updated = api.updateRoutine(routine.copy(enabled = enabled))
        routineState.value = routineState.value?.map { if (it.id == updated.id) updated else it }
    }

    fun runNow(routine: RoutineDto) {
        runJob?.cancel()
        runJob = launchCall(showBusy = false) {
            val previousRunAt = api.routine(routine.id).lastRunAt
            if (!api.runRoutine(routine.id).started) {
                messageState.value = UiText.Res(R.string.routines_not_started, routine.name)
                return@launchCall
            }
            messageState.value = UiText.Res(R.string.routines_started, routine.name)
            awaitRun(routine.id, previousRunAt)?.let { messageState.value = outcome(routine.name, it) }
        }
    }

    private suspend fun awaitRun(id: String, previousRunAt: String?): RoutineDto? {
        repeat(RUN_POLL_ATTEMPTS) {
            delay(RUN_POLL_MILLIS)
            val current = api.routine(id)
            if (current.lastRunAt != previousRunAt) {
                routineState.value = routineState.value?.map { if (it.id == id) current else it }
                return current
            }
        }
        return null
    }

    private fun outcome(name: String, finished: RoutineDto): UiText =
        if (finished.lastResult == RoutineRunDto.RESULT_OK) {
            UiText.Res(R.string.routines_succeeded, name)
        } else {
            UiText.Res(R.string.routines_failed, name, finished.lastResult.orEmpty())
        }

    fun delete(routine: RoutineDto) = launchCall {
        api.deleteRoutine(routine.id)
        routineState.value = routineState.value?.filterNot { it.id == routine.id }
    }

    fun dismissMessage() {
        messageState.value = null
    }

    companion object {
        const val RUN_POLL_ATTEMPTS = 10
        const val RUN_POLL_MILLIS = 500L
    }
}
