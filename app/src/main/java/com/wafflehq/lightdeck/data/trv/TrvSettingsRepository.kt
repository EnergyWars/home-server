package com.wafflehq.lightdeck.data.trv

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.first
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wafflehq.lightdeck.domain.trv.TrvDevice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.trvDataStore: DataStore<Preferences> by preferencesDataStore(name = "trv")

class TrvSettingsRepository(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.trvDataStore)

    val device: Flow<TrvDevice?> = dataStore.data.map { prefs ->
        val address = prefs[ADDRESS_KEY] ?: return@map null
        TrvDevice(address, prefs[NAME_KEY] ?: address)
    }.distinctUntilChanged()

    suspend fun save(device: TrvDevice) {
        dataStore.edit { prefs ->
            prefs[ADDRESS_KEY] = device.address
            prefs[NAME_KEY] = device.name
        }
    }

    val selected: Flow<String?> = dataStore.data.map { it[SELECTED_KEY] }.distinctUntilChanged()

    suspend fun select(address: String) {
        dataStore.edit { it[SELECTED_KEY] = address }
    }

    suspend fun comfortTarget(address: String): Double? = dataStore.data.first()[comfortKey(address)]

    suspend fun rememberComfortTarget(address: String, celsius: Double) {
        dataStore.edit { it[comfortKey(address)] = celsius }
    }

    suspend fun battery(address: String): Int? = dataStore.data.first()[batteryKey(address)]

    suspend fun rememberBattery(address: String, percent: Int) {
        if (battery(address) != percent) dataStore.edit { it[batteryKey(address)] = percent }
    }

    private fun comfortKey(address: String) = doublePreferencesKey("comfort_target_$address")

    private fun batteryKey(address: String) = intPreferencesKey("battery_$address")

    suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.remove(ADDRESS_KEY)
            prefs.remove(NAME_KEY)
        }
    }

    private companion object {
        val ADDRESS_KEY = stringPreferencesKey("address")
        val NAME_KEY = stringPreferencesKey("name")
        val SELECTED_KEY = stringPreferencesKey("selected")
    }
}
