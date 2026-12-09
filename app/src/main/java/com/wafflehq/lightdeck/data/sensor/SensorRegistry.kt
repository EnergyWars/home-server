package com.wafflehq.lightdeck.data.sensor

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.util.ApiJson
import kotlinx.coroutines.flow.first
import kotlinx.serialization.builtins.ListSerializer

private val Context.sensorDataStore: DataStore<Preferences> by preferencesDataStore(name = "phone_sensors")

class SensorRegistry(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.sensorDataStore)

    suspend fun all(): List<SensorDto> = dataStore.data.first()[SENSORS_KEY]
        ?.let { runCatching { ApiJson.decodeFromString(serializer, it) }.getOrNull() }
        .orEmpty()

    suspend fun replace(sensors: List<SensorDto>) {
        val registrations = sensors.map { SensorDto(it.address, it.name, it.kind) }
        if (registrations == all()) return
        dataStore.edit { it[SENSORS_KEY] = ApiJson.encodeToString(serializer, registrations) }
    }

    private companion object {
        val SENSORS_KEY = stringPreferencesKey("sensors")
        val serializer = ListSerializer(SensorDto.serializer())
    }
}
