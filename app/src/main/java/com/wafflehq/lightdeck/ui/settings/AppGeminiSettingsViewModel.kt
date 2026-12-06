package com.wafflehq.lightdeck.ui.settings

import com.wafflehq.lib.gemini.GeminiIntegration
import com.wafflehq.lib.gemini.settings.GeminiSettingsViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class AppGeminiSettingsViewModel @Inject constructor(
    gemini: GeminiIntegration
) : GeminiSettingsViewModel(gemini.store, gemini.client, gemini.log)
