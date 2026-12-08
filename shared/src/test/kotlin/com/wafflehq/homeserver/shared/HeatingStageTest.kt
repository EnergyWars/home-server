package com.wafflehq.homeserver.shared

import com.wafflehq.homeserver.shared.model.HeatingMode
import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNull

class HeatingStageTest {

    @Test
    fun `stages open the valve increasingly from closed`() {
        assertEquals(listOf(0, 1, 2, 3, 4, 5), HeatingStage.entries.map { it.level })
        assertEquals(listOf(0, 15, 25, 35, 50, 99), HeatingStage.entries.map { it.valvePercent })
    }

    @Test
    fun `a percentage maps to the nearest stage`() {
        assertEquals(HeatingStage.ZERO, HeatingStage.of(0))
        assertEquals(HeatingStage.ONE, HeatingStage.of(1))
        assertEquals(HeatingStage.TWO, HeatingStage.of(27))
        assertEquals(HeatingStage.FOUR, HeatingStage.of(60))
        assertEquals(HeatingStage.FIVE, HeatingStage.of(100))
        HeatingStage.entries.forEach { assertEquals(it, HeatingStage.of(it.valvePercent)) }
    }

    @Test
    fun `a stage is reached once the valve is open far enough`() {
        assertTrue(HeatingStage.ZERO.isReachedBy(0))
        assertFalse(HeatingStage.ZERO.isReachedBy(5))
        assertFalse(HeatingStage.THREE.isReachedBy(34))
        assertTrue(HeatingStage.THREE.isReachedBy(35))
        assertTrue(HeatingStage.THREE.isReachedBy(80))
    }

    @Test
    fun `levels are looked up`() {
        assertEquals(HeatingStage.THREE, HeatingStage.ofLevel(3))
        assertEquals(HeatingStage.ZERO, HeatingStage.ofLevel(0))
        assertNull(HeatingStage.ofLevel(-1))
        assertNull(HeatingStage.ofLevel(6))
    }

    @Test
    fun `the lowest target without a minimum opening is stage zero`() {
        val closed = ValveStatusDto(targetCelsius = 4.0, minValvePercent = 0)

        assertEquals(HeatingMode.STAGE, closed.mode)
        assertEquals(HeatingStage.ZERO, closed.stage)
        assertEquals(HeatingMode.TEMPERATURE, ValveStatusDto(targetCelsius = 4.5).mode)
    }

    @Test
    fun `the status tells which mode is active`() {
        assertEquals(HeatingMode.TEMPERATURE, ValveStatusDto().mode)
        assertEquals(HeatingMode.TEMPERATURE, ValveStatusDto(minValvePercent = 0).mode)
        assertEquals(HeatingMode.STAGE, ValveStatusDto(minValvePercent = 25).mode)
        assertEquals(HeatingStage.TWO, ValveStatusDto(minValvePercent = 25).stage)
        assertEquals(HeatingMode.MANUAL, ValveStatusDto(minValvePercent = 25, thermostatEnabled = false).mode)
        assertNull(ValveStatusDto(minValvePercent = 25, thermostatEnabled = false).stage)
    }
}
