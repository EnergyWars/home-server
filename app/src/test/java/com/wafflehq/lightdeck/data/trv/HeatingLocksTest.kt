package com.wafflehq.lightdeck.data.trv

import com.wafflehq.homeserver.core.testutil.SensorAdverts
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.shared.heating.HeatingRequest
import com.wafflehq.homeserver.shared.model.ErrorCodes
import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.homeserver.shared.routine.ContactCondition
import com.wafflehq.homeserver.shared.routine.HumidityCondition
import com.wafflehq.homeserver.shared.routine.Comparison
import com.wafflehq.homeserver.shared.routine.ConditionGroup
import com.wafflehq.homeserver.shared.routine.LogicOperator
import com.wafflehq.homeserver.shared.routine.TemperatureCondition
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import com.wafflehq.homeserver.shared.routine.TimeWindowCondition
import com.wafflehq.homeserver.shared.routine.Weekday
import com.wafflehq.homeserver.shared.routine.WeekdayCondition
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.data.connection.allowsFallback
import com.wafflehq.lightdeck.domain.trv.TrvAdvertisement
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.FakeTrvRadio
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lightdeck.testutil.TRV_ADDRESS
import com.wafflehq.lightdeck.testutil.ThermostatHarness
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class HeatingLocksTest {
    private val api = FakeHomeServerApi()
    private val radio = FakeTrvRadio()
    private val cache = HeatingLockCache(FakePreferencesDataStore())
    private val locks = SyncedHeatingLocks(api, cache, radio, now = { LocalDateTime.of(2026, 12, 7, 12, 0) })
    private val lock = ServerTestData.heatingLock
    private val unreachable = ServerException(ServerException.NETWORK)

    private fun open(open: Boolean): TrvAdvertisement {
        val advert = SensorAdverts.contact(open = open)
        return TrvAdvertisement(advert.address, advert.name, -50, false, null, advert.serviceData, advert.manufacturerData)
    }

    private suspend fun failureOf(block: suspend () -> Unit): ValveException? = try {
        block()
        null
    } catch (error: ValveException) {
        error
    }

    private suspend fun TestScope.offlineCheck(vararg adverts: TrvAdvertisement): ValveException? {
        api.failures["heatingLockStatus"] = unreachable
        val result = async { failureOf { locks.check(TRV_ADDRESS, HeatingRequest.Boost) } }
        runCurrent()
        adverts.forEach { radio.advertisements.emit(it) }
        return result.await()
    }

    private suspend fun cached(vararg entries: HeatingLockDto, active: Set<String> = emptySet()) {
        cache.save(CachedHeatingLocks(entries.toList(), active))
    }

    @Test
    fun `active server lock blocks heating and is cached`() = runTest {
        api.lockList = listOf(lock)
        api.activeLockIds = setOf(lock.id)

        val error = failureOf { locks.check(TRV_ADDRESS, HeatingRequest.Target(21.0)) }

        assertEquals(ValveError.LOCKED, error?.error)
        assertEquals("Window open", error?.detail)
        assertEquals(CachedHeatingLocks(listOf(lock), setOf(lock.id)), cache.load())
        assertEquals(listOf("Window open"), locks.active(TRV_ADDRESS))
    }

    @Test
    fun `lowering requests are never checked`() = runTest {
        api.lockList = listOf(lock)
        api.activeLockIds = setOf(lock.id)

        locks.check(TRV_ADDRESS, HeatingRequest.Target(4.0))
        locks.check(TRV_ADDRESS, HeatingRequest.Stage(0))

        assertTrue(api.calls.isEmpty())
    }

    @Test
    fun `locks for other thermostats do not block`() = runTest {
        api.lockList = listOf(lock.copy(valves = listOf("11:22:33:44:55:66")))
        api.activeLockIds = setOf(lock.id)

        locks.check(TRV_ADDRESS, HeatingRequest.Boost)

        assertTrue(locks.active(TRV_ADDRESS).isEmpty())
    }

    @Test
    fun `without a server nothing is locked even with a cache`() = runTest {
        cached(lock, active = setOf(lock.id))
        api.failures["heatingLockStatus"] = ServerException(ServerException.NOT_CONNECTED)

        locks.check(TRV_ADDRESS, HeatingRequest.Boost)

        assertTrue(locks.active(TRV_ADDRESS).isEmpty())
    }

    @Test
    fun `unreachable server falls back to the cached state`() = runTest {
        cached(lock, active = setOf(lock.id))
        api.failures["heatingLockStatus"] = unreachable

        assertEquals(listOf("Window open"), locks.active(TRV_ADDRESS))
    }

    @Test
    fun `offline check listens to the window sensor`() = runTest {
        cached(lock)

        assertEquals(ValveError.LOCKED, offlineCheck(open(true))?.error)
        assertEquals(null, offlineCheck(open(false)))
    }

    @Test
    fun `offline silence keeps an active lock and honours the missing sensor option`() = runTest {
        cached(lock)
        assertEquals(null, offlineCheck())

        cached(lock, active = setOf(lock.id))
        assertEquals(ValveError.LOCKED, offlineCheck()?.error)

        cached(lock.copy(lockWhenSensorMissing = true))
        assertEquals(ValveError.LOCKED, offlineCheck()?.error)
    }

    @Test
    fun `offline check tolerates a failing bluetooth scan`() = runTest {
        cached(lock.copy(lockWhenSensorMissing = true))
        radio.scanError = ValveException(ValveError.BLUETOOTH_OFF)

        assertEquals(ValveError.LOCKED, offlineCheck()?.error)
    }

    @Test
    fun `offline check evaluates time and weekday without scanning`() = runTest {
        val timed = lock.copy(
            conditions = listOf(TimeWindowCondition("10:00", "14:00"), WeekdayCondition(setOf(Weekday.MONDAY))),
            requireAll = true,
        )
        cached(timed)

        assertEquals(ValveError.LOCKED, offlineCheck()?.error)
        assertEquals(0, radio.scanStarts)
    }

    @Test
    fun `offline values that the sensor does not report stay unknown`() = runTest {
        cached(
            lock.copy(
                conditions = listOf(
                    HumidityCondition(ServerTestData.CONTACT_ADDRESS, Comparison.ABOVE, 50),
                    TemperatureCondition(TemperatureSource.BLE_SENSOR, ServerTestData.CONTACT_ADDRESS, Comparison.BELOW, 5.0),
                    TemperatureCondition(TemperatureSource.VALVE, TRV_ADDRESS, Comparison.BELOW, 5.0),
                ),
            ),
        )

        assertEquals(null, offlineCheck(open(true)))
    }

    @Test
    fun `offline check evaluates nested condition groups`() = runTest {
        val outsideNoon = TimeWindowCondition("20:00", "06:00")
        val grouped = lock.copy(
            conditions = listOf(
                ConditionGroup(
                    LogicOperator.ALL,
                    listOf(
                        ConditionGroup(LogicOperator.ANY, listOf(ContactCondition(ServerTestData.CONTACT_ADDRESS, true), outsideNoon)),
                        ConditionGroup(LogicOperator.NONE, listOf(outsideNoon)),
                    ),
                ),
            ),
        )
        cached(grouped)

        assertEquals(ValveError.LOCKED, offlineCheck(open(true))?.error)
        assertEquals(null, offlineCheck(open(false)))
    }

    @Test
    fun `broken cache is ignored`() = runTest {
        val store = FakePreferencesDataStore()
        HeatingLockCache(store).save(CachedHeatingLocks(listOf(lock)))
        assertEquals(listOf(lock), HeatingLockCache(store).load().locks)
        assertTrue(HeatingLockCache(FakePreferencesDataStore()).load().locks.isEmpty())
    }

    @Test
    fun `direct control refuses heating commands while locked`() = runTest {
        api.lockList = listOf(lock.copy(conditions = listOf(ContactCondition(ServerTestData.CONTACT_ADDRESS, true))))
        api.activeLockIds = setOf(lock.id)
        val harness = ThermostatHarness(radio, api = api)

        assertEquals(ValveError.LOCKED, failureOf { harness.direct.setTarget(TRV_ADDRESS, 22.0) }?.error)
        assertEquals(ValveError.LOCKED, failureOf { harness.direct.setStage(TRV_ADDRESS, HeatingStage.THREE) }?.error)
        assertEquals(ValveError.LOCKED, failureOf { harness.direct.startBoost(TRV_ADDRESS, 60) }?.error)
        assertEquals(ValveError.LOCKED, failureOf { harness.direct.calibrateValve(TRV_ADDRESS) }?.error)
        assertTrue(radio.thermostat.methods.isEmpty())

        harness.direct.setTarget(TRV_ADDRESS, 4.0)
        assertEquals(4.0, radio.thermostat.target, 0.0)
    }

    @Test
    fun `a lock never falls back to another route`() {
        assertFalse(ValveException(ValveError.LOCKED).allowsFallback())
        assertFalse(ServerException(ErrorCodes.HEATING_LOCKED).allowsFallback())
        val mapped = ServerException(ErrorCodes.HEATING_LOCKED, listOf("Window", "Door")).toValveException()
        assertEquals(ValveError.LOCKED, mapped.error)
        assertEquals("Window, Door", mapped.detail)
    }
}
