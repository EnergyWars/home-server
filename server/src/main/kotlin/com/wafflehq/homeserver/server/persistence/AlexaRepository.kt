package com.wafflehq.homeserver.server.persistence

import com.wafflehq.homeserver.shared.alexa.AlexaConfigDto
import com.wafflehq.homeserver.shared.util.ApiJson
import kotlinx.serialization.Serializable
import java.security.SecureRandom

data class StoredAlexa(val config: AlexaConfigDto, val nextDeviceId: Int, val mac: String)

class AlexaRepository(private val settings: SettingsRepository, private val random: SecureRandom = SecureRandom()) {

    suspend fun load(): StoredAlexa {
        val record = settings.get(KEY)
            ?.let { runCatching { ApiJson.decodeFromString(AlexaRecord.serializer(), it) }.getOrNull() }
        if (record != null && record.mac.startsWith(MAC_PREFIX)) return StoredAlexa(record.config, record.nextDeviceId, record.mac)
        val fresh = record?.let { StoredAlexa(it.config, it.nextDeviceId, randomMac()) } ?: StoredAlexa(AlexaConfigDto(), 1, randomMac())
        return fresh.also { save(it) }
    }

    suspend fun save(stored: StoredAlexa) {
        val record = AlexaRecord(stored.config, stored.nextDeviceId, stored.mac)
        settings.put(KEY, ApiJson.encodeToString(AlexaRecord.serializer(), record))
    }

    private fun randomMac(): String {
        val bytes = ByteArray(RANDOM_MAC_BYTES).also { random.nextBytes(it) }
        return MAC_PREFIX + bytes.joinToString("") { ":%02x".format(it) }
    }

    @Serializable
    private data class AlexaRecord(val config: AlexaConfigDto, val nextDeviceId: Int, val mac: String)

    private companion object {
        const val KEY = "alexa.config"
        const val MAC_PREFIX = "00:17:88"
        const val RANDOM_MAC_BYTES = 3
    }
}
