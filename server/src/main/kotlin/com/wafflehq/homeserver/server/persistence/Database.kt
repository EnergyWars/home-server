package com.wafflehq.homeserver.server.persistence

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class Database private constructor(
    private val connection: Connection,
    private val io: CoroutineDispatcher,
) : AutoCloseable {
    private val lock = ReentrantLock()

    fun <T> blocking(block: (Connection) -> T): T = lock.withLock { block(connection) }

    suspend fun <T> query(block: (Connection) -> T): T = withContext(io) { blocking(block) }

    suspend fun <T> transaction(block: (Connection) -> T): T = withContext(io) {
        blocking { conn ->
            conn.autoCommit = false
            try {
                block(conn).also { conn.commit() }
            } catch (error: Throwable) {
                conn.rollback()
                throw error
            } finally {
                conn.autoCommit = true
            }
        }
    }

    override fun close() = lock.withLock { connection.close() }

    companion object {
        fun open(url: String, io: CoroutineDispatcher = Dispatchers.IO): Database {
            val connection = DriverManager.getConnection(url)
            connection.createStatement().use { statement ->
                statement.execute("PRAGMA foreign_keys = ON")
                statement.execute("PRAGMA busy_timeout = 5000")
                if (!url.contains(":memory:")) statement.execute("PRAGMA journal_mode = WAL")
            }
            return Database(connection, io)
        }

        fun inMemory(io: CoroutineDispatcher = Dispatchers.IO): Database = open("jdbc:sqlite::memory:", io)
    }
}

internal fun Connection.update(sql: String, vararg args: Any?): Int =
    prepareStatement(sql).use { statement ->
        statement.bind(args)
        statement.executeUpdate()
    }

internal fun <T> Connection.select(sql: String, vararg args: Any?, mapper: (ResultSet) -> T): List<T> =
    prepareStatement(sql).use { statement ->
        statement.bind(args)
        statement.executeQuery().use { rs ->
            buildList { while (rs.next()) add(mapper(rs)) }
        }
    }

internal fun Connection.insertReturningId(sql: String, vararg args: Any?): Long =
    prepareStatement(sql, java.sql.Statement.RETURN_GENERATED_KEYS).use { statement ->
        statement.bind(args)
        statement.executeUpdate()
        statement.generatedKeys.use { keys -> if (keys.next()) keys.getLong(1) else error("no generated key") }
    }

private fun PreparedStatement.bind(args: Array<out Any?>) {
    args.forEachIndexed { index, value ->
        when (value) {
            null -> setObject(index + 1, null)
            is Boolean -> setInt(index + 1, if (value) 1 else 0)
            is Int -> setInt(index + 1, value)
            is Long -> setLong(index + 1, value)
            is Double -> setDouble(index + 1, value)
            is String -> setString(index + 1, value)
            else -> throw IllegalArgumentException("Unsupported parameter type ${value::class}")
        }
    }
}

internal fun ResultSet.stringOrNull(column: String): String? = getString(column)
