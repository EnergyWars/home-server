package com.wafflehq.lightdeck.ui.lights

import com.wafflehq.lightdeck.data.repository.HomeData
import com.wafflehq.lightdeck.data.repository.HomeDataRepository
import com.wafflehq.lightdeck.domain.light.LightTarget
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.routine.TargetType
import com.wafflehq.lightdeck.ui.components.ServerViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class LightsViewModel @Inject constructor(
    private val repository: HomeDataRepository,
) : ServerViewModel() {

    val data: StateFlow<HomeData> = repository.data

    init {
        refresh()
    }

    fun refresh() = launchCall { repository.refreshAll() }

    fun send(target: LightTarget, command: LightCommandDto) = launchCall(showBusy = false) {
        if (target.type == TargetType.LIGHT) repository.setLight(target.id, command) else repository.setGroup(target.id, command)
    }

    fun recallScene(id: String) = launchCall { repository.recallScene(id) }
}
