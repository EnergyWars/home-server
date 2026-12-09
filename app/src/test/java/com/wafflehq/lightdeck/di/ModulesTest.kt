package com.wafflehq.lightdeck.di

import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.wafflehq.lightdeck.domain.colortheme.ColorTokenCatalog
import com.wafflehq.lightdeck.testutil.FakeTrvRadio
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ModulesTest {

    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `app module provides the database and repositories`() {
        val database = AppModule.provideDatabase(context)
        assertNotNull(database)
        database.close()
        assertNotNull(AppModule.provideSettingsRepository(context))
        assertNotNull(AppModule.providePresetDao(database))
        assertNotNull(AppModule.provideLightEventDao(database))
        val history = AppModule.provideLightHistoryRepository(AppModule.provideLightEventDao(database), context)
        val store = AppModule.provideWidgetStateStore(context)
        val widgets = AppModule.provideGlanceWidgets(context)
        val refresher = AppModule.provideWidgetRefresher(widgets)
        val dashboardStore = AppModule.provideDashboardWidgetStore(context)
        val dashboardHost = AppModule.provideDashboardWidgetHost(context)
        val observer = AppModule.provideSnapshotObserver(history, store, refresher, dashboardStore, dashboardHost)
        assertNotNull(observer)
        assertSame(widgets, AppModule.provideWidgetPresence(widgets))
        val scheduler = AppModule.provideWidgetRefreshScheduler(context)
        val client = AppModule.provideOkHttpClient()
        val factory = AppModule.provideHueHttpClientFactory(client)
        val settings = AppModule.provideBridgeSettingsRepository(context)
        val servers = AppModule.provideServerConnectionStore(context)
        val api = AppModule.provideHomeServerApi(servers, client)
        val routing = AppModule.provideHueRouting(
            AppModule.provideSettingsRepository(context), servers, settings, api, factory, AppModule.provideRouteState(),
        )
        val source = AppModule.provideHueBridgeApiSource(routing)
        assertNotNull(AppModule.provideBridgePairing(factory, client, settings))
        assertNotNull(AppModule.provideServerProbe(client))
        val service = AppModule.provideWidgetToggleService(source, observer)
        val sync = AppModule.provideHistorySync(source, observer, history)
        assertNotNull(AppModule.provideWidgetToggleController(service, sync, store, refresher, scheduler))
        val directory = TrvModule.provideThermostatDirectory(
            TrvModule.provideTrvSettingsRepository(context), api, AppModule.provideSettingsRepository(context), servers,
            CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        )
        val dashboard = AppModule.provideDashboardWidgetTask(
            api, directory, TrvModule.provideHeatingWidgetStore(context), dashboardStore, dashboardHost,
        )
        assertNotNull(AppModule.provideWidgetRefreshTask(widgets, sync, store, refresher, scheduler, dashboard))
    }

    @Test
    fun `trv module provides the thermostat and heating widget graph`() {
        val radio = FakeTrvRadio()
        val settings = TrvModule.provideTrvSettingsRepository(context)
        val store = TrvModule.provideHeatingWidgetStore(context)
        val host = TrvModule.provideHeatingWidgetHost(context)
        val scheduler = TrvModule.provideHeatingWorkScheduler(context)
        val api = FakeHomeServerApi()
        val directory = TrvModule.provideThermostatDirectory(
            settings, api, AppModule.provideSettingsRepository(context), AppModule.provideServerConnectionStore(context),
            CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        )
        val locks = TrvModule.provideHeatingLocks(context, api, radio)
        val client = TrvModule.provideThermostatClient(radio, api, directory, TrvModule.provideTrvStatusListener(store, host), settings, locks)

        assertNotNull(TrvModule.provideTrvRadio(context))
        assertNotNull(TrvModule.provideHeatingWidgetController(directory, store, host, scheduler, settings))
        assertNotNull(TrvModule.provideHeatingWidgetTask(directory, client, store, host, locks))
    }

    @Test
    fun `color theme module provides the catalog registry and dependent instances`() {
        val registry = ColorThemeModule.provideColorTokenRegistry()
        assertSame(ColorTokenCatalog.registry, registry)

        val store = ColorThemeModule.provideColorOverrideStore(context)
        assertNotNull(store)
        assertNotNull(ColorThemeModule.provideColorThemeExportRepository(store, registry))
    }
}
