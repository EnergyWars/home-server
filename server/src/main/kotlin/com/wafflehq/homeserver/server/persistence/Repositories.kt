package com.wafflehq.homeserver.server.persistence

import com.wafflehq.homeserver.server.TimeSource
import com.wafflehq.homeserver.shared.model.EventDto
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.homeserver.shared.model.ServerSettingsDto
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.util.ApiJson
import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.UUID

data class StoredBridge(
    val host: String,
    val appKey: String,
    val clientKey: String?,
    val pin: String?,
    val bridgeId: String?,
    val name: String?,
)

class SettingsRepository(private val database: Database) {

    suspend fun get(key: String): String? = database.query { conn ->
        conn.select("SELECT value FROM settings WHERE key = ?", key) { it.getString(1) }.firstOrNull()
    }

    suspend fun put(key: String, value: String?) = database.query { conn ->
        if (value == null) {
            conn.update("DELETE FROM settings WHERE key = ?", key)
        } else {
            conn.update(
                "INSERT INTO settings(key, value) VALUES(?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                key,
                value,
            )
        }
    }

    suspend fun bridge(): StoredBridge? {
        val raw = get(BRIDGE_KEY) ?: return null
        return runCatching { ApiJson.decodeFromString(BridgeRecord.serializer(), raw) }.getOrNull()?.let {
            StoredBridge(it.host, it.appKey, it.clientKey, it.pin, it.bridgeId, it.name)
        }
    }

    suspend fun saveBridge(bridge: StoredBridge?) {
        val record = bridge?.let { BridgeRecord(it.host, it.appKey, it.clientKey, it.pin, it.bridgeId, it.name) }
        put(BRIDGE_KEY, record?.let { ApiJson.encodeToString(BridgeRecord.serializer(), it) })
    }

    suspend fun serverSettings(): ServerSettingsDto = get(SERVER_KEY)
        ?.let { runCatching { ApiJson.decodeFromString(ServerSettingsDto.serializer(), it) }.getOrNull() }
        ?: ServerSettingsDto()

    suspend fun saveServerSettings(settings: ServerSettingsDto) {
        put(SERVER_KEY, ApiJson.encodeToString(ServerSettingsDto.serializer(), settings))
    }

    @Serializable
    private data class BridgeRecord(
        val host: String,
        val appKey: String,
        val clientKey: String? = null,
        val pin: String? = null,
        val bridgeId: String? = null,
        val name: String? = null,
    )

    private companion object {
        const val BRIDGE_KEY = "hue.bridge"
        const val SERVER_KEY = "server.settings"
    }
}

data class StoredValve(val address: String, val name: String, val externalSensor: String? = null)

class ValveRepository(private val database: Database, private val time: TimeSource) {

    suspend fun all(): List<StoredValve> = database.query { conn ->
        conn.select("SELECT address, name, external_sensor FROM valves ORDER BY name COLLATE NOCASE") {
            StoredValve(it.getString("address"), it.getString("name"), it.stringOrNull("external_sensor"))
        }
    }

    suspend fun find(address: String): StoredValve? = all().firstOrNull { it.address == address }

    suspend fun upsert(valve: StoredValve) = database.query { conn ->
        conn.update(
            "INSERT INTO valves(address, name, created_at) VALUES(?, ?, ?) " +
                "ON CONFLICT(address) DO UPDATE SET name = excluded.name",
            valve.address,
            valve.name,
            time.now().toString(),
        )
    }

    suspend fun setExternalSensor(address: String, sensor: String?) = database.query { conn ->
        conn.update("UPDATE valves SET external_sensor = ? WHERE address = ?", sensor, address)
    }

    suspend fun delete(address: String): Boolean = database.query { conn ->
        conn.update("DELETE FROM valves WHERE address = ?", address) > 0
    }
}

class RoutineRepository(private val database: Database, private val time: TimeSource) {

    suspend fun all(): List<RoutineDto> = database.query { conn ->
        conn.select(SELECT_ALL + " ORDER BY name COLLATE NOCASE") { it.toRoutine() }
    }

    suspend fun find(id: String): RoutineDto? = database.query { conn ->
        conn.select("$SELECT_ALL WHERE id = ?", id) { it.toRoutine() }.firstOrNull()
    }

    suspend fun create(routine: RoutineDto): RoutineDto {
        val id = UUID.randomUUID().toString()
        val now = time.now().toString()
        database.query { conn ->
            conn.update(
                "INSERT INTO routines(id, name, enabled, definition, created_at, updated_at) VALUES(?, ?, ?, ?, ?, ?)",
                id,
                routine.name.trim(),
                routine.enabled,
                encode(routine),
                now,
                now,
            )
        }
        return checkNotNull(find(id))
    }

    suspend fun update(id: String, routine: RoutineDto): RoutineDto? {
        val changed = database.query { conn ->
            conn.update(
                "UPDATE routines SET name = ?, enabled = ?, definition = ?, updated_at = ? WHERE id = ?",
                routine.name.trim(),
                routine.enabled,
                encode(routine),
                time.now().toString(),
                id,
            )
        }
        return if (changed > 0) find(id) else null
    }

    suspend fun setEnabled(id: String, enabled: Boolean): RoutineDto? {
        val existing = find(id) ?: return null
        return update(id, existing.copy(enabled = enabled))
    }

    suspend fun delete(id: String): Boolean = database.query { conn ->
        conn.update("DELETE FROM routines WHERE id = ?", id) > 0
    }

    suspend fun recordRun(id: String, at: Instant, result: String) = database.query { conn ->
        conn.update("UPDATE routines SET last_run_at = ?, last_result = ? WHERE id = ?", at.toString(), result, id)
    }

    private fun encode(routine: RoutineDto): String = ApiJson.encodeToString(
        RoutineDto.serializer(),
        routine.copy(id = "", name = routine.name.trim(), lastRunAt = null, lastResult = null),
    )

    private fun java.sql.ResultSet.toRoutine(): RoutineDto =
        ApiJson.decodeFromString(RoutineDto.serializer(), getString("definition")).copy(
            id = getString("id"),
            name = getString("name"),
            enabled = getInt("enabled") == 1,
            lastRunAt = stringOrNull("last_run_at"),
            lastResult = stringOrNull("last_result"),
        )

    private companion object {
        const val SELECT_ALL = "SELECT id, name, enabled, definition, last_run_at, last_result FROM routines"
    }
}

data class NewEvent(
    val source: EventSource,
    val type: String,
    val subjectId: String? = null,
    val subjectName: String? = null,
    val value: String? = null,
    val message: String? = null,
)

class EventRepository(private val database: Database) {

    suspend fun append(at: Instant, event: NewEvent): EventDto {
        val id = database.query { conn ->
            conn.insertReturningId(
                "INSERT INTO events(timestamp, source, type, subject_id, subject_name, value, message) VALUES(?, ?, ?, ?, ?, ?, ?)",
                at.toEpochMilli(),
                event.source.name,
                event.type,
                event.subjectId,
                event.subjectName,
                event.value,
                event.message,
            )
        }
        return EventDto(id, at.toString(), event.source, event.type, event.subjectId, event.subjectName, event.value, event.message)
    }

    suspend fun page(before: Long?, limit: Int, source: EventSource?): List<EventDto> = database.query { conn ->
        val conditions = buildList {
            if (before != null) add("id < ?")
            if (source != null) add("source = ?")
        }
        val where = if (conditions.isEmpty()) "" else " WHERE " + conditions.joinToString(" AND ")
        val args = listOfNotNull(before, source?.name).toTypedArray<Any?>() + limit
        conn.select(
            "SELECT id, timestamp, source, type, subject_id, subject_name, value, message FROM events$where ORDER BY id DESC LIMIT ?",
            *args,
        ) { rs ->
            EventDto(
                id = rs.getLong("id"),
                timestamp = Instant.ofEpochMilli(rs.getLong("timestamp")).toString(),
                source = EventSource.valueOf(rs.getString("source")),
                type = rs.getString("type"),
                subjectId = rs.stringOrNull("subject_id"),
                subjectName = rs.stringOrNull("subject_name"),
                value = rs.stringOrNull("value"),
                message = rs.stringOrNull("message"),
            )
        }
    }

    suspend fun pruneBefore(cutoff: Instant): Int = database.query { conn ->
        conn.update("DELETE FROM events WHERE timestamp < ?", cutoff.toEpochMilli())
    }
}
