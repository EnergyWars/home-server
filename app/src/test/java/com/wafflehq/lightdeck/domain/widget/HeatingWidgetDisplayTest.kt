package com.wafflehq.lightdeck.domain.widget

import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.homeserver.shared.model.HeatingMode
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.lightdeck.domain.trv.TrvTemperature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeatingWidgetDisplayTest {

    private val confirmed = HeatingWidgetState(currentCelsius = 19.5, targetCelsius = 21.0, updatedAt = 10L)

    @Test
    fun `without a thermostat the widget opens the app`() {
        val display = HeatingWidgetDisplay.of(false, confirmed)

        assertEquals(HeatingWidgetStatus.NOT_CONFIGURED, display.status)
        assertTrue(display.opensApp)
        assertFalse(display.showsValues)
        assertNull(display.targetCelsius)
    }

    @Test
    fun `confirmed values are shown and adjustable`() {
        val display = HeatingWidgetDisplay.of(true, confirmed)

        assertEquals(HeatingWidgetStatus.READY, display.status)
        assertEquals(21.0, display.targetCelsius)
        assertEquals(19.5, display.currentCelsius)
        assertEquals(10L, display.updatedAt)
        assertTrue(display.canColder)
        assertTrue(display.canWarmer)
        assertFalse(display.opensApp)
    }

    @Test
    fun `limits disable the matching button`() {
        val coldest = HeatingWidgetDisplay.of(true, confirmed.copy(targetCelsius = TrvTemperature.MIN_CELSIUS))
        val warmest = HeatingWidgetDisplay.of(true, confirmed.copy(targetCelsius = TrvTemperature.MAX_CELSIUS))
        val unknown = HeatingWidgetDisplay.of(true, confirmed.copy(targetCelsius = null))

        assertEquals(HeatingStage.ZERO, coldest.stage)
        assertTrue(coldest.canColder)
        assertFalse(warmest.canWarmer)
        assertFalse(unknown.canColder)
        assertFalse(unknown.canWarmer)
    }

    @Test
    fun `a state that was never read is unknown`() {
        assertEquals(HeatingWidgetStatus.UNKNOWN, HeatingWidgetDisplay.of(true, HeatingWidgetState()).status)
    }

    @Test
    fun `pending commands are shown while sending`() {
        val display = HeatingWidgetDisplay.of(
            true,
            confirmed.copy(pendingTarget = 21.5, pendingBoost = true, failure = ValveError.UNREACHABLE),
        )

        assertEquals(HeatingWidgetStatus.SENDING, display.status)
        assertEquals(21.5, display.targetCelsius)
        assertTrue(display.boostActive)
    }

    @Test
    fun `failures hide the last known values`() {
        val expected = mapOf(
            ValveError.UNREACHABLE to HeatingWidgetStatus.UNREACHABLE,
            ValveError.BLUETOOTH_OFF to HeatingWidgetStatus.BLUETOOTH_OFF,
            ValveError.PERMISSION_MISSING to HeatingWidgetStatus.NEEDS_APP,
            ValveError.NOT_PAIRED to HeatingWidgetStatus.NEEDS_APP,
            ValveError.PAIRING_FAILED to HeatingWidgetStatus.NEEDS_APP,
            ValveError.BLUETOOTH_UNAVAILABLE to HeatingWidgetStatus.NEEDS_APP,
            ValveError.PROTOCOL to HeatingWidgetStatus.ERROR,
            ValveError.REJECTED to HeatingWidgetStatus.ERROR,
        )

        expected.forEach { (error, status) ->
            val display = HeatingWidgetDisplay.of(true, confirmed.copy(failure = error))
            assertEquals(status, display.status)
            assertNull(display.targetCelsius)
        }
    }

    @Test
    fun `stage mode shows the stage and allows both buttons`() {
        val display = HeatingWidgetDisplay.of(true, confirmed.copy(targetCelsius = 4.0, minValvePercent = 50, batteryPercent = 30))

        assertEquals(HeatingMode.STAGE, display.mode)
        assertEquals(HeatingStage.FOUR, display.stage)
        assertEquals(30, display.batteryPercent)
        assertTrue(display.canColder)
        assertTrue(display.canWarmer)
    }

    @Test
    fun `a pending temperature and manual mode are recognised`() {
        val leaving = HeatingWidgetDisplay.of(true, confirmed.copy(minValvePercent = 50, pendingTarget = 21.0))
        assertEquals(HeatingMode.TEMPERATURE, leaving.mode)
        assertNull(leaving.stage)

        val manual = HeatingWidgetDisplay.of(true, confirmed.copy(thermostatEnabled = false))
        assertEquals(HeatingMode.MANUAL, manual.mode)
    }
}
