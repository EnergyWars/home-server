package com.wafflehq.lightdeck.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lib.uicore.topbar.TopBarCollapseSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class TopBarCollapseViewModel @Inject constructor(
    repository: SettingsRepository,
) : ViewModel() {

    val settings: StateFlow<TopBarCollapseSettings> = repository.topBarSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TopBarCollapseSettings())
}
