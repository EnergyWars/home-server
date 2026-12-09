package com.wafflehq.lightdeck.ui.settings

import com.wafflehq.lib.navigation.settings.SettingsNavRow
import com.wafflehq.lib.navigation.settings.SettingsGroupDivider
import androidx.compose.ui.platform.testTag
import com.wafflehq.lib.settings.topbar.TopBarSettingsGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.model.ThemeMode
import com.wafflehq.lib.navigation.settings.SettingsDropdownField
import com.wafflehq.lib.navigation.settings.SettingsGroup
import com.wafflehq.lib.navigation.settings.SettingsScaffold

@Composable
fun DisplaySettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
    onOpenColors: () -> Unit = {},
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val topBar by viewModel.topBarSettings.collectAsStateWithLifecycle()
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
                SettingsGroupDivider()
                SettingsNavRow(
                    title = stringResource(R.string.settings_row_colors),
                    subtitle = stringResource(R.string.settings_row_colors_sub),
                    onClick = onOpenColors,
                    modifier = Modifier.testTag(DISPLAY_COLORS_TAG),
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

const val DISPLAY_COLORS_TAG = "display_colors"
