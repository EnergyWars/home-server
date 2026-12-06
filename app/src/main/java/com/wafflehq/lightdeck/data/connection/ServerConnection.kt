package com.wafflehq.lightdeck.data.connection

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wafflehq.lightdeck.data.security.SecretCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class ServerConnection(val baseUrl: HttpUrl, val token: String)

object ServerUrls {
    const val DEFAULT_PORT = 8080
    const val MIN_TOKEN_LENGTH = 24
    private val SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")

    fun normalize(input: String): HttpUrl? {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
        val withScheme = if (SCHEME.containsMatchIn(trimmed)) trimmed else "http://$trimmed"
        val parsed = withScheme.toHttpUrlOrNull() ?: return null
        if (parsed.scheme != "http" && parsed.scheme != "https") return null
        if (parsed.querySize > 0 || parsed.fragment != null || parsed.username.isNotEmpty()) return null
        val hasPort = Regex("^[a-zA-Z]+://(\\[[^]]+]|[^/:]+):\\d+").containsMatchIn(withScheme)
        val builder = parsed.newBuilder()
        if (!hasPort && parsed.scheme == "http") builder.port(DEFAULT_PORT)
        return builder.build()
    }

    fun isValidToken(token: String): Boolean = token.trim().length >= MIN_TOKEN_LENGTH && token.none { it.isWhitespace() }
}

private val Context.serverConnectionDataStore by preferencesDataStore(name = "server_connection")

class ServerConnectionStore(
    private val dataStore: DataStore<Preferences>,
    private val cipher: SecretCipher,
) {
    constructor(context: Context, cipher: SecretCipher) : this(context.serverConnectionDataStore, cipher)

    val connection: Flow<ServerConnection?> = dataStore.data.map { prefs ->
        val url = prefs[URL_KEY]?.let(ServerUrls::normalize) ?: return@map null
        val token = prefs[TOKEN_KEY]?.let(cipher::decrypt) ?: return@map null
        ServerConnection(url, token)
    }

    val savedUrl: Flow<String> = dataStore.data.map { it[URL_KEY].orEmpty() }

    suspend fun current(): ServerConnection? = connection.first()

    suspend fun save(connection: ServerConnection) {
        val encrypted = cipher.encrypt(connection.token)
        dataStore.edit { prefs ->
            prefs[URL_KEY] = connection.baseUrl.toString()
            prefs[TOKEN_KEY] = encrypted
        }
    }

    suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private companion object {
        val URL_KEY = stringPreferencesKey("server_url")
        val TOKEN_KEY = stringPreferencesKey("server_token")
    }
}
