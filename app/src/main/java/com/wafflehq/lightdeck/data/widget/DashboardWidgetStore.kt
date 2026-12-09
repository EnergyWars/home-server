package com.wafflehq.lightdeck.data.widget

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.lightdeck.domain.dashboard.DashboardItem
import com.wafflehq.lightdeck.domain.widget.DashboardWidgetState
import com.wafflehq.lightdeck.domain.widget.WidgetClimate
import com.wafflehq.lightdeck.domain.widget.WidgetRoom
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val Context.dashboardWidgetDataStore by preferencesDataStore(name = "dashboard_widget")

class DashboardWidgetStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.dashboardWidgetDataStore)

    val state: Flow<DashboardWidgetState> = dataStore.data.map { it.toState() }.distinctUntilChanged()

    suspend fun current(): DashboardWidgetState = state.first()

    suspend fun recordLights(rooms: List<WidgetRoom>, anyOn: Boolean): Boolean = editChanged { prefs ->
        prefs[RoomsKey] = Json.encodeToString(RoomList, rooms)
        prefs[LightsOnKey] = anyOn
    }

    suspend fun clearLights(): Boolean = editChanged { prefs ->
        prefs.remove(RoomsKey)
        prefs.remove(LightsOnKey)
    }

    suspend fun recordReadings(
        sensors: List<SensorDto>,
        valvePercent: Int?,
        now: Long,
        keepClimate: Boolean = false,
        keepValve: Boolean = false,
    ) {
        dataStore.edit { prefs ->
            if (!keepClimate) {
                val climates = sensors.map { WidgetClimate(DashboardItem.climate(it.address), it.name, it.reading.temperature, it.reading.humidity) }
                prefs.setOrRemove(ClimatesKey, climates.takeIf { it.isNotEmpty() }?.let { Json.encodeToString(ClimateList, it) })
            }
            if (!keepValve) prefs.setOrRemove(ValveKey, valvePercent)
            prefs[UpdatedAtKey] = now
        }
    }

    private suspend fun editChanged(block: (MutablePreferences) -> Unit): Boolean {
        var changed = false
        dataStore.edit { prefs ->
            val before = prefs.toState()
            block(prefs)
            changed = prefs.toState() != before
        }
        return changed
    }

    private fun Preferences.toState() = DashboardWidgetState(
        rooms = this[RoomsKey]?.let { Json.decodeFromString(RoomList, it) }.orEmpty(),
        lightsOn = this[LightsOnKey],
        climates = this[ClimatesKey]?.let { Json.decodeFromString(ClimateList, it) }.orEmpty(),
        valvePercent = this[ValveKey],
        updatedAt = this[UpdatedAtKey] ?: 0L,
    )

    private fun <T> MutablePreferences.setOrRemove(key: Preferences.Key<T>, value: T?) {
        if (value == null) remove(key) else this[key] = value
    }

    private companion object {
        val RoomList = ListSerializer(WidgetRoom.serializer())
        val RoomsKey = stringPreferencesKey("rooms")
        val LightsOnKey = booleanPreferencesKey("lights_on")
        val ClimateList = ListSerializer(WidgetClimate.serializer())
        val ClimatesKey = stringPreferencesKey("climates")
        val ValveKey = intPreferencesKey("valve")
        val UpdatedAtKey = longPreferencesKey("updated_at")
    }
}
