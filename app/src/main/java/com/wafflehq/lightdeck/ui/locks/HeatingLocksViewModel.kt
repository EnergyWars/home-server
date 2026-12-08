package com.wafflehq.lightdeck.ui.locks

import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.repository.HomeData
import com.wafflehq.lightdeck.data.repository.HomeDataRepository
import com.wafflehq.lightdeck.data.trv.Thermostat
import com.wafflehq.lightdeck.data.trv.ThermostatDirectory
import com.wafflehq.lightdeck.ui.components.ServerViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

data class HeatingLocksState(val locks: List<HeatingLockDto>? = null, val activeIds: Set<String> = emptySet())

@HiltViewModel
class HeatingLocksViewModel @Inject constructor(
    private val api: HomeServerApi,
    private val repository: HomeDataRepository,
    directory: ThermostatDirectory,
) : ServerViewModel() {

    private val state = MutableStateFlow(HeatingLocksState())
    val uiState: StateFlow<HeatingLocksState> = state.asStateFlow()
    val data: StateFlow<HomeData> = repository.data
    val thermostats: StateFlow<List<Thermostat>> = directory.thermostats

    fun refresh() = launchCall {
        load()
        if (repository.data.value.status == null) repository.tryRefreshAll() else repository.refreshSensors()
    }

    fun setEnabled(lock: HeatingLockDto, enabled: Boolean) = launchCall(showBusy = false) {
        api.updateHeatingLock(lock.copy(enabled = enabled))
        load()
    }

    fun delete(lock: HeatingLockDto) = launchCall {
        api.deleteHeatingLock(lock.id)
        load()
    }

    private suspend fun load() {
        val locks = api.heatingLocks()
        state.value = HeatingLocksState(locks, api.heatingLockStatus().active.map { it.id }.toSet())
    }
}
