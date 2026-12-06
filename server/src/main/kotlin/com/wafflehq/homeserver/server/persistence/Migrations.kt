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
