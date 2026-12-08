package com.wafflehq.lightdeck.data.trv

import com.wafflehq.lightdeck.domain.trv.TrvDevice
import com.wafflehq.lightdeck.testutil.ThermostatHarness
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.lightdeck.testutil.FakeTrvRadio
import com.wafflehq.lightdeck.testutil.RecordingTrvListener
import com.wafflehq.lightdeck.testutil.TRV_ADDRESS
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class TrvStatusListenerTest {

    private val radio = FakeTrvRadio()
    private val listener = RecordingTrvListener()
    private val harness = ThermostatHarness(radio, listener)
    private val client = harness.client

    @Test
    fun `successful sessions report the status`() = runTest {
        harness.settings.save(TrvDevice(TRV_ADDRESS, "Bath"))
        client.setTarget(TRV_ADDRESS, 22.0)

        assertEquals(listOf("status:22.0"), listener.events)
    }

    @Test
    fun `failed sessions report the error and rethrow`() = runTest {
        harness.settings.save(TrvDevice(TRV_ADDRESS, "Bath"))
        radio.connectError = ValveException(ValveError.BLUETOOTH_OFF)

        val result = runCatching { client.readStatus(TRV_ADDRESS) }

        assertEquals(ValveError.BLUETOOTH_OFF, (result.exceptionOrNull() as ValveException).error)
        assertEquals(listOf("failure:BLUETOOTH_OFF"), listener.events)
    }

    @Test
    fun `device changes and removal are forwarded`() = runTest {
        client.deviceChanged()
        client.forget()

        assertEquals(listOf("changed", "removed"), listener.events)
    }

    @Test
    fun `the default listener ignores everything`() = runTest {
        TrvStatusListener.None.onStatus(ValveStatusDto(null, null, null, false))
        TrvStatusListener.None.onFailure(ValveError.REJECTED)
        TrvStatusListener.None.onBattery(50)
        TrvStatusListener.None.onDeviceChanged()
        TrvStatusListener.None.onRemoved()

        assertEquals(emptyList<String>(), listener.events)
    }
}
