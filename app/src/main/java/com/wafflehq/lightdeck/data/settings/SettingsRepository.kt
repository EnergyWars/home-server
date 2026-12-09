package com.wafflehq.lightdeck.data.settings

import com.wafflehq.lightdeck.data.connection.ConnectionMode
import com.wafflehq.lib.settings.topbar.TopBarCollapseSettingsStore
import com.wafflehq.lib.uicore.topbar.TopBarCollapseSettings
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wafflehq.lightdeck.data.model.ThemeMode
import com.wafflehq.lightdeck.domain.dashboard.DashboardLayout
import com.wafflehq.lib.uicore.topbar.TopBarRevealButtonPosition
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.settingsDataStore)

    private val topBarStore = TopBarCollapseSettingsStore(dataStore)

    val themeMode: Flow<ThemeMode> = dataStore.data.map { prefs ->
        ThemeMode.fromName(prefs[THEME_MODE_KEY])
    }

    val pollIntervalSeconds: Flow<Int> = dataStore.data.map { prefs ->
        prefs[POLL_INTERVAL_KEY]?.takeIf { it in POLL_INTERVAL_OPTIONS } ?: POLL_INTERVAL_DEFAULT
    }

    val topBarSettings: Flow<TopBarCollapseSettings> = topBarStore.settings

    val connectionMode: Flow<ConnectionMode> = dataStore.data.map { prefs ->
        ConnectionMode.fromName(prefs[CONNECTION_MODE_KEY])
    }.distinctUntilChanged()

    val dashboardLayout: Flow<DashboardLayout> = dataStore.data.map { prefs ->
        DashboardLayout.decode(prefs[DASHBOARD_LAYOUT_KEY])
    }.distinctUntilChanged()

    suspend fun setDashboardLayout(layout: DashboardLayout) {
        dataStore.edit { it[DASHBOARD_LAYOUT_KEY] = layout.encode() }
    }

    suspend fun setConnectionMode(mode: ConnectionMode) {
        dataStore.edit { it[CONNECTION_MODE_KEY] = mode.name }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { prefs -> prefs[THEME_MODE_KEY] = mode.name }
    }

    suspend fun setPollIntervalSeconds(seconds: Int) {
        require(seconds in POLL_INTERVAL_OPTIONS)
        dataStore.edit { prefs -> prefs[POLL_INTERVAL_KEY] = seconds }
    }

    suspend fun setTopBarCollapsible(collapsible: Boolean) {
        topBarStore.setCollapsible(collapsible)
    }

    suspend fun setShowCollapsedTopBarIcon(show: Boolean) {
        topBarStore.setShowRevealButton(show)
    }

    suspend fun setTopBarRevealButtonPosition(position: TopBarRevealButtonPosition) {
        topBarStore.setRevealButtonPosition(position)
    }

    suspend fun setTopBarSwipeHoldMillis(millis: Int) {
        topBarStore.setSwipeHoldMillis(millis)
    }

    companion object {
        val POLL_INTERVAL_OPTIONS = listOf(2, 5, 10, 30)
        const val POLL_INTERVAL_DEFAULT = 5

        private val THEME_MODE_KEY = stringPreferencesKey("theme_mode")
        private val POLL_INTERVAL_KEY = intPreferencesKey("poll_interval_seconds")
        private val CONNECTION_MODE_KEY = stringPreferencesKey("connection_mode")
        private val DASHBOARD_LAYOUT_KEY = stringPreferencesKey("dashboard_layout")
    }
}
