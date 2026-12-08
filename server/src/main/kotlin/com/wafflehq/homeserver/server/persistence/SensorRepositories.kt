package com.wafflehq.homeserver.server.persistence

import com.wafflehq.homeserver.server.TimeSource
import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.model.LockOffMode
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.homeserver.shared.model.SensorReadingDto
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.shared.util.ApiJson
import kotlinx.serialization.Serializable
import java.sql.ResultSet
import java.time.Instant
import java.util.UUID

data class StoredSensor(
    val address: String,
    val name: String,
    val kind: SensorKind,
    val reading: SensorReadingDto = SensorReadingDto(),
    val lastSeen: Instant? = null,
    val contactChangedAt: Instant? = null,
)

class SensorRepository(private val database: Database, private val time: TimeSource) {

    suspend fun all(): List<StoredSensor> = database.query { conn ->
        conn.select(
            "SELECT address, name, kind, reading, last_seen, contact_changed_at FROM sensors ORDER BY name COLLATE NOCASE",
        ) { it.toSensor() }
    }

    suspend fun save(sensor: StoredSensor) = database.query { conn ->
        conn.update(
            "INSERT INTO sensors(address, name, kind, reading, last_seen, contact_changed_at, created_at) VALUES(?, ?, ?, ?, ?, ?, ?) " +
                "ON CONFLICT(address) DO UPDATE SET name = excluded.name, kind = excluded.kind, reading = excluded.reading, " +
                "last_seen = excluded.last_seen, contact_changed_at = excluded.contact_changed_at",
            sensor.address,
            sensor.name,
            sensor.kind.name,
            ApiJson.encodeToString(SensorReadingDto.serializer(), sensor.reading),
            sensor.lastSeen?.toEpochMilli(),
            sensor.contactChangedAt?.toEpochMilli(),
            time.now().toString(),
        )
    }

    suspend fun delete(address: String): Boolean = database.transaction { conn ->
        conn.update("DELETE FROM sensor_history WHERE address = ?", address)
        conn.update("UPDATE valves SET external_sensor = NULL WHERE external_sensor = ?", address)
        conn.update("DELETE FROM sensors WHERE address = ?", address) > 0
    }

    private fun ResultSet.toSensor() = StoredSensor(
        address = getString("address"),
        name = getString("name"),
        kind = SensorKind.valueOf(getString("kind")),
        reading = stringOrNull("reading")
            ?.let { runCatching { ApiJson.decodeFromString(SensorReadingDto.serializer(), it) }.getOrNull() }
            ?: SensorReadingDto(),
        lastSeen = getLong("last_seen").takeUnless { wasNull() }?.let(Instant::ofEpochMilli),
        contactChangedAt = getLong("contact_changed_at").takeUnless { wasNull() }?.let(Instant::ofEpochMilli),
    )
}

data class SensorSampleRecord(
    val address: String,
    val timestamp: Long,
    val temperature: Double? = null,
    val humidity: Int? = null,
    val contactOpen: Boolean? = null,
)

class SensorHistoryRepository(private val database: Database) {

    suspend fun append(record: SensorSampleRecord) = database.query { conn ->
        conn.update(
            "INSERT INTO sensor_history(address, timestamp, temperature, humidity, contact_open) VALUES(?, ?, ?, ?, ?)",
            record.address,
            record.timestamp,
            record.temperature,
            record.humidity,
            record.contactOpen,
        )
    }

    suspend fun latestPerSensor(before: Long): List<SensorSampleRecord> = database.query { conn ->
        conn.select(
            "SELECT $COLUMNS FROM sensor_history h " +
                "JOIN (SELECT MAX(id) AS id FROM sensor_history WHERE timestamp < ? GROUP BY address) latest ON latest.id = h.id",
            before,
        ) { it.toSample() }
    }

    suspend fun between(from: Long, to: Long): List<SensorSampleRecord> = database.query { conn ->
        conn.select("SELECT $COLUMNS FROM sensor_history h WHERE timestamp >= ? AND timestamp < ? ORDER BY timestamp, id", from, to) {
            it.toSample()
        }
    }

    suspend fun pruneBefore(cutoff: Instant): Int = database.query { conn ->
        conn.update(
            "DELETE FROM sensor_history WHERE timestamp < ? AND id NOT IN (SELECT MAX(id) FROM sensor_history GROUP BY address)",
            cutoff.toEpochMilli(),
        )
    }

    private fun ResultSet.toSample() = SensorSampleRecord(
        address = getString("address"),
        timestamp = getLong("timestamp"),
        temperature = getDouble("temperature").takeUnless { wasNull() },
        humidity = getInt("humidity").takeUnless { wasNull() },
        contactOpen = getInt("contact_open").takeUnless { wasNull() }?.let { it == 1 },
    )

    private companion object {
        const val COLUMNS = "h.address, h.timestamp, h.temperature, h.humidity, h.contact_open"
    }
}

@Serializable
data class LockedValveState(
    val restore: ValveStatusDto? = null,
    val restoreWanted: Boolean = true,
    val applied: LockOffMode? = null,
    val childLockSet: Boolean = false,
    val childLockBefore: Boolean = false,
    val released: Boolean = false,
)

class HeatingLockRepository(private val database: Database, private val time: TimeSource) {

    suspend fun all(): List<HeatingLockDto> = database.query { conn ->
        conn.select("SELECT id, definition FROM heating_locks ORDER BY name COLLATE NOCASE") { rs ->
            ApiJson.decodeFromString(HeatingLockDto.serializer(), rs.getString("definition")).copy(id = rs.getString("id"))
        }
    }

    suspend fun create(lock: HeatingLockDto): HeatingLockDto {
        val stored = lock.copy(id = UUID.randomUUID().toString(), name = lock.name.trim())
        database.query { conn ->
            conn.update(
                "INSERT INTO heating_locks(id, name, definition, created_at) VALUES(?, ?, ?, ?)",
                stored.id,
                stored.name,
                encode(stored),
                time.now().toString(),
            )
        }
        return stored
    }

    suspend fun update(id: String, lock: HeatingLockDto): HeatingLockDto? {
        val stored = lock.copy(id = id, name = lock.name.trim())
        val changed = database.query { conn ->
            conn.update("UPDATE heating_locks SET name = ?, definition = ? WHERE id = ?", stored.name, encode(stored), id)
        }
        return stored.takeIf { changed > 0 }
    }

    suspend fun delete(id: String): Boolean = database.query { conn ->
        conn.update("DELETE FROM heating_locks WHERE id = ?", id) > 0
    }

    suspend fun lockedValves(): Map<String, LockedValveState> = database.query { conn ->
        conn.select("SELECT address, state FROM locked_valves") { rs ->
            rs.getString("address") to ApiJson.decodeFromString(LockedValveState.serializer(), rs.getString("state"))
        }.toMap()
    }

    suspend fun saveLockedValve(address: String, state: LockedValveState) = database.query { conn ->
        conn.update(
            "INSERT INTO locked_valves(address, state) VALUES(?, ?) ON CONFLICT(address) DO UPDATE SET state = excluded.state",
            address,
            ApiJson.encodeToString(LockedValveState.serializer(), state),
        )
    }

    suspend fun deleteLockedValve(address: String) = database.query { conn ->
        conn.update("DELETE FROM locked_valves WHERE address = ?", address)
    }

    private fun encode(lock: HeatingLockDto): String =
        ApiJson.encodeToString(HeatingLockDto.serializer(), lock.copy(id = ""))
}
