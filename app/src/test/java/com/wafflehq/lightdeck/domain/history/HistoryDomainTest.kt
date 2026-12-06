package com.wafflehq.lightdeck.domain.history

import com.wafflehq.lightdeck.testutil.light
import com.wafflehq.lightdeck.testutil.sampleSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class HistoryDomainTest {

    private val utc = ZoneId.of("UTC")
    private val hour = 3_600_000L

    @Test
    fun `level is zero when off and rounded and clamped when on`() {
        assertEquals(0, light("a", isOn = false, brightness = 80f).level())
        assertEquals(64, light("a", isOn = true, brightness = 63.6f).level())
        assertEquals(1, light("a", isOn = true, brightness = 0f).level())
        assertEquals(100, light("a", isOn = true, brightness = 140f).level())
    }

    @Test
    fun `detector reports first sightings as unknown and changes with their source`() {
        val snapshot = sampleSnapshot().copy(lastButtonPressAt = 9_000L)
        val first = LightEventDetector.changes(emptyMap(), snapshot, 10_000L)
        assertEquals(3, first.size)
        assertTrue(first.all { it.source == ChangeSource.UNKNOWN })

        val previous = first.associateBy { it.lightId }.toMutableMap()
        previous["l1"] = previous.getValue("l1").copy(level = 0)
        previous["l2"] = previous.getValue("l2").copy(level = 60)
        val changes = LightEventDetector.changes(previous, snapshot, 10_000L, lastObservedAt = 5_000L)

        assertEquals(listOf("l1"), changes.map { it.lightId })
        assertEquals(ChangeSource.SWITCH, changes.single().source)
        assertEquals(60, changes.single().level)
    }

    @Test
    fun `classifier prefers own commands then switches then motion then external`() {
        val snapshot = sampleSnapshot().copy(lastButtonPressAt = 9_000L, lastMotionAt = 9_500L)
        fun classify(s: com.wafflehq.lightdeck.domain.model.HomeSnapshot = snapshot, origin: ChangeOrigin = ChangeOrigin(), observed: Long? = 8_000L) =
            ChangeSourceClassifier.classify(s, 10_000L, observed, origin)

        assertEquals(ChangeSource.WIDGET, classify(origin = ChangeOrigin(appCommandAt = 9_900L, widgetCommandAt = 9_800L)))
        assertEquals(ChangeSource.APP, classify(origin = ChangeOrigin(appCommandAt = 9_900L)))
        assertEquals(ChangeSource.SWITCH, classify())
        assertEquals(ChangeSource.MOTION, classify(snapshot.copy(lastButtonPressAt = null)))
        assertEquals(ChangeSource.EXTERNAL, classify(snapshot.copy(lastButtonPressAt = 1_000L, lastMotionAt = null)))
        assertEquals(ChangeSource.EXTERNAL, classify(snapshot.copy(lastButtonPressAt = null, lastMotionAt = null), observed = null))
    }

    @Test
    fun `statistics split time into on off and brightness buckets`() {
        val events = listOf(
            LightEvent("a", "Lamp", 0, 0, ChangeSource.UNKNOWN),
            LightEvent("a", "Lamp", 2 * hour, 100, ChangeSource.SWITCH),
            LightEvent("a", "Lamp", 3 * hour, 20, ChangeSource.APP),
            LightEvent("a", "Lamp", 4 * hour, 0, ChangeSource.APP),
            LightEvent("a", "Lamp", 5 * hour, 50, ChangeSource.EXTERNAL),
        )

        val stats = StatisticsCalculator.calculate(events, 0, 6 * hour, utc)
        val lamp = stats.lights.single()

        assertEquals(6 * hour, lamp.trackedMillis)
        assertEquals(3 * hour, lamp.onMillis)
        assertEquals(3 * hour, lamp.offMillis)
        assertEquals(0.5f, lamp.onShare, 0.001f)
        assertEquals((100 * hour + 20 * hour + 50 * hour) / 3f / hour, lamp.averageLevel!!, 0.01f)
        assertEquals(mapOf(ChangeSource.SWITCH to 1, ChangeSource.EXTERNAL to 1), lamp.switchOnBySource)
        assertEquals(2, lamp.switchOnCount)
        assertEquals(3 * hour, lamp.bucketMillis[LevelBucket.OFF] ?: 0)
        assertEquals(hour, lamp.bucketMillis[LevelBucket.DIM])
        assertEquals(hour, lamp.bucketMillis[LevelBucket.SOFT])
        assertEquals(hour, lamp.bucketMillis[LevelBucket.FULL])
        assertEquals(3 * hour, stats.totalOnMillis)
        assertEquals(mapOf(ChangeSource.SWITCH to 1, ChangeSource.EXTERNAL to 1), stats.switchOnBySource)
        assertEquals(5 * hour, stats.recentChanges.first().timestamp)
        assertEquals(1, stats.daily.size)
        assertEquals(3 * hour, stats.daily.single().onMillis)
        assertEquals(hour, stats.hourlyOnMillis[2])
        assertEquals(0L, stats.hourlyOnMillis[4])
    }

    @Test
    fun `a baseline event before the range starts the range in its state`() {
        val events = listOf(
            LightEvent("a", "Lamp", -hour, 80, ChangeSource.UNKNOWN),
            LightEvent("a", "Lamp", hour, 0, ChangeSource.APP),
        )

        val lamp = StatisticsCalculator.calculate(events, 0, 2 * hour, utc).lights.single()

        assertEquals(hour, lamp.onMillis)
        assertEquals(0, lamp.switchOnCount)
    }

    @Test
    fun `events after the range and lights without events are ignored and days are split`() {
        val day = 24 * hour
        val events = listOf(
            LightEvent("a", "Lamp", day - hour, 100, ChangeSource.APP),
            LightEvent("b", "Later", 10 * day, 100, ChangeSource.APP),
        )

        val stats = StatisticsCalculator.calculate(events, 0, 2 * day, utc)

        assertEquals(listOf("Lamp"), stats.lights.map { it.name })
        assertEquals(listOf(hour, day), stats.daily.map { it.onMillis })
        assertNull(StatisticsCalculator.calculate(events.drop(1), 0, day, utc).lights.firstOrNull()?.averageLevel)
        assertTrue(StatisticsCalculator.calculate(emptyList(), 0, day, utc).isEmpty)
    }

    @Test
    fun `lights that were never on have no average`() {
        val events = listOf(LightEvent("a", "Lamp", 0, 0, ChangeSource.UNKNOWN))
        val lamp = StatisticsCalculator.calculate(events, 0, hour, utc).lights.single()
        assertNull(lamp.averageLevel)
        assertEquals(0f, lamp.onShare, 0f)
        assertEquals(0f, LightStatistics("x", "x", emptyList(), 0, 0, null, emptyMap(), emptyMap()).onShare, 0f)
    }

    @Test
    fun `sessions pair switch on and off with their sources and keep brightness changes inside one session`() {
        fun event(at: Long, level: Int, source: ChangeSource) = LightEvent("a", "Lamp", at * hour, level, source)
        val events = listOf(
            event(0, 0, ChangeSource.UNKNOWN),
            event(1, 50, ChangeSource.SWITCH),
            event(2, 80, ChangeSource.APP),
            event(3, 0, ChangeSource.MOTION),
            event(5, 30, ChangeSource.WIDGET),
        )
        val sessions = StatisticsCalculator.calculate(events, 0, 6 * hour, utc).lights.single().sessions

        assertEquals(2, sessions.size)
        val ongoing = sessions[0]
        assertTrue(ongoing.isOngoing)
        assertEquals(hour, ongoing.durationMillis)
        assertEquals(ChangeSource.WIDGET, ongoing.turnedOnBy)
        assertNull(ongoing.turnedOffBy)
        val finished = sessions[1]
        assertEquals(2 * hour, finished.durationMillis)
        assertEquals(ChangeSource.SWITCH, finished.turnedOnBy)
        assertEquals(ChangeSource.MOTION, finished.turnedOffBy)
    }

    @Test
    fun `sessions that ended before the range are excluded`() {
        fun event(at: Long, level: Int) = LightEvent("a", "Lamp", at * hour, level, ChangeSource.APP)
        val events = listOf(event(0, 50), event(1, 0), event(5, 50), event(6, 0))
        val sessions = StatisticsCalculator.calculate(events, 3 * hour, 8 * hour, utc).lights.single().sessions
        assertEquals(1, sessions.size)
        assertEquals(5 * hour, sessions.single().start)
    }
}
