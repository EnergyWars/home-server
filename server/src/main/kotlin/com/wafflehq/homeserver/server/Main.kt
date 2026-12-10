package com.wafflehq.homeserver.server

import com.wafflehq.homeserver.server.alexa.SsdpListener
import com.wafflehq.homeserver.server.alexa.SsdpResponder
import com.wafflehq.homeserver.server.alexa.hueEmulationModule
import com.wafflehq.homeserver.server.api.homeServerModule
import com.wafflehq.homeserver.server.config.ApiTokenStore
import com.wafflehq.homeserver.server.config.NetworkUrls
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
    val components = buildComponents(database, radio, token.value, alexaPort = config.alexaPort)
    runBlocking { startServices(components, scope) }
    val server = embeddedServer(CIO, port = config.port, host = config.host) { homeServerModule(components) }
    val alexa = startAlexa(components, config, scope)
    Runtime.getRuntime().addShutdownHook(
        Thread {
            log.info("Shutting down")
            alexa?.close()
            server.stop(SHUTDOWN_GRACE_MS, SHUTDOWN_TIMEOUT_MS)
            scope.cancel()
            radio.close()
            database.close()
        },
    )
    log.info("Home server listening on {}:{} ({})", config.host, config.port, NetworkUrls.forPort(config.host, config.port).joinToString())
    server.start(wait = true)
}

private fun startAlexa(components: ServerComponents, config: ServerConfig, scope: CoroutineScope): AutoCloseable? {
    val log = LoggerFactory.getLogger("HomeServer")
    if (config.alexaPort == 0) return null
    return try {
        val engine = embeddedServer(CIO, port = config.alexaPort, host = config.host) {
            hueEmulationModule(components.alexa, scope)
        }
        engine.start(wait = false)
        val ssdp = SsdpListener(SsdpResponder(components.alexa))
        ssdp.start(scope)
        components.alexa.listening = true
        log.info("Alexa bridge emulation listening on {}", NetworkUrls.forPort(config.host, config.alexaPort).joinToString())
        AutoCloseable {
            ssdp.close()
            engine.stop(SHUTDOWN_GRACE_MS, SHUTDOWN_TIMEOUT_MS)
        }
    } catch (error: Exception) {
        log.warn("Alexa bridge emulation not started: {}", error.message)
        null
    }
}

private const val SHUTDOWN_GRACE_MS = 1_000L
private const val SHUTDOWN_TIMEOUT_MS = 5_000L
