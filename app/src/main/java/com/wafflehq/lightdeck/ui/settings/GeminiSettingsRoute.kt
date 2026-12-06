package com.wafflehq.lightdeck.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.wafflehq.lightdeck.R
import com.wafflehq.lib.gemini.settings.GeminiSettingsScreen

@Composable
fun GeminiSettingsRoute(
    onBack: () -> Unit,
    viewModel: AppGeminiSettingsViewModel = hiltViewModel(),
) {
    GeminiSettingsScreen(
        viewModel = viewModel,
        onBack = onBack,
        intro = stringResource(R.string.settings_gemini_intro),
    )
}
