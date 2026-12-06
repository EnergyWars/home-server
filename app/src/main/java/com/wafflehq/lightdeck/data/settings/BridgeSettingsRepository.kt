package com.wafflehq.lightdeck.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wafflehq.lightdeck.data.security.SecretCipher
import com.wafflehq.lightdeck.domain.model.BridgeConnection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.bridgeDataStore by preferencesDataStore(name = "bridge")

class BridgeSettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val cipher: SecretCipher,
) {
    constructor(context: Context, cipher: SecretCipher) : this(context.bridgeDataStore, cipher)

    val connection: Flow<BridgeConnection?> = dataStore.data.map { prefs ->
        val host = prefs[HOST_KEY] ?: return@map null
        val appKey = prefs[APP_KEY_KEY]?.let(cipher::decrypt) ?: return@map null
        BridgeConnection(
            host = host,
            appKey = appKey,
            certificatePin = prefs[PIN_KEY],
            bridgeId = prefs[BRIDGE_ID_KEY],
            bridgeName = prefs[BRIDGE_NAME_KEY],
        )
    }.distinctUntilChanged()

    suspend fun save(connection: BridgeConnection) {
        val encryptedKey = cipher.encrypt(connection.appKey)
        dataStore.edit { prefs ->
            prefs[HOST_KEY] = connection.host
            prefs[APP_KEY_KEY] = encryptedKey
            prefs.putOrRemove(PIN_KEY, connection.certificatePin)
            prefs.putOrRemove(BRIDGE_ID_KEY, connection.bridgeId)
            prefs.putOrRemove(BRIDGE_NAME_KEY, connection.bridgeName)
        }
    }

    suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private fun androidx.datastore.preferences.core.MutablePreferences.putOrRemove(
        key: Preferences.Key<String>,
        value: String?,
    ) {
        if (value == null) remove(key) else this[key] = value
    }

    private companion object {
        val HOST_KEY = stringPreferencesKey("host")
        val APP_KEY_KEY = stringPreferencesKey("app_key")
        val PIN_KEY = stringPreferencesKey("certificate_pin")
        val BRIDGE_ID_KEY = stringPreferencesKey("bridge_id")
        val BRIDGE_NAME_KEY = stringPreferencesKey("bridge_name")
    }
}
