package com.wafflehq.homeserver.server.history

import com.wafflehq.homeserver.server.persistence.Database
import com.wafflehq.homeserver.server.persistence.LightHistoryRepository
import com.wafflehq.homeserver.server.persistence.SensorHistoryRepository
import com.wafflehq.homeserver.server.persistence.SensorRepository
import com.wafflehq.homeserver.server.persistence.SensorSampleRecord
import com.wafflehq.homeserver.server.persistence.StoredSensor
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.homeserver.server.persistence.LightLevelRecord
import com.wafflehq.homeserver.server.persistence.Migrations
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.server.persistence.StoredValve
import com.wafflehq.homeserver.server.persistence.ValveHistoryRepository
import com.wafflehq.homeserver.server.persistence.ValveRepository
import com.wafflehq.homeserver.server.persistence.ValveSampleRecord
import com.wafflehq.homeserver.server.testutil.MutableTime
import com.wafflehq.homeserver.server.testutil.migratedDatabase
import com.wafflehq.homeserver.shared.model.HistoryLimits
import com.wafflehq.homeserver.shared.model.HistoryResolution
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightDto
import com.wafflehq.homeserver.shared.model.ServerSettingsDto
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

private const val HOUR = HistoryLimits.HOUR_MILLIS
private val BERLIN = ZoneId.of("Europe/Berlin")

private fun at(text: String) = Instant.parse(text).toEpochMilli()

class HistoryWindowTest {

    @Test
    fun `hour buckets start at full hours and end at the window end`() {
        val window = HistoryWindow.of(at("2026-12-07T10:30:00Z"), at("2026-12-07T13:00:00Z"), HistoryResolution.HOUR, BERLIN)
        assertEquals(listOf(at("2026-12-07T10:00:00Z"), at("2026-12-07T11:00:00Z"), at("2026-12-07T12:00:00Z")), window.bucketStarts)
        assertEquals(at("2026-12-07T13:00:00Z"), window.bucketEnd(2))
        assertEquals(0, window.firstBucketAt(0))
        assertEquals(1, window.firstBucketAt(at("2026-12-07T11:00:00Z")))
        assertEquals(2, window.firstBucketAt(at("2026-12-07T12:59:00Z")))
    }

    @Test
    fun `fine buckets start at full five minutes and full minutes`() {
        val five = HistoryWindow.of(at("2026-12-07T10:07:30Z"), at("2026-12-07T10:20:00Z"), HistoryResolution.FIVE_MINUTES, BERLIN)
        assertEquals(listOf(at("2026-12-07T10:05:00Z"), at("2026-12-07T10:10:00Z"), at("2026-12-07T10:15:00Z")), five.bucketStarts)
        val minute = HistoryWindow.of(at("2026-12-07T10:07:30Z"), at("2026-12-07T10:10:00Z"), HistoryResolution.MINUTE, BERLIN)
        assertEquals(listOf(at("2026-12-07T10:07:00Z"), at("2026-12-07T10:08:00Z"), at("2026-12-07T10:09:00Z")), minute.bucketStarts)
    }

    @Test
    fun `day buckets follow local midnight across daylight saving`() {
        val window = HistoryWindow.of(at("2026-03-28T12:00:00Z"), at("2026-03-30T12:00:00Z"), HistoryResolution.DAY, BERLIN)
        assertEquals(listOf(at("2026-03-27T23:00:00Z"), at("2026-03-28T23:00:00Z"), at("2026-03-29T22:00:00Z")), window.bucketStarts)
    }

    @Test
    fun `invalid windows are rejected`() {
        assertFailsWith<IllegalArgumentException> { HistoryWindow.of(10, 10, HistoryResolution.HOUR, BERLIN) }
        assertFailsWith<IllegalArgumentException> { HistoryWindow.of(0, 2_000 * HOUR, HistoryResolution.HOUR, ZoneOffset.UTC) }
    }

    @Test
    fun `slices are clipped to the window and the present`() {
        val window = HistoryWindow.of(0, 4 * HOUR, HistoryResolution.HOUR, ZoneOffset.UTC, now = 2 * HOUR + 1_000)
        val slices = mutableListOf<Pair<Int, Long>>()
        window.forEachSlice(-HOUR, 10 * HOUR) { bucket, millis -> slices += bucket to millis }
        assertEquals(listOf(0 to HOUR, 1 to HOUR, 2 to 1_000L), slices)
        window.forEachSlice(3 * HOUR, 4 * HOUR) { _, _ -> error("future") }
        window.forEachSlice(-2 * HOUR, -HOUR) { _, _ -> error("past") }
    }
}

class HistoryCalculatorTest {
    private val window = HistoryWindow.of(0, 4 * HOUR, HistoryResolution.HOUR, ZoneOffset.UTC, now = 7 * HOUR / 2)

    @Test
    fun `light on time is split into buckets and sorted by usage`() {
        val records = listOf(
            LightLevelRecord("a", "Desk", -HOUR, 50),
            LightLevelRecord("a", "Desk", HOUR / 2, 0),
            LightLevelRecord("a", "Desk", HOUR, 80),
            LightLevelRecord("a", "Desk", 5 * HOUR / 2, 0),
            LightLevelRecord("a", "Desk", 3 * HOUR, 30),
            LightLevelRecord("b", "Hall", HOUR / 4, 100),
            LightLevelRecord("c", "Cellar", -2 * HOUR, 0),
        )
        val result = HistoryCalculator.lights(records, window, mapOf("a" to "Desk renamed"))
        assertEquals(listOf("b", "a", "c"), result.map { it.lightId })
        val hall = result[0]
        assertEquals(13 * HOUR / 4, hall.onMillis)
        assertEquals(listOf(3 * HOUR / 4, HOUR, HOUR, HOUR / 2), hall.bucketOnMillis)
        assertEquals(0, hall.switchOns)
        val desk = result[1]
        assertEquals("Desk renamed", desk.name)
        assertEquals(5 * HOUR / 2, desk.onMillis)
        assertEquals(listOf(HOUR / 2, HOUR, HOUR / 2, HOUR / 2), desk.bucketOnMillis)
        assertEquals(2, desk.switchOns)
        assertEquals("Cellar", result[2].name)
        assertEquals(0L, result[2].onMillis)
    }

    @Test
    fun `valve opening is a time weighted average with gaps`() {
        val records = listOf(
            ValveSampleRecord("AA", "Bad", -HOUR / 2, 40),
            ValveSampleRecord("AA", "Bad", HOUR / 2, 60),
            ValveSampleRecord("AA", "Bad", 2 * HOUR, null),
            ValveSampleRecord("AA", "Bad", 3 * HOUR, 0),
            ValveSampleRecord("BB", "Flur", -10 * HOUR, 30),
        )
        val full = HistoryWindow.of(0, 4 * HOUR, HistoryResolution.HOUR, ZoneOffset.UTC)
        val result = HistoryCalculator.valves(records, full, holdMillis = HOUR, names = mapOf("BB" to "Arbeitszimmer"))
        assertEquals(listOf("Arbeitszimmer", "Bad"), result.map { it.name })
        val idle = result[0]
        assertNull(idle.averagePercent)
        assertNull(idle.maxPercent)
        assertEquals(0, idle.samples)
        assertEquals(listOf<Double?>(null, null, null, null), idle.bucketAveragePercent)
        val bath = result[1]
        assertEquals(listOf(50.0, 60.0, null, 0.0), bath.bucketAveragePercent)
        assertEquals(32.0, bath.averagePercent)
        assertEquals(60, bath.maxPercent)
        assertEquals(3, bath.samples)
    }
}

class HistoryQueryTest {
    private val now = 100 * HistoryLimits.DAY_MILLIS

    @Test
    fun `defaults depend on the resolution`() {
        assertEquals(HistoryQuery(now - HistoryLimits.DAY_MILLIS, now, HistoryResolution.HOUR), HistoryQuery.parse(null, null, null, now))
        assertEquals(HistoryQuery(now - 7 * HistoryLimits.DAY_MILLIS, now, HistoryResolution.DAY), HistoryQuery.parse(null, null, "day", now))
        assertEquals(HistoryQuery(5, 10, HistoryResolution.HOUR), HistoryQuery.parse("5", "10", "HOUR", now))
        assertEquals(
            HistoryQuery(now - HistoryLimits.DAY_MILLIS, now, HistoryResolution.FIVE_MINUTES),
            HistoryQuery.parse(null, null, "five_minutes", now),
        )
        assertEquals(
            HistoryQuery(now - 6 * HistoryLimits.HOUR_MILLIS, now, HistoryResolution.MINUTE),
            HistoryQuery.parse(null, null, "minute", now),
        )
    }

    @Test
    fun `invalid queries are rejected`() {
        listOf(
            { HistoryQuery.parse(null, null, "week", now) },
            { HistoryQuery.parse("x", null, null, now) },
            { HistoryQuery.parse(null, "y", null, now) },
            { HistoryQuery.parse("10", "10", null, now) },
            { HistoryQuery.parse("0", (401 * HistoryLimits.DAY_MILLIS).toString(), "day", now) },
        ).forEach { assertFailsWith<IllegalArgumentException> { it() } }
    }
}

class HistoryServiceTest {
    private val db = migratedDatabase()
    private val time = MutableTime(Instant.parse("2026-12-07T10:00:00Z"))
    private val settings = SettingsRepository(db)
    private val valveDirectory = ValveRepository(db, time)
    private val lightRepository = LightHistoryRepository(db)
    private val valveRepository = ValveHistoryRepository(db)

    private fun service(database: Database = db) = HistoryService(
        LightHistoryRepository(database), ValveHistoryRepository(database), ValveRepository(database, time), SettingsRepository(database), time,
        SensorHistoryRepository(database), SensorRepository(database, time),
    )

    private fun light(id: String, on: Boolean, brightness: Double? = 50.0, reachable: Boolean? = true) =
        LightDto(id = id, deviceId = null, name = "Light $id", on = on, brightness = brightness, reachable = reachable)

    @Test
    fun `light levels depend on power reachability and brightness`() {
        assertEquals(50, HistoryService.levelOf(light("a", true, 49.6)))
        assertEquals(1, HistoryService.levelOf(light("a", true, 0.2)))
        assertEquals(100, HistoryService.levelOf(light("a", true, null, null)))
        assertEquals(0, HistoryService.levelOf(light("a", false)))
        assertEquals(0, HistoryService.levelOf(light("a", true, reachable = false)))
    }

    @Test
    fun `sensor history averages climate values and sums open times`() = runTest {
        val history = service()
        val sensors = SensorRepository(db, time)
        sensors.save(StoredSensor("A", "Room", SensorKind.CLIMATE))
        sensors.save(StoredSensor("B", "Door", SensorKind.CONTACT))
        val hour = 3_600_000L
        val start = time.now().toEpochMilli() - 2 * hour
        history.record(SensorSampleRecord("A", start, 20.0, 40))
        history.record(SensorSampleRecord("A", start + hour / 2, 22.0, 60))
        history.record(SensorSampleRecord("B", start, contactOpen = false))
        history.record(SensorSampleRecord("B", start + hour / 2, contactOpen = true))
        history.record(SensorSampleRecord("B", start + hour, contactOpen = false))
        history.record(SensorSampleRecord("gone", start, 1.0))

        val report = history.sensorReport(HistoryQuery(start, start + 2 * hour, HistoryResolution.HOUR))

        assertEquals(listOf("Door", "Room"), report.sensors.map { it.name })
        val door = report.sensors.first()
        assertEquals(1, door.openings)
        assertEquals(listOf(hour / 2, 0L), door.bucketOpenMillis)
        val room = report.sensors.last()
        assertEquals(listOf(21.0, 22.0), room.bucketTemperature)
        assertEquals(listOf(50.0, 60.0), room.bucketHumidity)
        time.instant = time.instant.plusSeconds(500L * 86_400)
        assertEquals(3, history.prune())
    }

    @Test
    fun `only changed light levels are recorded`() = runTest {
        val history = service()
        assertEquals(0, history.recordLights(HomeSnapshotDto(), time.now()))
        val first = HomeSnapshotDto(lights = listOf(light("1", true), light("2", false), light("3", true, reachable = false), light("4", true, null)))
        assertEquals(4, history.recordLights(first, time.now()))
        assertEquals(0, history.recordLights(first, time.now()))
        val dimmed = first.copy(lights = first.lights.map { if (it.id == "1") it.copy(brightness = 75.0) else it })
        assertEquals(1, history.recordLights(dimmed, time.now()))
        assertEquals(1, history.recordLights(dimmed.copy(lights = dimmed.lights.filterNot { it.id == "4" }), time.now()))
        assertEquals(0, service().recordLights(dimmed.copy(lights = dimmed.lights.filterNot { it.id == "4" }), time.now()))
        assertEquals(mapOf("1" to 75, "2" to 0, "3" to 0, "4" to 0), lightRepository.latestPerLight().associate { it.lightId to it.level })
    }

    @Test
    fun `light report covers recorded snapshots`() = runTest {
        val history = service()
        val start = time.now()
        history.recordLights(HomeSnapshotDto(lights = listOf(light("1", true))), start)
        time.advanceSeconds(1800)
        history.recordLights(HomeSnapshotDto(lights = listOf(light("1", false).copy(name = "Renamed"))), time.now())
        time.advanceSeconds(1800)
        val report = history.lightReport(HistoryQuery(start.toEpochMilli() - HOUR, time.now().toEpochMilli(), HistoryResolution.HOUR))
        assertEquals(listOf(HOUR / 2), report.lights.map { it.onMillis })
        assertEquals("Renamed", report.lights.single().name)
        assertEquals(2, report.bucketStarts.size)
        assertEquals(HistoryResolution.HOUR, report.resolution)
    }

    @Test
    fun `valve samples are stored and reported with current names`() = runTest {
        val history = service()
        settings.saveServerSettings(ServerSettingsDto(valvePollMinutes = 60))
        valveDirectory.upsert(StoredValve("AA:BB:CC:DD:EE:FF", "Badezimmer"))
        val start = time.now()
        history.record("AA:BB:CC:DD:EE:FF", "Bad", ValveStatusDto(currentCelsius = 20.0, targetCelsius = 21.0, valvePercent = 20), start)
        time.advanceSeconds(3600)
        history.record("AA:BB:CC:DD:EE:FF", "Bad", ValveStatusDto(valvePercent = 80), time.now())
        time.advanceSeconds(3600)
        val stored = valveRepository.between(0, Long.MAX_VALUE)
        assertEquals(listOf(20, 80), stored.map { it.position })
        assertEquals(21.0, stored.first().targetCelsius)
        val report = history.valveReport(HistoryQuery(start.toEpochMilli(), time.now().toEpochMilli(), HistoryResolution.HOUR))
        val valve = report.valves.single()
        assertEquals("Badezimmer", valve.name)
        assertEquals(listOf<Double?>(20.0, 80.0), valve.bucketAveragePercent)
        assertEquals(50.0, valve.averagePercent)
        assertEquals(80, valve.maxPercent)
    }

    @Test
    fun `valve samples are written on change and at least every five minutes`() = runTest {
        val history = service()
        val address = "AA:BB:CC:DD:EE:FF"
        val steady = ValveStatusDto(currentCelsius = 20.0, targetCelsius = 21.0, valvePercent = 20)
        history.record(address, "Bad", steady, time.now())
        time.advanceSeconds(60)
        history.record(address, "Bad", steady.copy(currentCelsius = 20.1), time.now())
        assertEquals(1, valveRepository.between(0, Long.MAX_VALUE).size)
        history.record(address, "Bad", steady.copy(valvePercent = 45), time.now())
        assertEquals(listOf(20, 45), valveRepository.between(0, Long.MAX_VALUE).map { it.position })
        time.advanceSeconds(300)
        history.record(address, "Bad", steady.copy(valvePercent = 45, currentCelsius = 20.4), time.now())
        val stored = valveRepository.between(0, Long.MAX_VALUE)
        assertEquals(3, stored.size)
        assertEquals(20.4, stored.last().currentCelsius)
        time.advanceSeconds(10)
        history.record(address, "Bad", steady.copy(valvePercent = 45, targetCelsius = 18.0), time.now())
        assertEquals(4, valveRepository.between(0, Long.MAX_VALUE).size)
    }

    @Test
    fun `prune removes rows beyond retention`() = runTest {
        val history = service()
        val old = time.now().minusSeconds((HistoryLimits.RETENTION_DAYS + 1) * 86_400L)
        lightRepository.appendAll(listOf(LightLevelRecord("1", "A", old.toEpochMilli(), 10), LightLevelRecord("1", "A", old.toEpochMilli() + 1, 20)))
        valveRepository.append(ValveSampleRecord("AA", "Bad", old.toEpochMilli(), 10))
        assertEquals(2, history.prune())
        assertEquals(listOf(20), lightRepository.latestPerLight().map { it.level })
    }

    @Test
    fun `start records snapshots from the flow`() = runTest {
        val history = service()
        val snapshots = MutableSharedFlow<HomeSnapshotDto>()
        history.start(backgroundScope, snapshots)
        runCurrent()
        snapshots.emit(HomeSnapshotDto(lights = listOf(light("1", true))))
        runCurrent()
        assertEquals(listOf("1"), lightRepository.latestPerLight().map { it.lightId })
    }

    @Test
    fun `downtime after the last heartbeat does not count as light on time`() = runTest {
        val history = service()
        val start = time.now()
        history.recordLights(HomeSnapshotDto(lights = listOf(light("1", true), light("2", false))), start)
        time.advanceSeconds(1800)
        history.heartbeat()
        time.advanceSeconds(8 * 3600)

        val restarted = service()
        restarted.closeLightGap()
        restarted.recordLights(HomeSnapshotDto(lights = listOf(light("1", true), light("2", false))), time.now())
        time.advanceSeconds(1800)

        val report = restarted.lightReport(HistoryQuery(start.toEpochMilli(), time.now().toEpochMilli(), HistoryResolution.DAY))
        val on = report.lights.single { it.lightId == "1" }
        assertEquals(HOUR, on.onMillis)
        assertEquals(0, on.switchOns)
        assertEquals(0L, report.lights.single { it.lightId == "2" }.onMillis)
    }

    @Test
    fun `without a heartbeat no gap is closed`() = runTest {
        val history = service()
        history.recordLights(HomeSnapshotDto(lights = listOf(light("1", true))), time.now())
        history.closeLightGap()
        assertEquals(listOf(50), lightRepository.latestPerLight().map { it.level })
    }

    @Test
    fun `a silent open contact counts only until the hold time`() = runTest {
        val history = service()
        SensorRepository(db, time).save(StoredSensor("B", "Door", SensorKind.CONTACT))
        val start = time.now().toEpochMilli() - 3 * HOUR
        history.record(SensorSampleRecord("B", start, contactOpen = true))
        val report = history.sensorReport(HistoryQuery(start, start + 3 * HOUR, HistoryResolution.HOUR))
        assertEquals(listOf(HOUR, 0L, 0L), report.sensors.single().bucketOpenMillis)
    }

    @Test
    fun `storage failures are logged instead of thrown`() = runTest {
        val broken = Database.inMemory(Dispatchers.Unconfined).also { Migrations.migrate(it) }
        val history = service(broken)
        broken.close()
        history.record("AA", "Bad", ValveStatusDto(valvePercent = 10), time.now())
        history.start(backgroundScope, flowOf(HomeSnapshotDto(lights = listOf(light("1", true)))))
        runCurrent()
    }
}
