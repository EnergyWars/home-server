package com.wafflehq.homeserver.server.config

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class ServerConfig(
    val host: String,
    val port: Int,
    val dataDir: Path,
    val apiToken: String?,
    val bluetoothEnabled: Boolean,
    val bluetoothAdapter: String?,
    val bleChunkSize: Int,
    val alexaPort: Int,
) {
    val databaseUrl: String get() = "jdbc:sqlite:${dataDir.resolve(DATABASE_FILE)}"

    companion object {
        const val DATABASE_FILE = "home-server.db"
        const val DEFAULT_PORT = 8080
        const val DEFAULT_CHUNK_SIZE = 20
        const val DEFAULT_ALEXA_PORT = 80
        const val MIN_TOKEN_LENGTH = 24

        fun fromEnvironment(env: Map<String, String>): ServerConfig {
            val port = env["HOME_SERVER_PORT"]?.toIntOrNull()?.takeIf { it in 1..65_535 } ?: DEFAULT_PORT
            val token = env["HOME_SERVER_API_TOKEN"]?.trim()?.takeIf { it.isNotEmpty() }
            if (token != null && token.length < MIN_TOKEN_LENGTH) {
                throw IllegalArgumentException("HOME_SERVER_API_TOKEN must have at least $MIN_TOKEN_LENGTH characters")
            }
            return ServerConfig(
                host = env["HOME_SERVER_HOST"]?.takeIf { it.isNotBlank() } ?: "0.0.0.0",
                port = port,
                dataDir = Paths.get(env["HOME_SERVER_DATA_DIR"]?.takeIf { it.isNotBlank() } ?: "data"),
                apiToken = token,
                bluetoothEnabled = env["HOME_SERVER_BLUETOOTH"]?.lowercase() != "false",
                bluetoothAdapter = env["HOME_SERVER_BT_ADAPTER"]?.takeIf { it.isNotBlank() },
                bleChunkSize = env["HOME_SERVER_BLE_CHUNK"]?.toIntOrNull()?.takeIf { it in 20..512 } ?: DEFAULT_CHUNK_SIZE,
                alexaPort = env["HOME_SERVER_ALEXA_PORT"]?.toIntOrNull()?.takeIf { it in 0..65_535 } ?: DEFAULT_ALEXA_PORT,
            )
        }
    }
}

data class ApiToken(val value: String, val generated: Boolean)

object ApiTokenStore {
    const val FILE_NAME = "api-token"
    private const val TOKEN_BYTES = 32

    fun load(dataDir: Path, configured: String?): ApiToken {
        if (configured != null) return ApiToken(configured, false)
        Files.createDirectories(dataDir)
        val file = dataDir.resolve(FILE_NAME)
        if (Files.exists(file)) {
            val stored = Files.readString(file).trim()
            if (stored.length >= ServerConfig.MIN_TOKEN_LENGTH) return ApiToken(stored, false)
        }
        val bytes = ByteArray(TOKEN_BYTES).also { SecureRandom().nextBytes(it) }
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        Files.writeString(file, token)
        restrict(file)
        return ApiToken(token, true)
    }

    fun matches(expected: String, provided: String?): Boolean =
        provided != null && MessageDigest.isEqual(expected.toByteArray(), provided.toByteArray())

    private fun restrict(file: Path) {
        runCatching { Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------")) }
    }
}
