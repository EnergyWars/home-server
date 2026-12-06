package com.wafflehq.lightdeck.ui.sensors

import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.domain.model.BridgeConnection
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.testutil.FakeApiFactory
import com.wafflehq.lightdeck.testutil.workScope
import com.wafflehq.lightdeck.testutil.FakeHueApi
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.SampleConnection
import com.wafflehq.lightdeck.testutil.homeRepository
import com.wafflehq.lightdeck.testutil.keepCollecting
import com.wafflehq.lightdeck.testutil.sampleSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class SensorsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val api = FakeHueApi()
    private val connection = MutableStateFlow<BridgeConnection?>(SampleConnection)

    private fun TestScope.viewModel(): SensorsViewModel {
        val home = homeRepository(workScope(), connection, FakeApiFactory(api))
        return SensorsViewModel(home, SettingsRepository(FakePreferencesDataStore())).also { keepCollecting(it.uiState) }
    }

    @Test
    fun `sensors are grouped by device and other batteries listed separately`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value as SensorsUiState.Ready
        val device = state.sensors.single()
        assertEquals("dev-motion", device.deviceId)
        assertEquals("Motion sensor", device.name)
        assertEquals(20.2, device.temperature?.celsius)
        assertEquals(3, device.lightLevel?.lux)
        assertEquals(80, device.battery?.percent)
        assertEquals(listOf("Button A"), state.batteries.map { it.name })
    }

    @Test
    fun `device names fall back to temperature and light level readings`() = runTest {
        api.snapshot = sampleSnapshot().copy(motionSensors = emptyList())
        val viewModel = viewModel()
        advanceUntilIdle()
        assertEquals("Motion sensor", (viewModel.uiState.value as SensorsUiState.Ready).sensors.single().name)

        api.snapshot = sampleSnapshot().copy(motionSensors = emptyList(), temperatures = emptyList())
        viewModel.refresh()
        advanceUntilIdle()
        val device = (viewModel.uiState.value as SensorsUiState.Ready).sensors.single()
        assertEquals("Motion sensor", device.name)
        assertNull(device.motion)
    }

    @Test
    fun `states without data are mapped`() = runTest {
        connection.value = null
        val viewModel = viewModel()
        advanceUntilIdle()
        assertEquals(SensorsUiState.NotConfigured, viewModel.uiState.value)

        api.fetchError = HueException.Unreachable()
        connection.value = SampleConnection
        advanceUntilIdle()
        assertEquals(SensorsUiState.Failed(HueError.UNREACHABLE), viewModel.uiState.value)
    }

    @Test
    fun `motion sensor can be toggled and polling refreshes`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()
        val motion = (viewModel.uiState.value as SensorsUiState.Ready).sensors.single().motion!!

        viewModel.setMotionEnabled(motion, false)
        advanceUntilIdle()
        assertEquals(listOf("m1" to false), api.motionChanges)
        assertFalse((viewModel.uiState.value as SensorsUiState.Ready).sensors.single().motion!!.enabled)

        val start = api.fetchCount
        val job = backgroundScope.launch { viewModel.autoRefresh() }
        advanceTimeBy(SettingsRepository.POLL_INTERVAL_DEFAULT * 1_000L + 1)
        job.cancel()
        assertEquals(start + 1, api.fetchCount)
    }
}
