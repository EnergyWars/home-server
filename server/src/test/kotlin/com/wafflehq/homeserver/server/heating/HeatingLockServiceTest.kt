package com.wafflehq.homeserver.server.heating

import com.wafflehq.homeserver.core.testutil.FakeBleRadio
import com.wafflehq.homeserver.core.testutil.FakeValveDevice
import com.wafflehq.homeserver.core.testutil.SensorAdverts
import com.wafflehq.homeserver.core.valve.ShellyValveClient
import com.wafflehq.homeserver.core.valve.ValveClientTiming
import com.wafflehq.homeserver.server.events.EventBus
import com.wafflehq.homeserver.server.events.HomeEvent
import com.wafflehq.homeserver.server.hue.HueApiFactory
import com.wafflehq.homeserver.server.persistence.HeatingLockRepository
import com.wafflehq.homeserver.server.persistence.SensorRepository
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.server.persistence.StoredValve
import com.wafflehq.homeserver.server.persistence.ValveRepository
import com.wafflehq.homeserver.server.routine.ConditionEvaluator
import com.wafflehq.homeserver.server.routine.HomeStateView
import com.wafflehq.homeserver.server.routine.SunSchedule
import com.wafflehq.homeserver.server.sensor.SensorService
import com.wafflehq.homeserver.server.testutil.MutableTime
import com.wafflehq.homeserver.server.testutil.migratedDatabase
import com.wafflehq.homeserver.server.valve.HeatingLockedException
import com.wafflehq.homeserver.server.valve.ValveService
import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LockOffMode
import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.shared.routine.ContactCondition
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

private const val VALVE = "AA:BB:CC:DD:EE:FF"

@OptIn(ExperimentalCoroutinesApi::class)
class HeatingLockServiceTest {
    private val db = migratedDatabase()
    private val time = MutableTime(Instant.parse("2026-12-07T10:00:00Z"))
    private val settings = SettingsRepository(db)
    private val valveRepository = ValveRepository(db, time)
    private val repository = HeatingLockRepository(db, time)
    private val bus = EventBus()
    private val device = FakeValveDevice()
    private val radio = FakeBleRadio(device)
    private val valves = ValveService(
        radio, ShellyValveClient(radio, ValveClientTiming(pollIntervalMs = 1, reconnectDelayMs = 1)), valveRepository,
        settings, bus, time,
    )
    private val sensors = SensorService(radio, SensorRepository(db, time), bus, time)
    private val state = object : HomeStateView {
        override suspend fun snapshot(): HomeSnapshotDto = HomeSnapshotDto()
        override fun valveStatus(address: String): ValveStatusDto? = valves.status(address)
        override fun sensor(address: String): SensorDto? = sensors.find(address)
    }
    private val conditions = ConditionEvaluator(state, SunSchedule(settings), time)

    private fun service() = HeatingLockService(repository, settings, valves, bus, time, conditions::result)

    private val lock = HeatingLockDto(name = "Window", conditions = listOf(ContactCondition(SensorAdverts.CONTACT, true)))

    private suspend fun prepare(): HeatingLockService {
        valveRepository.upsert(StoredValve(VALVE, "Bath"))
        sensors.add(SensorAdverts.CONTACT, "Window", SensorKind.CONTACT)
        sensors.handle(SensorAdverts.contact(open = false))
        val service = service()
        service.load()
        valves.guard = service
        valves.setTarget(VALVE, 22.0)
        return service
    }

    private suspend fun window(service: HeatingLockService, open: Boolean) {
        sensors.handle(SensorAdverts.contact(open = open))
        service.update()
    }

    @Test
    fun `open window switches heating off blocks every way to heat and restores`() = runTest {
        val service = prepare()
        service.create(lock)
        assertEquals(22.0, device.target)

        window(service, open = true)
        assertEquals(4.0, device.target)
        assertEquals(listOf("Window"), valves.get(VALVE).lockedBy)
        assertFailsWith<HeatingLockedException> { valves.setTarget(VALVE, 20.0) }
        assertFailsWith<HeatingLockedException> { valves.setStage(VALVE, 3) }
        assertFailsWith<HeatingLockedException> { valves.setPosition(VALVE, 50) }
        assertFailsWith<HeatingLockedException> { valves.startBoost(VALVE, 600) }
        assertFailsWith<HeatingLockedException> { valves.resumeThermostat(VALVE) }
        assertFailsWith<HeatingLockedException> { valves.calibrate(VALVE) }
        assertEquals(4.0, device.target)
        valves.stopBoost(VALVE)

        window(service, open = false)
        assertEquals(22.0, device.target)
        assertTrue(valves.get(VALVE).lockedBy.isEmpty())
        assertTrue(repository.lockedValves().isEmpty())
    }

    @Test
    fun `closing mode child lock and manual changes at the thermostat`() = runTest {
        val service = prepare()
        device.boost = true
        valves.refresh(VALVE)
        service.create(lock.copy(offMode = LockOffMode.CLOSE, childLock = true))
        window(service, open = true)
        assertFalse(device.thermostatEnabled)
        assertEquals(0, device.position)
        assertTrue(device.childLock)
        assertFalse(device.boost)
        assertFailsWith<HeatingLockedException> { valves.setChildLock(VALVE, false) }
        valves.setChildLock(VALVE, true)

        device.thermostatEnabled = true
        device.target = 25.0
        valves.refresh(VALVE)
        service.enforce()
        assertFalse(device.thermostatEnabled)

        window(service, open = false)
        assertTrue(device.thermostatEnabled)
        assertEquals(22.0, device.target)
        assertFalse(device.childLock)
    }

    @Test
    fun `a child lock set by the user stays after the lock ends`() = runTest {
        val service = prepare()
        valves.setChildLock(VALVE, true)
        service.create(lock.copy(childLock = true))
        window(service, open = true)
        assertTrue(device.childLock)
        window(service, open = false)
        assertTrue(device.childLock)
        assertTrue(repository.lockedValves().isEmpty())
    }

    @Test
    fun `a child lock is undone when the lock stops wanting it`() = runTest {
        val service = prepare()
        val created = service.create(lock.copy(childLock = true))
        window(service, open = true)
        assertTrue(device.childLock)
        service.update(created.id, lock)
        assertFalse(device.childLock)
        assertEquals(4.0, device.target)
    }

    @Test
    fun `switching off while locked keeps the heating off afterwards`() = runTest {
        val service = prepare()
        service.create(lock.copy(offMode = LockOffMode.CLOSE))
        window(service, open = true)
        valves.setStage(VALVE, 0)
        window(service, open = false)
        assertEquals(4.0, device.target)
        assertTrue(device.thermostatEnabled)
    }

    @Test
    fun `without restore a closed valve returns to frost protection`() = runTest {
        val service = prepare()
        service.create(lock.copy(offMode = LockOffMode.CLOSE, restore = false))
        window(service, open = true)
        window(service, open = false)
        assertTrue(device.thermostatEnabled)
        assertEquals(4.0, device.target)
    }

    @Test
    fun `previous stage and manual position are restored`() = runTest {
        val service = prepare()
        service.create(lock)
        valves.setStage(VALVE, 3)
        window(service, open = true)
        assertEquals(0, device.minPosition)
        window(service, open = false)
        assertEquals(35, device.minPosition)

        valves.setPosition(VALVE, 60)
        window(service, open = true)
        window(service, open = false)
        assertFalse(device.thermostatEnabled)
        assertEquals(60, device.position)
    }

    @Test
    fun `delays postpone locking and releasing`() = runTest {
        val service = prepare()
        service.create(lock.copy(delaySeconds = 30, releaseDelaySeconds = 60))
        window(service, open = true)
        assertTrue(service.status().active.isEmpty())
        time.advanceSeconds(10)
        window(service, open = false)
        time.advanceSeconds(30)
        window(service, open = true)
        assertTrue(service.status().active.isEmpty())
        time.advanceSeconds(30)
        service.update()
        assertEquals(1, service.status().active.size)
        window(service, open = false)
        assertEquals(4.0, device.target)
        time.advanceSeconds(60)
        service.update()
        assertTrue(service.status().active.isEmpty())
        assertEquals(22.0, device.target)
    }

    @Test
    fun `only selected thermostats are locked and edits take effect`() = runTest {
        val service = prepare()
        val created = service.create(lock.copy(valves = listOf("11:22:33:44:55:66")))
        window(service, open = true)
        assertEquals(22.0, device.target)
        service.update(created.id, lock.copy(valves = listOf(VALVE.lowercase())))
        assertEquals(4.0, device.target)
        service.update(created.id, lock.copy(enabled = false))
        assertEquals(22.0, device.target)
        service.update(created.id, lock)
        assertEquals(4.0, device.target)
        assertTrue(service.delete(created.id))
        assertEquals(22.0, device.target)
        assertFalse(service.delete(created.id))
        assertEquals(null, service.update(created.id, lock))
    }

    @Test
    fun `unreachable thermostats stay blocked and are switched off later`() = runTest {
        val service = prepare()
        service.create(lock)
        radio.connectFailures = 4
        window(service, open = true)
        assertEquals(22.0, device.target)
        assertFailsWith<HeatingLockedException> { valves.setTarget(VALVE, 20.0) }
        radio.connectFailures = 0
        service.enforce()
        assertEquals(4.0, device.target)
    }

    @Test
    fun `active locks survive a restart and removed thermostats are forgotten`() = runTest {
        val service = prepare()
        service.create(lock.copy(releaseDelaySeconds = 60))
        window(service, open = true)
        val restarted = service()
        restarted.load()
        assertEquals(1, restarted.status().active.size)
        assertEquals(listOf("Window"), restarted.all().map { it.name })
        valves.remove(VALVE)
        restarted.enforce()
        assertTrue(repository.lockedValves().isEmpty())
    }

    @Test
    fun `sensor events lock after the delay and supervision rereads locked valves`() = runTest {
        val events = mutableListOf<HomeEvent>()
        backgroundScope.launch { bus.events.collect { events += it } }
        val service = prepare()
        service.create(lock.copy(delaySeconds = 5))
        service.start(backgroundScope)
        runCurrent()
        sensors.handle(SensorAdverts.contact(open = true))
        advanceTimeBy(1_000)
        runCurrent()
        time.advanceSeconds(5)
        advanceTimeBy(5_000)
        runCurrent()
        settle()
        assertEquals(4.0, device.target)
        assertTrue(events.any { it is HomeEvent.HeatingLockChanged && it.active })

        device.target = 24.0
        time.advanceSeconds(400)
        advanceTimeBy(31_000)
        runCurrent()
        settle()
        assertEquals(4.0, device.target)
    }

    @Test
    fun `after a restart active locks hold until sensors report again`() = runTest {
        val service = prepare()
        service.create(lock)
        window(service, open = true)
        time.advanceSeconds(7200)
        val restarted = service()
        restarted.start(backgroundScope)
        runCurrent()
        settle()
        assertEquals(1, restarted.status().active.size)
        assertEquals(4.0, device.target)

        time.advanceSeconds(200)
        advanceTimeBy(200_000)
        runCurrent()
        settle()
        assertTrue(restarted.status().active.isEmpty())
        assertEquals(22.0, device.target)
    }

    @Test
    fun `evaluation keeps running after a failure`() = runTest {
        var fail = false
        val failing = HeatingLockService(repository, settings, valves, bus, time) {
            if (fail) {
                fail = false
                error("database locked")
            }
            conditions.result(it)
        }
        prepare()
        failing.create(lock)
        sensors.handle(SensorAdverts.contact(open = true))
        fail = true
        failing.start(backgroundScope)
        runCurrent()
        assertTrue(failing.status().active.isEmpty())
        runCurrent()
        advanceTimeBy(31_000)
        runCurrent()
        settle()
        assertEquals(1, failing.status().active.size)
        assertEquals(4.0, device.target)
    }

    @Test
    fun `a stale sensor that last reported open does not lock`() = runTest {
        val service = prepare()
        service.create(lock)
        window(service, open = true)
        time.advanceSeconds(3600)
        service.update()
        assertTrue(service.status().active.isEmpty())
    }

    @Test
    fun `a silent sensor locks only when configured`() = runTest {
        val service = prepare()
        val created = service.create(lock)
        time.advanceSeconds(3600)
        service.update()
        assertTrue(service.status().active.isEmpty())
        service.update(created.id, lock.copy(lockWhenSensorMissing = true))
        assertEquals(1, service.status().active.size)
    }

    private fun TestScope.settle() {
        repeat(20) {
            advanceTimeBy(100)
            runCurrent()
        }
    }
}
