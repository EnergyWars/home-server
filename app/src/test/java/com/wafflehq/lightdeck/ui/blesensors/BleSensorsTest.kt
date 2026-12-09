package com.wafflehq.lightdeck.ui.blesensors

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.ServerHomeFixture
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.homeserver.core.testutil.SensorAdverts
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.lightdeck.data.connection.ConnectionMode
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.domain.trv.TrvAdvertisement
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.FakeTrvRadio
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.testutil.tap
import com.wafflehq.lightdeck.ui.components.Shell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalCoroutinesApi::class)
class BleSensorsTest {
    @get:Rule(order = 0)
    val main = MainDispatcherRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private val api = FakeHomeServerApi().apply { sensorList = listOf(ServerTestData.contactSensor) }
    private val calls = mutableListOf<String>()
    private val actions = BleSensorsActions(
        onScan = { calls += "scan" },
        onAdd = { candidate, name -> calls += "add ${candidate.address} $name" },
        onRename = { address, name -> calls += "rename $address $name" },
        onRemove = { calls += "remove $it" },
    )

    private val radio = FakeTrvRadio()
    private val fixture by lazy { ServerHomeFixture(api) }
    private val settings = SettingsRepository(FakePreferencesDataStore())

    private fun viewModel() = BleSensorsViewModel(api, fixture.data, fixture.sensors, radio, settings)

    private fun contactAdvertisement(open: Boolean): TrvAdvertisement {
        val advert = SensorAdverts.contact(open = open, address = ServerTestData.CONTACT_ADDRESS)
        return TrvAdvertisement(
            advert.address, advert.name, -50, false, null,
            serviceData = advert.serviceData,
            manufacturerData = advert.manufacturerData,
        )
    }

    @Test
    fun `server sensors are transferred to the phone and used without the server`() = runTest {
        viewModel().refresh()
        assertEquals(listOf("Window"), fixture.sensors.all().map { it.name })

        api.failures["sensors"] = ServerException(ServerException.NETWORK)
        val offline = viewModel()
        offline.refresh()
        val listening = launch { offline.listen() }
        runCurrent()
        radio.advertisements.emit(contactAdvertisement(open = false))
        runCurrent()

        val sensor = offline.uiState.value.sensors!!.single()
        assertTrue(offline.uiState.value.serverUnreachable)
        assertEquals(false, sensor.reading.contactOpen)
        assertFalse(sensor.stale)
        assertNull(offline.error.value)
        listening.cancel()
    }

    @Test
    fun `direct mode reads transferred sensors and reports bluetooth problems`() = runTest {
        fixture.sensors.replace(listOf(ServerTestData.contactSensor))
        settings.setConnectionMode(ConnectionMode.DIRECT)
        radio.scanError = ValveException(ValveError.PERMISSION_MISSING)
        val viewModel = viewModel()
        viewModel.refresh()
        val listening = launch { viewModel.listen() }
        runCurrent()

        assertEquals(ValveError.PERMISSION_MISSING, viewModel.uiState.value.phoneFailure?.error)
        assertEquals(0, api.calls.count { it == "sensors" })

        radio.scanError = null
        viewModel.retryListening()
        runCurrent()
        assertNull(viewModel.uiState.value.phoneFailure)
        listening.cancel()
    }

    @Test
    fun `clock is set after bonding and failures are reported`() {
        val viewModel = viewModel()
        radio.connectError = ValveException(ValveError.UNREACHABLE)

        viewModel.setClock(ServerTestData.CLIMATE_ADDRESS)

        assertEquals(listOf(ServerTestData.CLIMATE_ADDRESS), radio.bonded)
        assertEquals(false, viewModel.uiState.value.clockResult)
        assertNull(viewModel.uiState.value.settingClock)
    }

    @Test
    fun `climate sensor offers to set its clock`() {
        var timed: String? = null
        val state = BleSensorsState(sensors = listOf(ServerTestData.climateSensor), clockResult = true)
        rule.setThemedContent { BleSensorsContent(Shell(), state, null, false, actions.copy(onSetClock = { timed = it })) }

        rule.onNodeWithText(string(R.string.sensor_clock_set)).assertExists()
        rule.onNodeWithTag(BleSensorsTags.clock(ServerTestData.CLIMATE_ADDRESS)).tap()
        rule.onNodeWithTag(BleSensorsTags.CLOCK_CONFIRM).performClick()

        assertEquals(ServerTestData.CLIMATE_ADDRESS, timed)
    }

    @Test
    fun `view model scans adds renames and removes`() {
        val viewModel = viewModel()

        viewModel.refresh()
        viewModel.scan()
        assertEquals(listOf(ServerTestData.sensorCandidate), viewModel.uiState.value.candidates)
        viewModel.add(ServerTestData.sensorCandidate, " Door ")
        assertTrue(viewModel.uiState.value.candidates.orEmpty().isEmpty())
        assertEquals(listOf("Window", "Door"), viewModel.uiState.value.sensors?.map { it.name })
        viewModel.rename(ServerTestData.CONTACT_ADDRESS, "Kitchen")
        viewModel.rename(ServerTestData.CONTACT_ADDRESS, "  ")
        viewModel.remove(ServerTestData.sensorCandidate.address)

        assertEquals(listOf("Kitchen"), viewModel.uiState.value.sensors?.map { it.name })
        assertEquals(1, api.calls.count { it.startsWith("renameSensor") })
    }

    @Test
    fun `view model reports errors`() {
        api.failures["scanSensors"] = ServerException(ServerException.NETWORK)
        val viewModel = viewModel()

        viewModel.scan()

        assertTrue(viewModel.error.value != null)
    }

    @Test
    fun `content shows readings and handles sensors`() {
        val state = BleSensorsState(
            sensors = listOf(ServerTestData.contactSensor, ServerTestData.climateSensor),
            candidates = listOf(ServerTestData.sensorCandidate),
        )
        rule.setThemedContent { BleSensorsContent(Shell(), state, null, false, actions) }

        rule.onNodeWithText(string(R.string.state_open)).assertExists()
        rule.onNodeWithText(string(R.string.sensor_stale)).assertExists()
        rule.onNodeWithText(string(R.string.sensor_battery_low)).assertExists()
        rule.onNodeWithText(string(R.string.sensor_never_seen)).assertExists()

        rule.onNodeWithTag(BleSensorsTags.add(ServerTestData.sensorCandidate.address)).tap()
        rule.onNodeWithTag(BleSensorsTags.NAME).performTextReplacement("Patio")
        rule.onNodeWithTag(BleSensorsTags.CONFIRM).performClick()
        rule.onNodeWithTag(BleSensorsTags.rename(ServerTestData.CONTACT_ADDRESS)).tap()
        rule.onNodeWithTag(BleSensorsTags.NAME).performTextReplacement("Bath")
        rule.onNodeWithTag(BleSensorsTags.CONFIRM).performClick()
        rule.onNodeWithTag(BleSensorsTags.delete(ServerTestData.CONTACT_ADDRESS)).tap()
        rule.onNodeWithText("Delete").performClick()
        rule.onNodeWithTag(BleSensorsTags.SCAN).performClick()

        assertEquals(
            listOf(
                "add ${ServerTestData.sensorCandidate.address} Patio",
                "rename ${ServerTestData.CONTACT_ADDRESS} Bath",
                "remove ${ServerTestData.CONTACT_ADDRESS}",
                "scan",
            ),
            calls,
        )
    }

    @Test
    fun `content explains empty states`() {
        rule.setThemedContent { BleSensorsContent(Shell(), BleSensorsState(emptyList(), emptyList()), null, false, actions) }

        rule.onNodeWithText(string(R.string.sensor_hub_empty)).assertExists()
        rule.onNodeWithText(string(R.string.sensor_found_none)).assertExists()
    }
}
