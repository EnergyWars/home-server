package com.wafflehq.lightdeck.ui.widget

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.data.trv.ThermostatDirectory
import com.wafflehq.lightdeck.data.widget.HeatingWidgetController
import com.wafflehq.lightdeck.data.widget.HeatingWidgetStore
import com.wafflehq.lightdeck.domain.widget.HeatingWidgetDisplay
import com.wafflehq.lightdeck.ui.heating.HeatingStagePopup
import com.wafflehq.lightdeck.ui.theme.AppThemedContent
import com.wafflehq.lib.settings.colors.ColorOverrideStore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

@AndroidEntryPoint
class HeatingStageActivity : ComponentActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var colorPrefs: ColorOverrideStore
    @Inject lateinit var store: HeatingWidgetStore
    @Inject lateinit var controller: HeatingWidgetController
    @Inject lateinit var directory: ThermostatDirectory

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialThemeMode = runBlocking { settingsRepository.themeMode.first() }
        val displays = flow {
            val configured = directory.selectedNow() != null
            emitAll(store.state.map { HeatingWidgetDisplay.of(configured, it) })
        }
        if (savedInstanceState == null) controller.onRefresh()
        setContent {
            AppThemedContent(
                colorPrefs = colorPrefs,
                themeModeFlow = settingsRepository.themeMode,
                initialThemeMode = initialThemeMode,
            ) {
                val display by displays.collectAsStateWithLifecycle(initialValue = null)
                val shown = display ?: return@AppThemedContent
                HeatingStagePopup(
                    display = shown,
                    onStage = { stage ->
                        lifecycleScope.launch {
                            controller.onStage(stage)
                            finish()
                        }
                    },
                    onRefresh = controller::onRefresh,
                    onDismiss = ::finish,
                )
            }
        }
    }
}
