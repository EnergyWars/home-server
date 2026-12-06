package com.wafflehq.lightdeck.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wafflehq.lightdeck.data.model.ThemeMode
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lib.uicore.topbar.TopBarCollapseSettings
import com.wafflehq.lib.uicore.topbar.TopBarRevealButtonPosition
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: SettingsRepository,
) : ViewModel() {

    val themeMode: StateFlow<ThemeMode> = repository.themeMode
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ThemeMode.SYSTEM
        )

    val topBarSettings: StateFlow<TopBarCollapseSettings> = repository.topBarSettings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = TopBarCollapseSettings()
        )

    val pollIntervalSeconds: StateFlow<Int> = repository.pollIntervalSeconds
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SettingsRepository.POLL_INTERVAL_DEFAULT
        )

    fun onThemeModeSelected(mode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun onPollIntervalSelected(seconds: Int) {
        viewModelScope.launch { repository.setPollIntervalSeconds(seconds) }
    }

    fun onTopBarCollapsibleChanged(collapsible: Boolean) {
        viewModelScope.launch { repository.setTopBarCollapsible(collapsible) }
    }

    fun onShowCollapsedTopBarIconChanged(show: Boolean) {
        viewModelScope.launch { repository.setShowCollapsedTopBarIcon(show) }
    }

    fun onTopBarRevealButtonPositionChanged(position: TopBarRevealButtonPosition) {
        viewModelScope.launch { repository.setTopBarRevealButtonPosition(position) }
    }

    fun onTopBarSwipeHoldMillisChanged(millis: Int) {
        viewModelScope.launch { repository.setTopBarSwipeHoldMillis(millis) }
    }
}
