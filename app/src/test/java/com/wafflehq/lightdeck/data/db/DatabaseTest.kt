package com.wafflehq.lightdeck.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DatabaseTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        AppDatabase::class.java,
    ).allowMainThreadQueries().build()
    private val dao = database.presetDao()

    @After
    fun tearDown() = database.close()

    private fun entity(name: String, groupId: String = "g", sortOrder: Int = 0) =
        PresetEntity(name = name, groupId = groupId, brightness = 50, colorMode = ColorModes.TEMPERATURE, mirek = 300, colorX = null, colorY = null, sortOrder = sortOrder)

    @Test
    fun `presets are ordered by group and position`() = runTest {
        dao.insert(entity("B", sortOrder = 1))
        dao.insert(entity("A", sortOrder = 0))
        dao.insert(entity("Z", groupId = "a", sortOrder = 5))

        assertEquals(listOf("Z", "A", "B"), dao.observeAll().first().map { it.name })
        assertEquals(listOf("A", "B"), dao.forGroup("g").map { it.name })
        assertEquals(1, dao.maxSortOrder("g"))
        assertEquals(-1, dao.maxSortOrder("empty"))
    }

    @Test
    fun `insert at end update and delete`() = runTest {
        val first = dao.insertAtEnd(entity("A", sortOrder = 9))
        val second = dao.insertAtEnd(entity("B", sortOrder = 9))
        assertEquals(listOf(0, 1), dao.forGroup("g").map { it.sortOrder })

        dao.update(dao.byId(first)!!.copy(name = "A2"))
        dao.updateAll(listOf(dao.byId(second)!!.copy(sortOrder = 0), dao.byId(first)!!.copy(sortOrder = 1)))
        assertEquals(listOf("B", "A2"), dao.forGroup("g").map { it.name })

        dao.delete(first)
        assertNull(dao.byId(first))
    }

    @Test
    fun `seeding stores presets and marks groups once`() = runTest {
        dao.seed(listOf(entity("A"), entity("B", groupId = "h")), listOf(SeededGroupEntity("g"), SeededGroupEntity("h")))
        dao.markSeeded(listOf(SeededGroupEntity("g")))

        assertEquals(setOf("g", "h"), dao.seededGroupIds().toSet())
        assertEquals(2, dao.observeAll().first().size)
    }

    @Test
    fun `exported schema of the current version matches the entities`() {
        helper.createDatabase(TEST_DB, AppDatabase.VERSION).use { db ->
            db.execSQL(
                "INSERT INTO presets (name, group_id, brightness, color_mode, mirek, color_x, color_y, sort_order) " +
                    "VALUES ('Hell', 'g', 100, 'temperature', 288, NULL, NULL, 0)",
            )
            db.execSQL("INSERT INTO seeded_groups (group_id) VALUES ('g')")
        }
        helper.runMigrationsAndValidate(TEST_DB, AppDatabase.VERSION, true).use { db ->
            db.query("SELECT COUNT(*) FROM presets").use { cursor ->
                cursor.moveToFirst()
                assertEquals(1, cursor.getInt(0))
            }
        }
    }

    @Test
    fun `migration from version 1 keeps presets and creates the event table`() {
        helper.createDatabase(TEST_DB, 1).use { db ->
            db.execSQL(
                "INSERT INTO presets (name, group_id, brightness, color_mode, mirek, color_x, color_y, sort_order) " +
                    "VALUES ('Hell', 'g', 100, 'temperature', 288, NULL, NULL, 0)",
            )
            db.execSQL("INSERT INTO seeded_groups (group_id) VALUES ('g')")
        }
        helper.runMigrationsAndValidate(TEST_DB, 2, true, MIGRATION_1_2).use { db ->
            db.query("SELECT name FROM presets").use { cursor ->
                cursor.moveToFirst()
                assertEquals("Hell", cursor.getString(0))
            }
            db.query("SELECT group_id FROM seeded_groups").use { cursor ->
                cursor.moveToFirst()
                assertEquals("g", cursor.getString(0))
            }
            db.execSQL("INSERT INTO light_events (light_id, light_name, timestamp, level, source) VALUES ('l', 'Lamp', 1, 50, 'APP')")
            db.query("SELECT COUNT(*) FROM light_events").use { cursor ->
                cursor.moveToFirst()
                assertEquals(1, cursor.getInt(0))
            }
        }
    }

    @Test
    fun `all migrations lead to the current version`() {
        assertEquals(AppDatabase.VERSION, AppMigrations.maxOf { it.endVersion })
        assertEquals(1, AppMigrations.minOf { it.startVersion })
    }

    @Test
    fun `light event queries return the latest state and ranges`() = runTest {
        val events = database.lightEventDao()
        fun event(light: String, at: Long, level: Int) = LightEventEntity(lightId = light, lightName = light, timestamp = at, level = level, source = "APP")
        events.insertAll(listOf(event("a", 10, 0), event("a", 20, 50), event("b", 5, 100), event("b", 30, 0), event("a", 40, 70)))

        assertEquals(mapOf("a" to 70, "b" to 0), events.latestPerLight().associate { it.lightId to it.level })
        assertEquals(mapOf("a" to 50, "b" to 100), events.latestBefore(25).associate { it.lightId to it.level })
        assertEquals(listOf(20L, 30L), events.observeBetween(15, 35).first().map { it.timestamp })

        events.deleteOlderThan(25)
        assertEquals(listOf(30L, 40L), events.observeBetween(0, 100).first().map { it.timestamp })
    }

    private companion object {
        const val TEST_DB = "schema-test.db"
    }
}
