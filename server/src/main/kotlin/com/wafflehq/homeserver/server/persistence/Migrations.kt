package com.wafflehq.homeserver.server.persistence

import java.sql.Connection

data class Migration(val version: Int, val statements: List<String>)

class UnsupportedSchemaException(found: Int, supported: Int) :
    IllegalStateException("Database schema version $found is newer than supported version $supported")

object Migrations {
    val all: List<Migration> = listOf(
        Migration(
            version = 1,
            statements = listOf(
                """
                CREATE TABLE settings (
                    key TEXT PRIMARY KEY NOT NULL,
                    value TEXT NOT NULL
                )
                """,
                """
                CREATE TABLE routines (
                    id TEXT PRIMARY KEY NOT NULL,
                    name TEXT NOT NULL,
                    enabled INTEGER NOT NULL,
                    definition TEXT NOT NULL,
                    last_run_at TEXT,
                    last_result TEXT,
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                )
                """,
                """
                CREATE TABLE valves (
                    address TEXT PRIMARY KEY NOT NULL,
                    name TEXT NOT NULL,
                    created_at TEXT NOT NULL
                )
                """,
                """
                CREATE TABLE events (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    timestamp INTEGER NOT NULL,
                    source TEXT NOT NULL,
                    type TEXT NOT NULL,
                    subject_id TEXT,
                    subject_name TEXT,
                    value TEXT,
                    message TEXT
                )
                """,
                "CREATE INDEX idx_events_timestamp ON events(timestamp)",
                "CREATE INDEX idx_events_source_id ON events(source, id)",
            ),
        ),
        Migration(
            version = 2,
            statements = listOf(
                """
                CREATE TABLE light_history (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    light_id TEXT NOT NULL,
                    light_name TEXT NOT NULL,
                    timestamp INTEGER NOT NULL,
                    level INTEGER NOT NULL
                )
                """,
                "CREATE INDEX idx_light_history_light_time ON light_history(light_id, timestamp)",
                "CREATE INDEX idx_light_history_time ON light_history(timestamp)",
                """
                CREATE TABLE valve_history (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    address TEXT NOT NULL,
                    valve_name TEXT NOT NULL,
                    timestamp INTEGER NOT NULL,
                    position INTEGER,
                    current_celsius REAL,
                    target_celsius REAL
                )
                """,
                "CREATE INDEX idx_valve_history_address_time ON valve_history(address, timestamp)",
                "CREATE INDEX idx_valve_history_time ON valve_history(timestamp)",
            ),
        ),
        Migration(
            version = 3,
            statements = listOf(
                """
                CREATE TABLE sensors (
                    address TEXT PRIMARY KEY NOT NULL,
                    name TEXT NOT NULL,
                    kind TEXT NOT NULL,
                    reading TEXT,
                    last_seen INTEGER,
                    contact_changed_at INTEGER,
                    created_at TEXT NOT NULL
                )
                """,
                """
                CREATE TABLE sensor_history (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    address TEXT NOT NULL,
                    timestamp INTEGER NOT NULL,
                    temperature REAL,
                    humidity INTEGER,
                    contact_open INTEGER
                )
                """,
                "CREATE INDEX idx_sensor_history_address_time ON sensor_history(address, timestamp)",
                "CREATE INDEX idx_sensor_history_time ON sensor_history(timestamp)",
                """
                CREATE TABLE heating_locks (
                    id TEXT PRIMARY KEY NOT NULL,
                    name TEXT NOT NULL,
                    definition TEXT NOT NULL,
                    created_at TEXT NOT NULL
                )
                """,
                """
                CREATE TABLE locked_valves (
                    address TEXT PRIMARY KEY NOT NULL,
                    state TEXT NOT NULL
                )
                """,
                "ALTER TABLE valves ADD COLUMN external_sensor TEXT",
            ),
        ),
    )

    val latestVersion: Int get() = all.maxOf { it.version }

    fun migrate(database: Database, migrations: List<Migration> = all): Int = database.blocking { connection ->
        val current = connection.userVersion()
        val latest = migrations.maxOfOrNull { it.version } ?: 0
        if (current > latest) throw UnsupportedSchemaException(current, latest)
        migrations.filter { it.version > current }.sortedBy { it.version }.forEach { migration ->
            connection.autoCommit = false
            try {
                connection.createStatement().use { statement ->
                    migration.statements.forEach { statement.execute(it.trimIndent()) }
                    statement.execute("PRAGMA user_version = ${migration.version}")
                }
                connection.commit()
            } catch (error: Exception) {
                connection.rollback()
                throw error
            } finally {
                connection.autoCommit = true
            }
        }
        connection.userVersion()
    }

    fun Connection.userVersion(): Int = createStatement().use { statement ->
        statement.executeQuery("PRAGMA user_version").use { rs -> if (rs.next()) rs.getInt(1) else 0 }
    }
}
