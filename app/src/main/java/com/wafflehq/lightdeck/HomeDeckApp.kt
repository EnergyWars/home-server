package com.wafflehq.lightdeck

import android.app.Application
import com.wafflehq.lightdeck.data.history.HistorySyncWorker
import com.wafflehq.lightdeck.data.widget.HeatingWorkScheduler
import com.wafflehq.lightdeck.data.widget.NetworkChangeRefreshCallback
import com.wafflehq.lightdeck.data.widget.ScreenOnRefreshReceiver
import com.wafflehq.lightdeck.data.widget.WidgetRefreshScheduler
import com.wafflehq.lib.gemini.GeminiIntegration
import com.wafflehq.lightdeck.di.ApplicationScope
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class HomeDeckApp : Application() {

    @Inject
    lateinit var widgetRefreshScheduler: WidgetRefreshScheduler

    @Inject
    lateinit var heatingWorkScheduler: HeatingWorkScheduler

    @Inject
    @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        HistorySyncWorker.schedule(this)
        widgetRefreshScheduler.ensureRunning()
        heatingWorkScheduler.schedulePeriodic()
        ScreenOnRefreshReceiver(widgetRefreshScheduler).register(this)
        NetworkChangeRefreshCallback(widgetRefreshScheduler).register(this)
        scope.launch(Dispatchers.IO) { GeminiIntegration.get(this@HomeDeckApp).log.prune() }
    }
}
