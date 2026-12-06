package com.wafflehq.lightdeck.data.api

import com.wafflehq.lightdeck.data.connection.ServerConnection
import com.wafflehq.homeserver.shared.model.ServerStatusDto
import okhttp3.OkHttpClient

fun interface ServerProbe {
    suspend fun status(connection: ServerConnection): ServerStatusDto
}

class HttpServerProbe(private val client: OkHttpClient) : ServerProbe {
    override suspend fun status(connection: ServerConnection): ServerStatusDto =
        HttpHomeServerApi({ connection }, client).status()
}
