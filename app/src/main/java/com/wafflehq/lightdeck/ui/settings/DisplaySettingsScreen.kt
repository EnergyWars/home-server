package com.wafflehq.lightdeck.ui.settings

import com.wafflehq.lib.settings.topbar.TopBarSettingsGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.model.ThemeMode
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lib.navigation.settings.SettingsDropdownField
import com.wafflehq.lib.navigation.settings.SettingsGroup
import com.wafflehq.lib.navigation.settings.SettingsScaffold

@Composable
fun DisplaySettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val topBar by viewModel.topBarSettings.collectAsStateWithLifecycle()
    val pollInterval by viewModel.pollIntervalSeconds.collectAsStateWithLifecycle()
    val intervals = SettingsRepository.POLL_INTERVAL_OPTIONS
    val intervalLabels = intervals.map { pluralStringResource(R.plurals.settings_poll_interval_value, it, it) }
    val modes = ThemeMode.entries
    val labels = modes.map { stringResource(it.labelRes) }

    SettingsScaffold(
        title = stringResource(R.string.settings_display_title),
        onBack = onBack,
        backDescription = stringResource(R.string.label_back),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            SettingsGroup(label = stringResource(R.string.settings_group_general)) {
                SettingsDropdownField(
                    label = stringResource(R.string.settings_design_label),
                    value = labels[modes.indexOf(themeMode)],
                    options = labels,
                    selectedIndex = modes.indexOf(themeMode),
                    onSelect = { index -> viewModel.onThemeModeSelected(modes[index]) },
                )
            }
            SettingsGroup(label = stringResource(R.string.settings_group_bridge_sync)) {
                SettingsDropdownField(
                    label = stringResource(R.string.settings_poll_interval_label),
                    value = intervalLabels[intervals.indexOf(pollInterval).coerceAtLeast(0)],
                    options = intervalLabels,
                    selectedIndex = intervals.indexOf(pollInterval).coerceAtLeast(0),
                    onSelect = { index -> viewModel.onPollIntervalSelected(intervals[index]) },
                )
            }
            TopBarSettingsGroup(
                settings = topBar,
                onCollapsibleChange = viewModel::onTopBarCollapsibleChanged,
                onShowRevealButtonChange = viewModel::onShowCollapsedTopBarIconChanged,
                onRevealButtonPositionChange = viewModel::onTopBarRevealButtonPositionChanged,
                onSwipeHoldMillisChange = viewModel::onTopBarSwipeHoldMillisChanged,
            )
        }
    }
}
