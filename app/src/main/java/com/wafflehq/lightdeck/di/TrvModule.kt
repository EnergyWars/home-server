package com.wafflehq.lightdeck.di

import android.content.Context
import com.wafflehq.lightdeck.data.trv.AndroidTrvRadio
import com.wafflehq.homeserver.core.valve.ShellyValveClient
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.connection.ControlRoute
import com.wafflehq.lightdeck.data.connection.ServerConnectionStore
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.data.trv.DirectThermostatControl
import com.wafflehq.lightdeck.data.trv.GuardedThermostatControl
import com.wafflehq.lightdeck.data.trv.HeatingLockCache
import com.wafflehq.lightdeck.data.trv.HeatingLocks
import com.wafflehq.lightdeck.data.trv.SyncedHeatingLocks
import com.wafflehq.lightdeck.data.trv.RoutedThermostatControl
import com.wafflehq.lightdeck.data.trv.ServerThermostatControl
import com.wafflehq.lightdeck.data.trv.ThermostatClient
import com.wafflehq.lightdeck.data.trv.ThermostatDirectory
import kotlinx.coroutines.CoroutineScope
import com.wafflehq.lightdeck.data.trv.TrvRadio
import com.wafflehq.lightdeck.data.trv.TrvSettingsRepository
import com.wafflehq.lightdeck.data.trv.TrvStatusListener
import com.wafflehq.lightdeck.data.widget.HeatingWidgetController
import com.wafflehq.lightdeck.data.widget.HeatingWidgetHost
import com.wafflehq.lightdeck.data.widget.HeatingWidgetListener
import com.wafflehq.lightdeck.data.widget.HeatingWidgetStore
import com.wafflehq.lightdeck.data.widget.HeatingWidgetTask
import com.wafflehq.lightdeck.data.widget.HeatingWorkScheduler
import com.wafflehq.lightdeck.data.widget.WorkManagerHeatingWorkScheduler
import com.wafflehq.lightdeck.ui.widget.HeatingGlanceWidgets
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object TrvModule {

    @Provides
    @Singleton
    fun provideTrvRadio(@ApplicationContext context: Context): TrvRadio = AndroidTrvRadio(context)

    @Provides
    @Singleton
    fun provideHeatingLocks(@ApplicationContext context: Context, api: HomeServerApi, radio: TrvRadio): HeatingLocks =
        SyncedHeatingLocks(api, HeatingLockCache(context), radio)

    @Provides
    @Singleton
    fun provideThermostatDirectory(
        local: TrvSettingsRepository,
        api: HomeServerApi,
        settings: SettingsRepository,
        servers: ServerConnectionStore,
        @ApplicationScope scope: CoroutineScope,
    ): ThermostatDirectory = ThermostatDirectory(local, api, settings.connectionMode, servers.connection, scope)

    @Provides
    @Singleton
    fun provideThermostatClient(
        radio: TrvRadio,
        api: HomeServerApi,
        directory: ThermostatDirectory,
        listener: TrvStatusListener,
        memory: TrvSettingsRepository,
        locks: HeatingLocks,
    ): ThermostatClient {
        val direct = GuardedThermostatControl(DirectThermostatControl(ShellyValveClient(radio)), locks)
        return ThermostatClient(
            RoutedThermostatControl(
                routes = mapOf(
                    ControlRoute.SERVER to ServerThermostatControl(api, directory::update),
                    ControlRoute.DIRECT to direct,
                ),
                routesFor = directory::routesFor,
            ),
            listener,
            direct,
            memory,
            directory::roomTemperature,
        )
    }

    @Provides
    @Singleton
    fun provideHeatingWidgetStore(@ApplicationContext context: Context): HeatingWidgetStore =
        HeatingWidgetStore(context)

    @Provides
    @Singleton
    fun provideHeatingWidgetHost(@ApplicationContext context: Context): HeatingWidgetHost =
        HeatingGlanceWidgets(context)

    @Provides
    @Singleton
    fun provideHeatingWorkScheduler(@ApplicationContext context: Context): HeatingWorkScheduler =
        WorkManagerHeatingWorkScheduler(context)

    @Provides
    fun provideTrvStatusListener(store: HeatingWidgetStore, host: HeatingWidgetHost): TrvStatusListener =
        HeatingWidgetListener(store, host)

    @Provides
    @Singleton
    fun provideHeatingWidgetController(
        directory: ThermostatDirectory,
        store: HeatingWidgetStore,
        host: HeatingWidgetHost,
        scheduler: HeatingWorkScheduler,
        memory: TrvSettingsRepository,
    ): HeatingWidgetController = HeatingWidgetController(directory, store, host, scheduler, memory)

    @Provides
    fun provideHeatingWidgetTask(
        directory: ThermostatDirectory,
        client: ThermostatClient,
        store: HeatingWidgetStore,
        host: HeatingWidgetHost,
        locks: HeatingLocks,
    ): HeatingWidgetTask = HeatingWidgetTask(directory, client, store, host, locks)

    @Provides
    @Singleton
    fun provideTrvSettingsRepository(@ApplicationContext context: Context): TrvSettingsRepository =
        TrvSettingsRepository(context)
}
