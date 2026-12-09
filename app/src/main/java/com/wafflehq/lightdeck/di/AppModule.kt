package com.wafflehq.lightdeck.di

import com.wafflehq.lightdeck.ui.widget.DashboardGlanceWidgets
import com.wafflehq.lightdeck.data.widget.HeatingWidgetStore
import com.wafflehq.lightdeck.data.widget.DashboardSnapshotObserver
import com.wafflehq.lightdeck.data.widget.DashboardWidgetTask
import com.wafflehq.lightdeck.data.widget.DashboardWidgetHost
import com.wafflehq.lightdeck.data.widget.DashboardWidgetStore
import android.content.Context
import androidx.room.Room
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.db.AppDatabase
import com.wafflehq.lightdeck.data.db.AppMigrations
import com.wafflehq.lightdeck.data.db.LightEventDao
import com.wafflehq.lightdeck.data.db.PresetDao
import com.wafflehq.lightdeck.data.history.AndroidLightSwitchNotifier
import com.wafflehq.lightdeck.data.history.CompositeSnapshotObserver
import com.wafflehq.lightdeck.data.history.HistorySync
import com.wafflehq.lightdeck.data.history.LightHistoryRepository
import com.wafflehq.lightdeck.data.history.SnapshotObserver
import com.wafflehq.lightdeck.data.widget.WidgetPresence
import com.wafflehq.lightdeck.data.widget.WidgetRefreshScheduler
import com.wafflehq.lightdeck.data.widget.WidgetRefreshTask
import com.wafflehq.lightdeck.data.widget.WidgetRefresher
import com.wafflehq.lightdeck.data.widget.WidgetSnapshotObserver
import com.wafflehq.lightdeck.data.widget.WidgetStateStore
import com.wafflehq.lightdeck.data.widget.WidgetToggleController
import com.wafflehq.lightdeck.data.widget.WidgetToggleService
import com.wafflehq.lightdeck.data.widget.WorkManagerWidgetRefreshScheduler
import com.wafflehq.lightdeck.ui.widget.GlanceWidgets
import com.wafflehq.homeserver.core.hue.HueDiscoveryClient
import com.wafflehq.homeserver.core.hue.HueHttpClientFactory
import com.wafflehq.homeserver.core.hue.HuePairingClient
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.api.HttpHomeServerApi
import com.wafflehq.lightdeck.data.api.HttpServerProbe
import com.wafflehq.lightdeck.data.api.ServerProbe
import com.wafflehq.lightdeck.data.connection.HueRouting
import com.wafflehq.lightdeck.data.connection.RouteState
import com.wafflehq.lightdeck.data.connection.ServerConnectionStore
import com.wafflehq.lightdeck.data.hue.DirectHueGateway
import com.wafflehq.lightdeck.data.hue.HueBridgeApiSource
import com.wafflehq.lightdeck.data.hue.ServerHueGateway
import com.wafflehq.lightdeck.data.repository.HomeDataRepository
import com.wafflehq.lightdeck.data.sensor.SensorRegistry
import com.wafflehq.lightdeck.data.trv.ThermostatDirectory
import com.wafflehq.lightdeck.data.repository.BridgePairing
import com.wafflehq.lightdeck.data.repository.BridgePairingService
import com.wafflehq.lightdeck.data.repository.HomeRepository
import com.wafflehq.lightdeck.data.repository.PresetRepository
import com.wafflehq.lightdeck.data.security.AesGcmSecretCipher
import com.wafflehq.lightdeck.data.security.AndroidKeystoreKeyProvider
import com.wafflehq.lightdeck.data.settings.BridgeSettingsRepository
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.domain.preset.DefaultPresetNames
import com.wafflehq.lib.gemini.GeminiGateway
import com.wafflehq.lightdeck.domain.routine.RoutineAiGenerator
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .addMigrations(*AppMigrations)
            .build()

    @Provides
    fun providePresetDao(database: AppDatabase): PresetDao = database.presetDao()

    @Provides
    fun provideLightEventDao(database: AppDatabase): LightEventDao = database.lightEventDao()

    @Provides
    @Singleton
    fun providePresetRepository(dao: PresetDao, @ApplicationContext context: Context): PresetRepository =
        PresetRepository(dao) {
            DefaultPresetNames(
                bright = context.getString(R.string.preset_default_bright),
                warm = context.getString(R.string.preset_default_warm),
                dimmed = context.getString(R.string.preset_default_dimmed),
                evening = context.getString(R.string.preset_default_evening),
            )
        }

    @Provides
    @Singleton
    fun provideSettingsRepository(@ApplicationContext context: Context): SettingsRepository =
        SettingsRepository(context)

    @Provides
    @Singleton
    fun provideBridgeSettingsRepository(@ApplicationContext context: Context): BridgeSettingsRepository =
        BridgeSettingsRepository(context, AesGcmSecretCipher(AndroidKeystoreKeyProvider()))

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    @Provides
    @Singleton
    fun provideHueHttpClientFactory(client: OkHttpClient): HueHttpClientFactory = HueHttpClientFactory(client)

    @Provides
    @Singleton
    fun provideServerConnectionStore(@ApplicationContext context: Context): ServerConnectionStore =
        ServerConnectionStore(context, AesGcmSecretCipher(AndroidKeystoreKeyProvider()))

    @Provides
    @Singleton
    fun provideHomeServerApi(store: ServerConnectionStore, client: OkHttpClient): HomeServerApi =
        HttpHomeServerApi(
            { store.current() },
            client.newBuilder()
                .callTimeout(SERVER_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(SERVER_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build(),
        )

    @Provides
    fun provideServerProbe(client: OkHttpClient): ServerProbe = HttpServerProbe(client)

    @Provides
    @Singleton
    fun provideRouteState(): RouteState = RouteState()

    @Provides
    @Singleton
    fun provideHueRouting(
        settings: SettingsRepository,
        servers: ServerConnectionStore,
        bridges: BridgeSettingsRepository,
        api: HomeServerApi,
        factory: HueHttpClientFactory,
        state: RouteState,
    ): HueRouting = HueRouting(
        modes = settings.connectionMode,
        servers = servers.connection,
        bridges = bridges.connection,
        serverGateway = { ServerHueGateway(api) },
        directGateway = { DirectHueGateway.create(it, factory) },
        state = state,
    )

    @Provides
    fun provideHueBridgeApiSource(routing: HueRouting): HueBridgeApiSource = routing

    @Provides
    @Singleton
    fun provideBridgePairing(
        factory: HueHttpClientFactory,
        client: OkHttpClient,
        settings: BridgeSettingsRepository,
    ): BridgePairing = BridgePairingService(
        pairingClient = HuePairingClient(factory),
        discoveryClient = HueDiscoveryClient(client),
        settings = settings,
    )

    @Provides
    @Singleton
    fun provideHomeDataRepository(
        home: HomeRepository,
        directory: ThermostatDirectory,
        api: HomeServerApi,
        @ApplicationScope scope: CoroutineScope,
        sensors: SensorRegistry,
    ): HomeDataRepository = HomeDataRepository(home, directory, api, scope, sensors)

    @Provides
    @Singleton
    fun provideSensorRegistry(@ApplicationContext context: Context): SensorRegistry = SensorRegistry(context)

    @Provides
    @Singleton
    fun provideLightHistoryRepository(dao: LightEventDao, @ApplicationContext context: Context): LightHistoryRepository =
        LightHistoryRepository(dao, notifier = AndroidLightSwitchNotifier(context))

    @Provides
    @Singleton
    fun provideWidgetStateStore(@ApplicationContext context: Context): WidgetStateStore = WidgetStateStore(context)

    @Provides
    @Singleton
    fun provideDashboardWidgetStore(@ApplicationContext context: Context): DashboardWidgetStore =
        DashboardWidgetStore(context)

    @Provides
    @Singleton
    fun provideDashboardWidgetHost(@ApplicationContext context: Context): DashboardWidgetHost =
        DashboardGlanceWidgets(context)

    @Provides
    fun provideDashboardWidgetTask(
        api: HomeServerApi,
        directory: ThermostatDirectory,
        heating: HeatingWidgetStore,
        store: DashboardWidgetStore,
        host: DashboardWidgetHost,
    ): DashboardWidgetTask = DashboardWidgetTask(api, directory, heating, store, host)

    @Provides
    @Singleton
    fun provideGlanceWidgets(@ApplicationContext context: Context): GlanceWidgets = GlanceWidgets(context)

    @Provides
    fun provideWidgetRefresher(widgets: GlanceWidgets): WidgetRefresher = widgets

    @Provides
    fun provideWidgetPresence(widgets: GlanceWidgets): WidgetPresence = widgets

    @Provides
    @Singleton
    fun provideWidgetRefreshScheduler(@ApplicationContext context: Context): WidgetRefreshScheduler =
        WorkManagerWidgetRefreshScheduler(context)

    @Provides
    @Singleton
    fun provideSnapshotObserver(
        history: LightHistoryRepository,
        store: WidgetStateStore,
        refresher: WidgetRefresher,
        dashboardStore: DashboardWidgetStore,
        dashboardHost: DashboardWidgetHost,
    ): SnapshotObserver = CompositeSnapshotObserver(
        listOf(history, WidgetSnapshotObserver(store, refresher), DashboardSnapshotObserver(dashboardStore, dashboardHost)),
    )

    @Provides
    @Singleton
    fun provideHomeRepository(
        source: HueBridgeApiSource,
        presets: PresetRepository,
        observer: SnapshotObserver,
        @ApplicationScope scope: CoroutineScope,
    ): HomeRepository = HomeRepository(source, presets, scope, observer)

    @Provides
    @Singleton
    fun provideWidgetToggleService(
        source: HueBridgeApiSource,
        observer: SnapshotObserver,
    ): WidgetToggleService = WidgetToggleService(source, observer)

    @Provides
    @Singleton
    fun provideWidgetToggleController(
        service: WidgetToggleService,
        sync: HistorySync,
        store: WidgetStateStore,
        refresher: WidgetRefresher,
        scheduler: WidgetRefreshScheduler,
    ): WidgetToggleController = WidgetToggleController(service, sync, store, refresher, scheduler)

    @Provides
    fun provideWidgetRefreshTask(
        presence: WidgetPresence,
        sync: HistorySync,
        store: WidgetStateStore,
        refresher: WidgetRefresher,
        scheduler: WidgetRefreshScheduler,
        dashboard: DashboardWidgetTask,
    ): WidgetRefreshTask =
        WidgetRefreshTask(presence, sync, store, refresher, scheduler, readings = dashboard::refresh)

    @Provides
    @Singleton
    fun provideHistorySync(
        source: HueBridgeApiSource,
        observer: SnapshotObserver,
        history: LightHistoryRepository,
    ): HistorySync = HistorySync(source, observer, history)

    @Provides
    fun provideRoutineAiGenerator(gateway: GeminiGateway): RoutineAiGenerator = RoutineAiGenerator(gateway)

    private const val CONNECT_TIMEOUT_SECONDS = 5L
    private const val READ_TIMEOUT_SECONDS = 10L
    private const val CALL_TIMEOUT_SECONDS = 15L
    private const val SERVER_CALL_TIMEOUT_SECONDS = 60L
}
