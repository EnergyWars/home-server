package com.wafflehq.homeserver.server.persistence

import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.homeserver.shared.util.ApiJson
import kotlinx.serialization.builtins.ListSerializer

class VariableRepository(private val settings: SettingsRepository) {

    suspend fun load(): List<VariableDto> = settings.get(KEY)
        ?.let { runCatching { ApiJson.decodeFromString(serializer, it) }.getOrNull() }
        .orEmpty()

    suspend fun save(variables: List<VariableDto>) {
        settings.put(KEY, ApiJson.encodeToString(serializer, variables))
    }

    private companion object {
        const val KEY = "variables"
        val serializer = ListSerializer(VariableDto.serializer())
    }
}
