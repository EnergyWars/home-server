package com.wafflehq.lightdeck.domain.control

import com.wafflehq.lightdeck.domain.model.ControlTarget
import com.wafflehq.lightdeck.domain.model.LightCommand
import com.wafflehq.lightdeck.testutil.workScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class CommandThrottlerTest {

    private val group = ControlTarget.Group("g1")
    private val light = ControlTarget.SingleLight("l1")

    @Test
    fun `first command is sent immediately and later ones are merged`() = runTest {
        val sent = mutableListOf<Pair<ControlTarget, LightCommand>>()
        val throttler = CommandThrottler(workScope(), { 400L }, { t, c -> sent += t to c }, {})

        throttler.submit(group, LightCommand(on = true, brightness = 10f))
        runCurrent()
        assertEquals(1, sent.size)

        throttler.submit(group, LightCommand(brightness = 20f))
        throttler.submit(group, LightCommand(brightness = 30f, color = null))
        advanceTimeBy(399)
        assertEquals(1, sent.size)

        advanceTimeBy(2)
        assertEquals(listOf(group to LightCommand(brightness = 30f)), sent.drop(1))

        advanceUntilIdle()
        throttler.submit(group, LightCommand(on = false))
        runCurrent()
        assertEquals(group to LightCommand(on = false), sent.last())
    }

    @Test
    fun `targets are throttled independently and empty commands are ignored`() = runTest {
        val sent = mutableListOf<ControlTarget>()
        val throttler = CommandThrottler(workScope(), CommandThrottler::defaultInterval, { t, _ -> sent += t }, {})

        throttler.submit(group, LightCommand(on = true))
        throttler.submit(light, LightCommand(on = true))
        throttler.submit(light, LightCommand())
        runCurrent()

        assertEquals(listOf(group, light), sent)
        assertEquals(CommandThrottler.GROUP_INTERVAL_MILLIS, CommandThrottler.defaultInterval(group))
        assertEquals(CommandThrottler.LIGHT_INTERVAL_MILLIS, CommandThrottler.defaultInterval(light))
    }

    @Test
    fun `errors are reported and the queue keeps draining`() = runTest {
        val errors = mutableListOf<Throwable>()
        var calls = 0
        val throttler = CommandThrottler(workScope(), { 100L }, { _, _ ->
            calls++
            if (calls == 1) error("boom")
        }, { errors += it })

        throttler.submit(group, LightCommand(on = true))
        throttler.submit(group, LightCommand(on = false))
        advanceUntilIdle()

        assertEquals(2, calls)
        assertEquals(1, errors.size)
    }
}
