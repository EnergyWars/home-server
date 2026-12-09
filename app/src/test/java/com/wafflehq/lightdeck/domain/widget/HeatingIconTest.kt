package com.wafflehq.lightdeck.domain.widget

import com.wafflehq.homeserver.shared.model.HeatingMode
import com.wafflehq.homeserver.shared.model.HeatingStage
import org.junit.Assert.assertEquals
import org.junit.Test

class HeatingIconTest {

    private fun ready(status: HeatingWidgetStatus = HeatingWidgetStatus.READY) =
        HeatingWidgetDisplay(status, targetCelsius = 21.0, currentCelsius = 19.0)

    private fun stage(stage: HeatingStage) = ready().copy(mode = HeatingMode.STAGE, stage = stage)

    @Test
    fun `stages show their level and zero is off`() {
        assertEquals(HeatingIcon(HeatingIconKind.OFF, stage = 0), HeatingIcon.of(stage(HeatingStage.ZERO)))
        assertEquals(HeatingIcon(HeatingIconKind.HEATING, stage = 3), HeatingIcon.of(stage(HeatingStage.THREE)))
    }

    @Test
    fun `temperature mode heats below the target`() {
        assertEquals(HeatingIcon(HeatingIconKind.HEATING, targetCelsius = 21.0), HeatingIcon.of(ready()))
        assertEquals(HeatingIconKind.IDLE, HeatingIcon.of(ready().copy(currentCelsius = 22.0)).kind)
        assertEquals(HeatingIconKind.IDLE, HeatingIcon.of(ready().copy(mode = HeatingMode.MANUAL)).kind)
    }

    @Test
    fun `locked sending and failures are visible`() {
        assertEquals(HeatingIconKind.LOCKED, HeatingIcon.of(ready(HeatingWidgetStatus.LOCKED)).kind)
        assertEquals(true, HeatingIcon.of(ready(HeatingWidgetStatus.SENDING)).sending)
        assertEquals(HeatingIcon(HeatingIconKind.ERROR), HeatingIcon.of(HeatingWidgetDisplay(HeatingWidgetStatus.UNREACHABLE)))
        assertEquals(HeatingIcon(HeatingIconKind.IDLE), HeatingIcon.of(HeatingWidgetDisplay(HeatingWidgetStatus.NOT_CONFIGURED)))
    }

    @Test
    fun `a requested stage is shown while it is sent`() {
        val display = HeatingWidgetDisplay.of(true, HeatingWidgetState(targetCelsius = 21.0, updatedAt = 1L, pendingStage = 4))

        assertEquals(HeatingWidgetStatus.SENDING, display.status)
        assertEquals(HeatingMode.STAGE, display.mode)
        assertEquals(HeatingStage.FOUR, display.stage)
    }
}
