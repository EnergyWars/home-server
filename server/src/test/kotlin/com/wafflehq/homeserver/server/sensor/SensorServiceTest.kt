package com.wafflehq.homeserver.server.sensor

import com.wafflehq.homeserver.core.testutil.FakeBleRadio
import com.wafflehq.homeserver.core.testutil.FakeValveDevice
import com.wafflehq.homeserver.core.testutil.SensorAdverts
import com.wafflehq.homeserver.core.valve.ShellyValveClient
import com.wafflehq.homeserver.core.valve.ValveClientTiming
import com.wafflehq.homeserver.server.events.EventBus
import com.wafflehq.homeserver.server.events.EventRecorder
import com.wafflehq.homeserver.server.events.HomeEvent
import com.wafflehq.homeserver.server.history.SensorSampleSink
import com.wafflehq.homeserver.server.persistence.SensorRepository
import com.wafflehq.homeserver.server.persistence.SensorSampleRecord
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.server.persistence.StoredValve
import com.wafflehq.homeserver.server.persistence.ValveRepository
import com.wafflehq.homeserver.server.testutil.MutableTime
import com.wafflehq.homeserver.server.testutil.migratedDatabase
import com.wafflehq.homeserver.server.valve.ValveService
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

private const val VALVE = "AA:BB:CC:DD:EE:FF"

@OptIn(ExperimentalCoroutinesApi::class)
class SensorServiceTest {
    private val db = migratedDatabase()
    private val time = MutableTime(Instant.parse("2026-12-07T10:00:00Z"))
    private val repository = SensorRepository(db, time)
    private val bus = EventBus()
    private val device = FakeValveDevice()
    private val radio = FakeBleRadio(device)
    private val samples = mutableListOf<SensorSampleRecord>()
    private val service = SensorService(radio, repository, bus, time, SensorSampleSink { samples += it }, scanDurationMs = 1)
    private val valves = ValveService(
        radio, ShellyValveClient(radio, ValveClientTiming(pollIntervalMs = 1)), ValveRepository(db, time),
        SettingsRepository(db), bus, time,
    )
    private val feeder = ExternalTemperatureFeeder(valves, service, bus, time)

    private fun TestScope.events(): List<HomeEvent> {
        val events = mutableListOf<HomeEvent>()
        backgroundScope.launch { bus.events.collect { events += it } }
        runCurrent()
        return events
    }

    @Test
    fun `scan offers unknown sensors and added sensors are listened to`() = runTest {
        val events = events()
        radio.advertisements = listOf(SensorAdverts.contact(open = false), SensorAdverts.climate(20.0, 40))
        assertEquals(listOf(SensorKind.CLIMATE, SensorKind.CONTACT), service.scan().map { it.kind })
        service.start(backgroundScope)
        service.add(SensorAdverts.CONTACT.lowercase(), " Window ", SensorKind.CONTACT)
        runCurrent()
        assertEquals(listOf(SensorAdverts.CLIMATE), service.scan().map { it.address })
        assertTrue(service.get(SensorAdverts.CONTACT).stale)

        radio.live.emit(SensorAdverts.contact(open = true, motion = true))
        radio.live.emit(SensorAdverts.climate(21.0, 50))
        runCurrent()
        val sensor = service.get(SensorAdverts.CONTACT)
        assertEquals("Window", sensor.name)
        assertEquals(true, sensor.reading.contactOpen)
        assertEquals(-60, sensor.rssi)
        assertFalse(sensor.stale)
        assertTrue(events.any { it is HomeEvent.ContactChanged && it.open })
        assertTrue(events.any { it is HomeEvent.MotionChanged && it.source == EventSource.SENSOR })
        assertEquals(1, service.list().size)
    }

    @Test
    fun `climate values publish events and are sampled sparingly`() = runTest {
        val events = events()
        service.add(SensorAdverts.CLIMATE, "Living", SensorKind.CLIMATE)
        service.handle(SensorAdverts.climate(20.0, 40, light = 0))
        service.handle(SensorAdverts.climate(20.0, 40, light = 0))
        runCurrent()
        assertEquals(1, events.count { it is HomeEvent.TemperatureChanged && it.source == TemperatureSource.BLE_SENSOR })
        assertEquals(1, events.count { it is HomeEvent.HumidityChanged })
        assertEquals(1, events.count { it is HomeEvent.BrightnessChanged })
        assertEquals(1, samples.size)
        time.advanceSeconds(60)
        service.handle(SensorAdverts.climate(20.5, 40))
        assertEquals(1, samples.size)
        time.advanceSeconds(300)
        service.handle(SensorAdverts.climate(21.0, 40))
        assertEquals(2, samples.size)
        time.advanceSeconds(31 * 60)
        assertTrue(service.get(SensorAdverts.CLIMATE).stale)
        service.handle(SensorAdverts.climate(21.0, 40))
        assertEquals(3, samples.size)
    }

    @Test
    fun `button presses are detected once`() = runTest {
        val events = events()
        service.add(SensorAdverts.CONTACT, "Door", SensorKind.CONTACT)
        service.add(SensorAdverts.CLIMATE, "Living", SensorKind.CLIMATE)
        service.handle(SensorAdverts.contact(open = false, button = 2))
        service.handle(SensorAdverts.contact(open = false, button = 2))
        service.handle(SensorAdverts.contact(open = false, button = 3))
        service.handle(SensorAdverts.climate(20.0, 40, button = true, packetId = 1))
        service.handle(SensorAdverts.climate(20.0, 40, button = true, packetId = 1))
        service.handle(SensorAdverts.climate(20.0, 40, button = true, packetId = 2))
        service.handle(SensorAdverts.climate(20.0, 40))
        time.advanceSeconds(3)
        service.handle(SensorAdverts.climate(20.0, 40, button = true))
        service.handle(SensorAdverts.climate(20.0, 40, button = true))
        runCurrent()
        assertEquals(4, events.count { it is HomeEvent.ButtonPressed })
    }

    @Test
    fun `readings survive a restart and sensors can be renamed and removed`() = runTest {
        service.add(SensorAdverts.CONTACT, "Door", SensorKind.CONTACT)
        service.handle(SensorAdverts.contact(open = true))
        service.rename(SensorAdverts.CONTACT, "Front")
        val restarted = SensorService(radio, repository, bus, time)
        restarted.load()
        assertEquals("Front", restarted.get(SensorAdverts.CONTACT).name)
        assertEquals(true, restarted.get(SensorAdverts.CONTACT).reading.contactOpen)
        restarted.remove(SensorAdverts.CONTACT)
        assertNull(restarted.find(SensorAdverts.CONTACT))
        assertTrue(repository.all().isEmpty())
        assertFailsWith<UnknownSensorException> { restarted.get(SensorAdverts.CONTACT) }
        assertFailsWith<UnknownSensorException> { restarted.rename(SensorAdverts.CONTACT, "x") }
        assertFailsWith<UnknownSensorException> { restarted.remove(SensorAdverts.CONTACT) }
        assertFailsWith<IllegalArgumentException> { restarted.add("bad", "x", SensorKind.CONTACT) }
        assertFailsWith<IllegalArgumentException> { restarted.add(SensorAdverts.CONTACT, " ", SensorKind.CONTACT) }
    }

    @Test
    fun `room temperature is fed to the assigned thermostat`() = runTest {
        ValveRepository(db, time).upsert(StoredValve(VALVE, "Bath"))
        service.add(SensorAdverts.CLIMATE, "Living", SensorKind.CLIMATE)
        service.add(SensorAdverts.CONTACT, "Door", SensorKind.CONTACT)
        service.handle(SensorAdverts.climate(19.0, 40))
        assertFailsWith<IllegalArgumentException> { feeder.assign(VALVE, SensorAdverts.CONTACT) }
        assertEquals(SensorAdverts.CLIMATE, feeder.assign(VALVE, SensorAdverts.CLIMATE).externalSensor)
        assertEquals(19.0, device.externalTemperature)
        assertEquals(19.0, valves.get(VALVE).externalCelsius)

        service.handle(SensorAdverts.climate(20.0, 40))
        feeder.feedAll(SensorAdverts.CLIMATE)
        assertEquals(19.0, device.externalTemperature)
        time.advanceSeconds(130)
        feeder.feedAll()
        assertEquals(20.0, device.externalTemperature)

        time.advanceSeconds(3600)
        feeder.feedAll()
        assertNull(device.externalTemperature)
        assertNull(valves.get(VALVE).externalCelsius)

        service.handle(SensorAdverts.climate(20.1, 40))
        feeder.feedAll()
        assertEquals(20.1, device.externalTemperature)
        assertNull(feeder.assign(VALVE, null).externalSensor)
        assertNull(device.externalTemperature)
    }

    @Test
    fun `removing an assigned sensor hands control back to the thermostat`() = runTest {
        ValveRepository(db, time).upsert(StoredValve(VALVE, "Bath"))
        service.add(SensorAdverts.CLIMATE, "Living", SensorKind.CLIMATE)
        service.handle(SensorAdverts.climate(19.0, 40))
        feeder.assign(VALVE, SensorAdverts.CLIMATE)
        assertEquals(19.0, device.externalTemperature)

        feeder.removeSensor(SensorAdverts.CLIMATE.lowercase())

        assertNull(device.externalTemperature)
        assertNull(service.find(SensorAdverts.CLIMATE))
        assertNull(valves.get(VALVE).externalSensor)
    }

    @Test
    fun `feeder reacts to temperature events`() = runTest {
        ValveRepository(db, time).upsert(StoredValve(VALVE, "Bath"))
        ValveRepository(db, time).setExternalSensor(VALVE, SensorAdverts.CLIMATE)
        service.add(SensorAdverts.CLIMATE, "Living", SensorKind.CLIMATE)
        feeder.start(backgroundScope)
        runCurrent()
        service.handle(SensorAdverts.climate(18.0, 40))
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(18.0, device.externalTemperature)
    }

    @Test
    fun `sensor events are recorded in the log`() {
        val at = time.now()
        val contact = EventRecorder.toNewEvent(HomeEvent.ContactChanged("a", "Door", true, at))
        assertEquals(Triple(EventSource.SENSOR, "contact", "true"), Triple(contact.source, contact.type, contact.value))
        assertEquals("humidity", EventRecorder.toNewEvent(HomeEvent.HumidityChanged("a", "x", 50, at)).type)
        assertEquals(
            "dark",
            EventRecorder.toNewEvent(HomeEvent.BrightnessChanged("a", "x", com.wafflehq.homeserver.shared.model.Brightness.DARK, at)).value,
        )
        assertEquals("heating_lock", EventRecorder.toNewEvent(HomeEvent.HeatingLockChanged("l", "x", true, at)).type)
        assertEquals(
            EventSource.SENSOR,
            EventRecorder.toNewEvent(HomeEvent.TemperatureChanged(TemperatureSource.BLE_SENSOR, "a", "x", 1.0, at)).source,
        )
    }
}
