package com.wafflehq.lightdeck.data.widget

import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.lightdeck.domain.widget.HeatingWidgetDisplay
import com.wafflehq.lightdeck.domain.widget.HeatingWidgetState
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeatingWidgetStoreTest {

    private val store = HeatingWidgetStore(FakePreferencesDataStore())

    @Test
    fun `starts empty`() = runTest {
        assertEquals(HeatingWidgetState(), store.current())
    }

    @Test
    fun `a status replaces values and clears the failure`() = runTest {
        store.recordFailure(ValveError.UNREACHABLE)
        store.recordStatus(ValveStatusDto(19.5, 21.0, 40, true), 7L)

        assertEquals(
            HeatingWidgetState(currentCelsius = 19.5, targetCelsius = 21.0, boostActive = true, updatedAt = 7L),
            store.current(),
        )

        store.recordStatus(ValveStatusDto(null, null, null, false), 8L)
        assertEquals(HeatingWidgetState(updatedAt = 8L), store.current())
    }

    @Test
    fun `the room temperature takes precedence over the valve reading`() = runTest {
        store.recordStatus(ValveStatusDto(39.0, 21.0, 40, false), 7L)
        store.recordRoomTemperature(27.1)

        assertEquals(27.1, store.current().roomCelsius)
        assertEquals(27.1, HeatingWidgetDisplay.of(true, store.current()).currentCelsius)

        store.recordRoomTemperature(null)
        assertEquals(39.0, HeatingWidgetDisplay.of(true, store.current()).currentCelsius)
    }

    @Test
    fun `failures are remembered`() = runTest {
        store.recordFailure(ValveError.BLUETOOTH_OFF)

        assertEquals(ValveError.BLUETOOTH_OFF, store.current().failure)
    }

    @Test
    fun `only the newest command revision clears pending values`() = runTest {
        val first = store.requestTarget(21.5)
        val second = store.requestBoost(true)

        store.completeCommand(first)
        assertEquals(21.5, store.current().pendingTarget)
        assertEquals(true, store.current().pendingBoost)

        store.completeCommand(second)
        assertNull(store.current().pendingTarget)
        assertNull(store.current().pendingBoost)
        assertEquals(second, store.current().revision)
    }

    @Test
    fun `clear forgets everything`() = runTest {
        store.requestTarget(21.5)
        store.clear()

        assertEquals(HeatingWidgetState(), store.current())
    }

    @Test
    fun `mode and battery are stored`() = runTest {
        store.recordStatus(ValveStatusDto(minValvePercent = 25, thermostatEnabled = false), 9L)
        store.recordBattery(81)

        assertEquals(25, store.current().minValvePercent)
        assertEquals(false, store.current().thermostatEnabled)
        assertEquals(81, store.current().batteryPercent)
    }
}
