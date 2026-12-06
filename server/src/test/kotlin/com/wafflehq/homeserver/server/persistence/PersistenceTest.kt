package com.wafflehq.homeserver.server.persistence

import com.wafflehq.homeserver.server.persistence.Migrations.userVersion
import com.wafflehq.homeserver.server.testutil.MutableTime
import com.wafflehq.homeserver.server.testutil.migratedDatabase
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.homeserver.shared.model.ServerSettingsDto
import com.wafflehq.homeserver.shared.routine.DelayAction
import com.wafflehq.homeserver.shared.routine.MotionTrigger
import com.wafflehq.homeserver.shared.routine.RoutineDto
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MigrationsTest {

    private fun columns(db: Database, table: String): List<String> = db.blocking { conn ->
        conn.select("PRAGMA table_info($table)") { it.getString("name") }
    }

    private fun indexes(db: Database, table: String): List<String> = db.blocking { conn ->
        conn.select("PRAGMA index_list($table)") { it.getString("name") }
    }

    @Test
    fun `migration 1 creates the full schema`() {
        val db = Database.inMemory()
        assertEquals(0, db.blocking { it.userVersion() })
        assertEquals(1, Migrations.migrate(db))
        assertEquals(listOf("key", "value"), columns(db, "settings"))
        assertEquals(
            listOf("id", "name", "enabled", "definition", "last_run_at", "last_result", "created_at", "updated_at"),
            columns(db, "routines"),
        )
        assertEquals(listOf("address", "name", "created_at"), columns(db, "valves"))
        assertEquals(
            listOf("id", "timestamp", "source", "type", "subject_id", "subject_name", "value", "message"),
            columns(db, "events"),
        )
        assertTrue(indexes(db, "events").containsAll(listOf("idx_events_timestamp", "idx_events_source_id")))
        assertEquals(Migrations.latestVersion, db.blocking { it.userVersion() })
    }

    @Test
    fun `migration is idempotent and keeps data`() {
        val db = migratedDatabase()
        db.blocking { it.update("INSERT INTO settings(key, value) VALUES('a', 'b')") }
        assertEquals(1, Migrations.migrate(db))
        assertEquals(listOf("b"), db.blocking { conn -> conn.select("SELECT value FROM settings") { it.getString(1) } })
    }

    @Test
    fun `newer schema is rejected`() {
        val db = Database.inMemory()
        db.blocking { it.update("PRAGMA user_version = 99") }
        assertFailsWith<UnsupportedSchemaException> { Migrations.migrate(db) }
    }

    @Test
    fun `failing migration is rolled back`() {
        val db = Database.inMemory()
        val broken = listOf(Migration(1, listOf("CREATE TABLE ok_table (id INTEGER)", "NOT VALID SQL")))
        assertFailsWith<Exception> { Migrations.migrate(db, broken) }
        assertEquals(0, db.blocking { it.userVersion() })
        assertEquals(emptyList(), db.blocking { conn -> conn.select("SELECT name FROM sqlite_master WHERE name = 'ok_table'") { it.getString(1) } })
    }

    @Test
    fun `migrations run in order on a file database`() {
        val dir = Files.createTempDirectory("hs-db")
        val url = "jdbc:sqlite:${dir.resolve("test.db")}"
        Database.open(url).use { Migrations.migrate(it) }
        Database.open(url).use { db ->
            assertEquals(1, db.blocking { it.userVersion() })
            val steps = listOf(Migrations.all.first(), Migration(2, listOf("ALTER TABLE valves ADD COLUMN note TEXT")))
            assertEquals(2, Migrations.migrate(db, steps))
            assertTrue("note" in columns(db, "valves"))
        }
    }

    @Test
    fun `unsupported parameter types are rejected`() {
        val db = migratedDatabase()
        assertFailsWith<IllegalArgumentException> { db.blocking { it.update("SELECT ?", Any()) } }
    }

    @Test
    fun `transaction rolls back on error`() = runTest {
        val db = migratedDatabase()
        assertFailsWith<IllegalStateException> {
            db.transaction { conn ->
                conn.update("INSERT INTO settings(key, value) VALUES('x', 'y')")
                error("boom")
            }
        }
        assertEquals(emptyList(), db.query { conn -> conn.select("SELECT key FROM settings") { it.getString(1) } })
        db.transaction { conn -> conn.update("INSERT INTO settings(key, value) VALUES(?, ?)", "k", 1.5) }
        assertEquals(listOf("1.5"), db.query { conn -> conn.select("SELECT value FROM settings") { it.getString(1) } })
    }
}

class RepositoriesTest {
    private val db = migratedDatabase()
    private val time = MutableTime(Instant.parse("2026-12-05T10:00:00Z"))

    @Test
    fun `settings store bridge and server settings`() = runTest {
        val repo = SettingsRepository(db)
        assertNull(repo.bridge())
        assertEquals(ServerSettingsDto(), repo.serverSettings())
        val bridge = StoredBridge("10.0.0.2", "key", "client", "sha256/pin", "id", "Bridge")
        repo.saveBridge(bridge)
        assertEquals(bridge, repo.bridge())
        repo.saveBridge(null)
        assertNull(repo.bridge())
        repo.saveServerSettings(ServerSettingsDto(52.5, 13.4, 5, 7))
        assertEquals(ServerSettingsDto(52.5, 13.4, 5, 7), repo.serverSettings())
        repo.put("hue.bridge", "{broken")
        assertNull(repo.bridge())
        repo.put("server.settings", "{broken")
        assertEquals(ServerSettingsDto(), repo.serverSettings())
    }

    @Test
    fun `valves are stored and renamed`() = runTest {
        val repo = ValveRepository(db, time)
        repo.upsert(StoredValve("AA:BB:CC:DD:EE:FF", "Bad"))
        repo.upsert(StoredValve("11:22:33:44:55:66", "arbeitszimmer"))
        assertEquals(listOf("arbeitszimmer", "Bad"), repo.all().map { it.name })
        repo.upsert(StoredValve("AA:BB:CC:DD:EE:FF", "Badezimmer"))
        assertEquals("Badezimmer", repo.find("AA:BB:CC:DD:EE:FF")?.name)
        assertTrue(repo.delete("AA:BB:CC:DD:EE:FF"))
        assertFalse(repo.delete("AA:BB:CC:DD:EE:FF"))
        assertNull(repo.find("AA:BB:CC:DD:EE:FF"))
    }

    @Test
    fun `routines round trip with metadata`() = runTest {
        val repo = RoutineRepository(db, time)
        val created = repo.create(
            RoutineDto(id = "ignored", name = "  Flur  ", triggers = listOf(MotionTrigger("m")), actions = listOf(DelayAction(1)), lastRunAt = "x"),
        )
        assertEquals("Flur", created.name)
        assertNull(created.lastRunAt)
        assertTrue(created.id.isNotBlank())
        val updated = repo.update(created.id, created.copy(name = "Flur 2", cooldownSeconds = 30))
        assertEquals("Flur 2", updated?.name)
        assertEquals(30, updated?.cooldownSeconds)
        assertNull(repo.update("missing", created))
        assertEquals(false, repo.setEnabled(created.id, false)?.enabled)
        assertNull(repo.setEnabled("missing", true))
        repo.recordRun(created.id, Instant.parse("2026-12-05T11:00:00Z"), "ok")
        val stored = assertNotNull(repo.find(created.id))
        assertEquals("2026-12-05T11:00:00Z", stored.lastRunAt)
        assertEquals("ok", stored.lastResult)
        assertEquals(1, repo.all().size)
        assertTrue(repo.delete(created.id))
        assertFalse(repo.delete(created.id))
    }

    @Test
    fun `events are paged newest first and pruned`() = runTest {
        val repo = EventRepository(db)
        val base = Instant.parse("2026-12-01T00:00:00Z")
        repeat(5) { index ->
            repo.append(
                base.plusSeconds(index * 3600L),
                NewEvent(if (index % 2 == 0) EventSource.HUE else EventSource.VALVE, "t$index", "s", "n", "v", "m"),
            )
        }
        val first = repo.page(null, 2, null)
        assertEquals(listOf("t4", "t3"), first.map { it.type })
        assertEquals("2026-12-01T04:00:00Z", first.first().timestamp)
        assertEquals(listOf("t2", "t1"), repo.page(first.last().id, 2, null).map { it.type })
        assertEquals(listOf("t4", "t2", "t0"), repo.page(null, 10, EventSource.HUE).map { it.type })
        assertEquals(listOf("t1"), repo.page(4, 10, EventSource.VALVE).map { it.type })
        assertEquals(2, repo.pruneBefore(base.plusSeconds(7200)))
        assertEquals(3, repo.page(null, 10, null).size)
    }
}
