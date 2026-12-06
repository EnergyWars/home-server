package com.wafflehq.lightdeck.ui.routines

import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.repository.HomeData
import com.wafflehq.lightdeck.data.repository.HomeDataRepository
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.lightdeck.ui.components.ServerViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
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

    fun refresh() = launchCall {
        routineState.value = api.routines()
        if (repository.data.value.status == null) repository.tryRefreshAll()
    }

    fun setEnabled(routine: RoutineDto, enabled: Boolean) = launchCall(showBusy = false) {
        val updated = api.updateRoutine(routine.copy(enabled = enabled))
        routineState.value = routineState.value?.map { if (it.id == updated.id) updated else it }
    }

    fun runNow(routine: RoutineDto) = launchCall {
        val result = api.runRoutine(routine.id)
        messageState.value = UiText.Res(if (result.started) R.string.routines_started else R.string.routines_not_started, routine.name)
    }

    fun delete(routine: RoutineDto) = launchCall {
        api.deleteRoutine(routine.id)
        routineState.value = routineState.value?.filterNot { it.id == routine.id }
    }

    fun dismissMessage() {
        messageState.value = null
    }
}
