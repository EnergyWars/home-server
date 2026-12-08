package com.wafflehq.homeserver.server.persistence

import java.sql.ResultSet
import java.time.Instant

data class LightLevelRecord(val lightId: String, val name: String, val timestamp: Long, val level: Int)

data class ValveSampleRecord(
    val address: String,
    val name: String,
    val timestamp: Long,
    val position: Int?,
    val currentCelsius: Double? = null,
    val targetCelsius: Double? = null,
)

class LightHistoryRepository(private val database: Database) {

    suspend fun appendAll(records: List<LightLevelRecord>) {
        if (records.isEmpty()) return
        database.transaction { conn ->
            records.forEach { record ->
                conn.update(
                    "INSERT INTO light_history(light_id, light_name, timestamp, level) VALUES(?, ?, ?, ?)",
                    record.lightId,
                    record.name,
                    record.timestamp,
                    record.level,
                )
            }
        }
    }

    suspend fun latestPerLight(before: Long = Long.MAX_VALUE): List<LightLevelRecord> = database.query { conn ->
        conn.select(
            "SELECT h.light_id, h.light_name, h.timestamp, h.level FROM light_history h " +
                "JOIN (SELECT MAX(id) AS id FROM light_history WHERE timestamp < ? GROUP BY light_id) latest ON latest.id = h.id",
            before,
        ) { it.toLightRecord() }
    }

    suspend fun between(from: Long, to: Long): List<LightLevelRecord> = database.query { conn ->
        conn.select(
            "SELECT light_id, light_name, timestamp, level FROM light_history WHERE timestamp >= ? AND timestamp < ? ORDER BY timestamp, id",
            from,
            to,
        ) { it.toLightRecord() }
    }

    suspend fun pruneBefore(cutoff: Instant): Int = database.query { conn ->
        conn.update(
            "DELETE FROM light_history WHERE timestamp < ? AND id NOT IN (SELECT MAX(id) FROM light_history GROUP BY light_id)",
            cutoff.toEpochMilli(),
        )
    }

    private fun ResultSet.toLightRecord() =
        LightLevelRecord(getString("light_id"), getString("light_name"), getLong("timestamp"), getInt("level"))
}

class ValveHistoryRepository(private val database: Database) {

    suspend fun append(record: ValveSampleRecord) = database.query { conn ->
        conn.update(
            "INSERT INTO valve_history(address, valve_name, timestamp, position, current_celsius, target_celsius) VALUES(?, ?, ?, ?, ?, ?)",
            record.address,
            record.name,
            record.timestamp,
            record.position,
            record.currentCelsius,
            record.targetCelsius,
        )
    }

    suspend fun latestPerValve(before: Long): List<ValveSampleRecord> = database.query { conn ->
        conn.select(
            "SELECT $COLUMNS FROM valve_history h " +
                "JOIN (SELECT MAX(id) AS id FROM valve_history WHERE timestamp < ? GROUP BY address) latest ON latest.id = h.id",
            before,
        ) { it.toValveRecord() }
    }

    suspend fun between(from: Long, to: Long): List<ValveSampleRecord> = database.query { conn ->
        conn.select("SELECT $COLUMNS FROM valve_history h WHERE timestamp >= ? AND timestamp < ? ORDER BY timestamp, id", from, to) {
            it.toValveRecord()
        }
    }

    suspend fun pruneBefore(cutoff: Instant): Int = database.query { conn ->
        conn.update("DELETE FROM valve_history WHERE timestamp < ?", cutoff.toEpochMilli())
    }

    private fun ResultSet.toValveRecord() = ValveSampleRecord(
        address = getString("address"),
        name = getString("valve_name"),
        timestamp = getLong("timestamp"),
        position = getInt("position").takeUnless { wasNull() },
        currentCelsius = getDouble("current_celsius").takeUnless { wasNull() },
        targetCelsius = getDouble("target_celsius").takeUnless { wasNull() },
    )

    private companion object {
        const val COLUMNS = "h.address, h.valve_name, h.timestamp, h.position, h.current_celsius, h.target_celsius"
    }
}
