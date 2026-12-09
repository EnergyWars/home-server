package com.wafflehq.lightdeck.di

import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.data.widget.WidgetToggleService
import com.wafflehq.lightdeck.data.widget.DashboardWidgetStore
import com.wafflehq.lightdeck.data.history.HistorySync
import com.wafflehq.lightdeck.data.trv.ThermostatDirectory
import com.wafflehq.lightdeck.data.widget.HeatingWidgetController
import com.wafflehq.lightdeck.data.widget.HeatingWidgetStore
import com.wafflehq.lightdeck.data.widget.HeatingWidgetTask
import com.wafflehq.lightdeck.data.widget.HeatingWorkScheduler
import com.wafflehq.lightdeck.data.widget.WidgetRefreshScheduler
import com.wafflehq.lightdeck.data.widget.WidgetRefreshTask
import com.wafflehq.lightdeck.data.widget.WidgetStateStore
import com.wafflehq.lightdeck.data.widget.WidgetToggleController
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface BackgroundEntryPoint {
    fun widgetStateStore(): WidgetStateStore

    fun widgetToggleController(): WidgetToggleController

    fun widgetRefreshTask(): WidgetRefreshTask

    fun widgetRefreshScheduler(): WidgetRefreshScheduler

    fun historySync(): HistorySync

    fun thermostatDirectory(): ThermostatDirectory

    fun heatingWidgetStore(): HeatingWidgetStore

    fun heatingWidgetController(): HeatingWidgetController

    fun heatingWidgetTask(): HeatingWidgetTask

    fun heatingWorkScheduler(): HeatingWorkScheduler

    fun dashboardWidgetStore(): DashboardWidgetStore

    fun widgetToggleService(): WidgetToggleService

    fun settingsRepository(): SettingsRepository
}
