package com.wafflehq.lightdeck.data.history

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.wafflehq.lightdeck.data.db.AppDatabase
import com.wafflehq.lightdeck.data.db.LightEventEntity
import com.wafflehq.lightdeck.domain.history.ChangeOrigin
import com.wafflehq.lightdeck.domain.history.ChangeSource
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.testutil.FakeApiFactory
import com.wafflehq.lightdeck.testutil.FakeHueApi
import com.wafflehq.lightdeck.testutil.SampleConnection
import com.wafflehq.lightdeck.testutil.light
import com.wafflehq.lightdeck.testutil.sampleSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class LightHistoryRepositoryTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        AppDatabase::class.java,
    ).allowMainThreadQueries().build()
    private val dao = database.lightEventDao()
    private var now = 1_000L
    private val notified = mutableListOf<List<com.wafflehq.lightdeck.domain.history.LightEvent>>()
    private val history = LightHistoryRepository(dao, { now }, { ZoneId.of("UTC") }, { notified += it })

    @After
    fun tearDown() = database.close()

    private fun snapshot(on: Boolean, brightness: Float = 80f): HomeSnapshot =
        HomeSnapshot.Empty.copy(lights = listOf(light("l1", "Lamp", isOn = on, brightness = brightness)))

    @Test
    fun `notifier receives only external on off switches`() = runTest {
        history.onSnapshot(snapshot(on = false), ChangeOrigin())
        now = 2_000L
        history.onSnapshot(snapshot(on = true), ChangeOrigin(appCommandAt = 1_900L))
        now = 3_000L
        history.onSnapshot(snapshot(on = false), ChangeOrigin())
        now = 4_000L
        history.onSnapshot(snapshot(on = false, brightness = 10f), ChangeOrigin())

        val switches = notified.flatten()
        assertEquals(listOf(0), switches.map { it.level })
        assertEquals(ChangeSource.EXTERNAL, switches.single().source)
    }

    @Test
    fun `only changes are stored and new events carry their source`() = runTest {
        history.onSnapshot(snapshot(on = false), ChangeOrigin())
        now = 2_000L
        history.onSnapshot(snapshot(on = false), ChangeOrigin())
        now = 3_000L
        history.onSnapshot(snapshot(on = true), ChangeOrigin(appCommandAt = 2_900L))
        now = 4_000L
        history.onSnapshot(snapshot(on = true), ChangeOrigin())

        val stored = dao.observeBetween(0, 10_000).first()
        assertEquals(listOf(0, 80), stored.map { it.level })
        assertEquals(listOf("UNKNOWN", "APP"), stored.map { it.source })
    }

    @Test
    fun `observe builds statistics from the baseline and the range`() = runTest {
        dao.insertAll(
            listOf(
                LightEventEntity(lightId = "l1", lightName = "Lamp", timestamp = 100, level = 100, source = "APP"),
                LightEventEntity(lightId = "l1", lightName = "Lamp", timestamp = 600, level = 0, source = "bogus"),
            ),
        )

        val stats = history.observe(from = 500, to = 1_000).first()

        val lamp = stats.lights.single()
        assertEquals(100L, lamp.onMillis)
        assertEquals(ChangeSource.UNKNOWN, stats.recentChanges.single().source)
    }

    @Test
    fun `purge removes old events`() = runTest {
        history.onSnapshot(snapshot(on = true), ChangeOrigin())
        history.purgeOlderThan(2_000L)
        assertTrue(dao.latestPerLight().isEmpty())
    }

    @Test
    fun `sync stores a fetched snapshot and reports unreachable bridges`() = runTest {
        val api = FakeHueApi(sampleSnapshot())
        val sync = HistorySync(FakeApiFactory(api).source(MutableStateFlow(SampleConnection)), history, history) { now }

        assertTrue(sync.sync())
        assertEquals(3, dao.latestPerLight().size)

        api.fetchError = java.io.IOException("down")
        assertFalse(HistorySync(FakeApiFactory(api).source(MutableStateFlow(SampleConnection)), history, history).sync())
    }

    @Test
    fun `sync without connection succeeds and composite forwards to all observers`() = runTest {
        assertTrue(HistorySync(FakeApiFactory().source(MutableStateFlow(null)), history, history).sync())

        val seen = mutableListOf<String>()
        val composite = CompositeSnapshotObserver(listOf(SnapshotObserver { _, _ -> seen += "a" }, SnapshotObserver { _, _ -> seen += "b" }))
        composite.onSnapshot(HomeSnapshot.Empty, ChangeOrigin())
        SnapshotObserver.None.onSnapshot(HomeSnapshot.Empty, ChangeOrigin())
        assertEquals(listOf("a", "b"), seen)
    }
}
