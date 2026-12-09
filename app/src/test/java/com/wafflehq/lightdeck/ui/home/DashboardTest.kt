package com.wafflehq.lightdeck.ui.home

import com.wafflehq.lightdeck.testutil.Desk
import com.wafflehq.lightdeck.testutil.Ceiling
import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.homeserver.shared.model.SensorReadingDto
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.dashboard.DashboardCard
import com.wafflehq.lightdeck.domain.dashboard.DashboardItem
import com.wafflehq.lightdeck.domain.dashboard.DashboardLayout
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wafflehq.lightdeck.data.trv.Thermostat
import com.wafflehq.lightdeck.domain.climate.TemperatureTone
import com.wafflehq.lightdeck.domain.trv.TrvDevice
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.testutil.tap
import com.wafflehq.lightdeck.ui.heating.HeatingUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w400dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DashboardTest {
    @get:Rule
    val rule = createComposeRule()

    private val sensor = SensorDto("C0:00:00:00:00:02", "Living", SensorKind.CLIMATE, SensorReadingDto(temperature = 20.5, humidity = 45), stale = false)

    private val thermostat = HeatingUiState(
        loading = false,
        selected = Thermostat(TrvDevice("AA:BB:CC:DD:EE:FF", "Bath"), onServer = false, onPhone = true),
        status = ValveStatusDto(30.0, 21.0, 35, false),
    )

    @Test
    fun `state prefers climate sensors and falls back to the thermostat`() {
        val withSensor = DashboardState.of(HomeUiState.Loading, thermostat.copy(roomSensors = listOf(sensor)))
        val without = DashboardState.of(HomeUiState.Loading, thermostat.copy(roomSensors = listOf(sensor.copy(stale = true))))

        assertEquals(listOf(DashboardClimate("Living", 20.5, 45, DashboardItem.climate(sensor.address))), withSensor.climates)
        assertEquals(listOf(DashboardClimate(null, 30.0, null)), without.climates)
        assertEquals(DashboardValve(35, 21.0), withSensor.valve)
        assertNull(withSensor.lights)
        assertEquals(DashboardState(), DashboardState.of(HomeUiState.NotConfigured, HeatingUiState()))
    }

    @Test
    fun `lights list the rooms with their state`() {
        val cards = listOf(GroupCard(Ceiling, 2, 1, emptyList(), emptyList()), GroupCard(Desk, 1, 0, emptyList(), emptyList()))
        val ready = HomeUiState.Ready(cards, 0, anyOn = true, refreshing = false, offline = false)

        assertEquals(
            DashboardLights(true, listOf(DashboardRoom(Ceiling, true), DashboardRoom(Desk, false))),
            DashboardState.of(ready, HeatingUiState()).lights,
        )
    }

    @Test
    fun `lights can be switched from the dashboard`() {
        val calls = mutableListOf<String>()
        val state = DashboardState(lights = DashboardLights(true, listOf(DashboardRoom(Desk, false))))
        rule.setThemedContent {
            DashboardSection(state, {}, {}, { calls += "all $it" }, { group, on -> calls += "${group.id} $on" })
        }

        rule.onNodeWithTag(DASHBOARD_ALL_LIGHTS_TAG).tap()
        rule.onNodeWithText(Desk.name).tap()

        assertEquals(listOf("all false", "desk true"), calls)
    }

    @Test
    fun `tiles show the values and open their pages`() {
        val calls = mutableListOf<String>()
        val state = DashboardState(
            climates = listOf(DashboardClimate("Living", 20.5, 45)),
            lights = DashboardLights(true, listOf(DashboardRoom(Desk, true))),
            valve = DashboardValve(35, 21.0),
        )
        rule.setThemedContent { DashboardSection(state, { calls += "climate" }, { calls += "heating" }) }

        rule.onNodeWithText(string(R.string.chart_celsius, 20.5), useUnmergedTree = true).assertExists()
        rule.onNodeWithText(string(R.string.dashboard_comfort), useUnmergedTree = true).assertExists()
        rule.onNodeWithText(string(R.string.chart_percent, 45), useUnmergedTree = true).assertExists()
        rule.onNodeWithText(string(R.string.chart_percent, 35), useUnmergedTree = true).assertExists()
        rule.onNodeWithText(string(R.string.dashboard_light_on)).assertExists()
        rule.onNodeWithText(Desk.name).assertExists()
        rule.onNodeWithTag(DASHBOARD_CLIMATE_TAG).tap()
        rule.onNodeWithTag(DASHBOARD_VALVE_TAG).tap()

        assertEquals(listOf("climate", "heating"), calls)
    }

    @Test
    fun `gauge share and tone labels cover the scale`() {
        assertEquals(0f, temperatureShare(0.0))
        assertEquals(0.5f, temperatureShare(20.0))
        assertEquals(1f, temperatureShare(50.0))
        assertEquals(TemperatureTone.entries.size, TemperatureTone.entries.map(::toneLabel).toSet().size)
    }

    @Test
    fun `window sensors map to open closed and unknown`() {
        val door = SensorDto("C0:00:00:00:00:03", "Balcony", SensorKind.CONTACT, SensorReadingDto(contactOpen = true), stale = false)
        val state = DashboardState.of(
            HomeUiState.Loading,
            HeatingUiState(contactSensors = listOf(door, door.copy(name = "Bath", reading = SensorReadingDto(contactOpen = false)), door.copy(name = "Hall", stale = true))),
        )

        assertEquals(
            listOf(
                DashboardWindow("Balcony", true, DashboardItem.window(door.address)),
                DashboardWindow("Bath", false, DashboardItem.window(door.address)),
                DashboardWindow("Hall", null, DashboardItem.window(door.address)),
            ),
            state.windows,
        )
    }

    @Test
    fun `windows card shows the state of every sensor`() {
        val state = DashboardState(windows = listOf(DashboardWindow("Balcony", true), DashboardWindow("Bath", false), DashboardWindow("Hall", null)))
        rule.setThemedContent { DashboardSection(state, {}, {}) }

        rule.onNodeWithTag(DASHBOARD_WINDOWS_TAG).assertExists()
        rule.onNodeWithText("Balcony").assertExists()
        rule.onNodeWithText(string(R.string.state_open)).assertExists()
        rule.onNodeWithText(string(R.string.state_closed)).assertExists()
        rule.onNodeWithText(string(R.string.dashboard_unknown)).assertExists()
    }

    @Test
    fun `hidden cards are not shown and windows card needs sensors`() {
        val state = DashboardState(
            climates = listOf(DashboardClimate("Living", 20.5, 45)),
            valve = DashboardValve(35, 21.0),
        )
        val layout = DashboardLayout().withVisibility(DashboardCard.VALVE, false)
        rule.setThemedContent { DashboardSection(state, {}, {}, layout = layout) }

        rule.onNodeWithTag(DASHBOARD_CLIMATE_TAG).assertExists()
        rule.onNodeWithTag(DASHBOARD_VALVE_TAG).assertDoesNotExist()
        rule.onNodeWithTag(DASHBOARD_WINDOWS_TAG).assertDoesNotExist()
    }

    @Test
    fun `edit dialog reorders and hides cards`() {
        var layout by mutableStateOf(DashboardLayout())
        var dismissed = false
        rule.setThemedContent { DashboardEditDialog(layout, DashboardState(), { layout = it }, { dismissed = true }) }

        rule.onNodeWithTag(DashboardEditTags.up(DashboardCard.CLIMATE)).assertIsNotEnabled()
        rule.onNodeWithTag(DashboardEditTags.down(DashboardCard.VALVE)).assertIsNotEnabled()
        rule.onNodeWithTag(DashboardEditTags.down(DashboardCard.CLIMATE)).tap()
        assertEquals(DashboardCard.CLIMATE, layout.entries[1].card)

        rule.onNodeWithTag(DashboardEditTags.up(DashboardCard.VALVE)).tap()
        assertEquals(DashboardCard.VALVE, layout.entries[2].card)

        rule.onNodeWithTag(DashboardEditTags.visible(DashboardCard.LIGHTS)).tap()
        assertEquals(listOf(DashboardCard.WINDOWS, DashboardCard.CLIMATE, DashboardCard.VALVE), layout.visibleCards)

        rule.onNodeWithTag(DashboardEditTags.DONE).tap()
        assertEquals(true, dismissed)
    }

    @Test
    fun `hidden items are left out of the cards`() {
        val state = DashboardState(
            climates = listOf(DashboardClimate("Living", 20.5, 45, "climate:a"), DashboardClimate("Attic", 18.0, 50, "climate:b")),
            windows = listOf(DashboardWindow("Balcony", true, "window:a")),
            lights = DashboardLights(true, listOf(DashboardRoom(Desk, true), DashboardRoom(Ceiling, false))),
        )
        val layout = DashboardLayout()
            .withItem("climate:b", false)
            .withItem("window:a", false)
            .withItem(DashboardItem.ALL_LIGHTS, false)
            .withItem(DashboardItem.room(Ceiling.id), false)
        rule.setThemedContent { DashboardSection(state, {}, {}, layout = layout) }

        rule.onNodeWithText("Living").assertExists()
        rule.onNodeWithText("Attic").assertDoesNotExist()
        rule.onNodeWithTag(DASHBOARD_WINDOWS_TAG).assertDoesNotExist()
        rule.onNodeWithTag(DASHBOARD_ALL_LIGHTS_TAG).assertDoesNotExist()
        rule.onNodeWithText(Desk.name).assertExists()
        rule.onNodeWithText(Ceiling.name).assertDoesNotExist()
    }

    @Test
    fun `lights card disappears when everything in it is hidden`() {
        val state = DashboardState(lights = DashboardLights(true, listOf(DashboardRoom(Desk, true))))
        val layout = DashboardLayout().withItem(DashboardItem.ALL_LIGHTS, false).withItem(DashboardItem.room(Desk.id), false)
        rule.setThemedContent { DashboardSection(state, {}, {}, layout = layout) }

        rule.onNodeWithTag(DASHBOARD_LIGHTS_TAG).assertDoesNotExist()
    }

    @Test
    fun `options list every selectable item`() {
        val state = DashboardState(
            climates = listOf(DashboardClimate(null, 20.0, null)),
            windows = listOf(DashboardWindow("Balcony", true, "window:a")),
            lights = DashboardLights(true, listOf(DashboardRoom(Desk, true))),
            valve = DashboardValve(10, 21.0),
        )

        assertEquals(listOf(DashboardOption(DashboardItem.THERMOSTAT_CLIMATE, null)), state.options(DashboardCard.CLIMATE))
        assertEquals(listOf(DashboardOption("window:a", "Balcony")), state.options(DashboardCard.WINDOWS))
        assertEquals(
            listOf(DashboardOption(DashboardItem.ALL_LIGHTS, null), DashboardOption(DashboardItem.room(Desk.id), Desk.name)),
            state.options(DashboardCard.LIGHTS),
        )
        assertEquals(emptyList<DashboardOption>(), state.options(DashboardCard.VALVE))
    }

    @Test
    fun `edit dialog toggles single items`() {
        val state = DashboardState(lights = DashboardLights(true, listOf(DashboardRoom(Desk, true))))
        var layout by mutableStateOf(DashboardLayout())
        rule.setThemedContent { DashboardEditDialog(layout, state, { layout = it }, {}) }

        rule.onNodeWithTag(DashboardEditTags.item(DashboardItem.room(Desk.id))).tap()

        assertEquals(false, layout.isShown(DashboardItem.room(Desk.id)))
        assertEquals(true, layout.isShown(DashboardItem.ALL_LIGHTS))
    }
}
