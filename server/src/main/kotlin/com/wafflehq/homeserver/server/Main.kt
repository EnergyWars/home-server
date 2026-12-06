package com.wafflehq.homeserver.server

import com.wafflehq.homeserver.server.api.homeServerModule
import com.wafflehq.homeserver.server.config.ApiTokenStore
import com.wafflehq.homeserver.server.config.ServerConfig
import com.wafflehq.homeserver.server.persistence.Database
import com.wafflehq.homeserver.server.persistence.Migrations
import com.wafflehq.homeserver.core.valve.BleRadio
import com.wafflehq.homeserver.server.valve.BluezBleRadio
import com.wafflehq.homeserver.core.valve.UnavailableBleRadio
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory
import java.nio.file.Files

fun main() {
    val log = LoggerFactory.getLogger("HomeServer")
    val config = ServerConfig.fromEnvironment(System.getenv())
    Files.createDirectories(config.dataDir)
    val token = ApiTokenStore.load(config.dataDir, config.apiToken)
    if (token.generated) {
        log.info("Generated API token in {}", config.dataDir.resolve(ApiTokenStore.FILE_NAME).toAbsolutePath())
    }
    val database = Database.open(config.databaseUrl)
    Migrations.migrate(database)
    val radio: BleRadio = if (config.bluetoothEnabled) {
        BluezBleRadio.open(config.bluetoothAdapter, config.bleChunkSize)
    } else {
        UnavailableBleRadio("bluetooth disabled")
    }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val components = buildComponents(database, radio, token.value)
    runBlocking { startServices(components, scope) }
    val server = embeddedServer(CIO, port = config.port, host = config.host) { homeServerModule(components) }
    Runtime.getRuntime().addShutdownHook(
        Thread {
            log.info("Shutting down")
            server.stop(SHUTDOWN_GRACE_MS, SHUTDOWN_TIMEOUT_MS)
            scope.cancel()
            radio.close()
            database.close()
        },
    )
    log.info("Home server listening on {}:{}", config.host, config.port)
    server.start(wait = true)
}

private const val SHUTDOWN_GRACE_MS = 1_000L
private const val SHUTDOWN_TIMEOUT_MS = 5_000L
