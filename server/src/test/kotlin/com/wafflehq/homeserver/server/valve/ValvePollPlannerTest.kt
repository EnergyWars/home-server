package com.wafflehq.homeserver.server.valve

import com.wafflehq.homeserver.shared.model.ValveStatusDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class ValvePollPlannerTest {
    private val minute = 60_000L

    @Test
    fun `idle interval is limited to five minutes`() {
        assertEquals(minute, ValvePollPlanner.idleMs(0))
        assertEquals(3 * minute, ValvePollPlanner.idleMs(3))
        assertEquals(5 * minute, ValvePollPlanner.idleMs(240))
    }

    @Test
    fun `polling backs off step by step while nothing changes`() {
        val idle = ValvePollPlanner.idleMs(5)
        val steps = (0..5).map { ValvePollPlanner.nextMs(it, idle) }
        assertEquals(listOf(minute, minute, 2 * minute, 3 * minute, idle, idle), steps)
    }

    @Test
    fun `steps never exceed the idle interval`() {
        assertEquals(minute, ValvePollPlanner.nextMs(3, minute))
    }

    @Test
    fun `activity key reacts to opening and target but not to temperature`() {
        val base = ValveStatusDto(valvePercent = 10, targetCelsius = 20.0, currentCelsius = 19.0)
        assertEquals(ValvePollPlanner.activityKey(base), ValvePollPlanner.activityKey(base.copy(currentCelsius = 21.0)))
        assertNotEquals(ValvePollPlanner.activityKey(base), ValvePollPlanner.activityKey(base.copy(valvePercent = 50)))
        assertNotEquals(ValvePollPlanner.activityKey(base), ValvePollPlanner.activityKey(base.copy(targetCelsius = 22.0)))
    }
}
