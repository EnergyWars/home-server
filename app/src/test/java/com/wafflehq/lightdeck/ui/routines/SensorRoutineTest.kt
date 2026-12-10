package com.wafflehq.lightdeck.ui.routines

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.wafflehq.homeserver.shared.model.Brightness
import com.wafflehq.homeserver.shared.model.EventDto
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.routine.BrightnessCondition
import com.wafflehq.homeserver.shared.routine.BrightnessTrigger
import com.wafflehq.homeserver.shared.routine.ButtonEvents
import com.wafflehq.homeserver.shared.routine.ButtonTrigger
import com.wafflehq.homeserver.shared.routine.Comparison
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.ContactCondition
import com.wafflehq.homeserver.shared.routine.ContactTrigger
import com.wafflehq.homeserver.shared.routine.HumidityCondition
import com.wafflehq.homeserver.shared.routine.HumidityTrigger
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.routine.TemperatureCondition
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import com.wafflehq.homeserver.shared.routine.TriggerDto
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RefKind
import com.wafflehq.lightdeck.domain.routine.RoutineAiGenerator
import com.wafflehq.lightdeck.domain.routine.RoutineDescriber
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.lightdeck.domain.routine.RoutineTemplates
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.testutil.tap
import com.wafflehq.lightdeck.ui.components.Shell
import com.wafflehq.lightdeck.ui.events.EventsActions
import com.wafflehq.lightdeck.ui.events.EventsContent
import com.wafflehq.lightdeck.ui.events.EventsState
import com.wafflehq.lightdeck.ui.history.ServerHistoryActions
import com.wafflehq.lightdeck.ui.history.ServerHistoryContent
import com.wafflehq.lightdeck.ui.history.ServerHistoryState
import com.wafflehq.lightdeck.ui.statistics.StatisticsRange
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
class SensorRoutineTest {
    @get:Rule
    val rule = createComposeRule()

    private val contact = ServerTestData.CONTACT_ADDRESS
    private val climate = ServerTestData.CLIMATE_ADDRESS
    private val sensors = listOf(ServerTestData.contactSensor, ServerTestData.climateSensor)
    private val refs = RoutineReferences(ServerTestData.snapshot, listOf(ServerTestData.valve), sensors)

    private val triggers: List<TriggerDto> = listOf(
        ContactTrigger(contact, true), HumidityTrigger(climate, Comparison.ABOVE, 60),
        BrightnessTrigger(contact, Brightness.DARK), ButtonTrigger(contact),
    )
    private val conditions: List<ConditionDto> = listOf(
        ContactCondition(contact, true), HumidityCondition(climate, Comparison.ABOVE, 60),
        BrightnessCondition(climate, Brightness.DARK), TemperatureCondition(TemperatureSource.BLE_SENSOR, climate, Comparison.BELOW, 19.0),
    )

    private val savedTriggers = mutableListOf<TriggerDto>()
    private val savedConditions = mutableListOf<ConditionDto>()
    private var editor by mutableStateOf(EditorState(RoutineDto(name = "s", triggers = triggers, conditions = conditions), loaded = true))

    private fun show() {
        val actions = EditorActions(onTrigger = { _, t -> savedTriggers += t }, onConditions = { _, c -> savedConditions += c.filterNot { it in conditions } })
        rule.setThemedContent { RoutineEditorContent(false, editor, refs, false, AiState(), null, false, actions) }
    }

    private fun edit(section: Section, index: Int, change: () -> Unit = {}) = edit(EditorTags.item(section, index), change)

    private fun editCondition(index: Int, change: () -> Unit = {}) =
        edit(ConditionTreeTags.row(EditorTags.conditionScope(0), listOf(index)), change)

    private fun edit(tag: String, change: () -> Unit) {
        rule.onNodeWithTag(tag).tap()
        change()
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()
        rule.waitForIdle()
    }

    @Test
    fun `sensor triggers can be edited`() {
        show()

        edit(Section.TRIGGER, 0) {
            rule.onNodeWithTag(ItemFieldTags.SWITCH).tap()
            rule.onNodeWithTag(ItemFieldTags.NUMBER).performTextReplacement("5")
        }
        edit(Section.TRIGGER, 1) { rule.onNodeWithTag(ItemFieldTags.NUMBER).performTextReplacement("70") }
        edit(Section.TRIGGER, 2)
        edit(Section.TRIGGER, 3)

        assertEquals(
            listOf(ContactTrigger(contact, false, 5), HumidityTrigger(climate, Comparison.ABOVE, 70), triggers[2], triggers[3]),
            savedTriggers,
        )
    }

    @Test
    fun `sensor conditions can be edited`() {
        show()

        editCondition(0) { rule.onNodeWithTag(ItemFieldTags.SWITCH).tap() }
        editCondition(1) { rule.onNodeWithTag(ItemFieldTags.NUMBER).performTextReplacement("40") }
        editCondition(2)
        editCondition(3)

        assertEquals(listOf(ContactCondition(contact, false), HumidityCondition(climate, Comparison.ABOVE, 40)), savedConditions)
    }

    @Test
    fun `references separate hue and bluetooth sensors`() {
        assertEquals(listOf("motion-1"), refs.options(RefKind.HUE_MOTION).map { it.id })
        assertEquals(listOf("motion-1", contact), refs.options(RefKind.MOTION).map { it.id })
        assertEquals(listOf(climate), refs.options(RefKind.HUMIDITY).map { it.id })
        assertEquals(listOf(climate), refs.temperatureSources(TemperatureSource.BLE_SENSOR).map { it.id })
        assertTrue(refs.options(RefKind.LIGHT_LEVEL).any { it.id == climate })
        assertTrue(refs.isBluetoothSensor(contact.lowercase()))
        assertEquals(ButtonEvents.SHORT_RELEASE, (triggers[3] as ButtonTrigger).event)
    }

    @Test
    fun `describer and templates cover the new types`() {
        val describer = RoutineDescriber(RoutineReferences(HomeSnapshotDto(), null, sensors))
        val texts = triggers.map(describer::trigger) + describer.trigger(ContactTrigger(contact, false, 3)) + conditions.map(describer::condition)

        assertTrue(texts.all { it is UiText.Res })
        RoutineTemplates.triggers.forEach { assertTrue(it.type.isInstance(it.create(refs))) }
        RoutineTemplates.conditions.forEach { assertTrue(it.type.isInstance(it.create(refs))) }
    }

    @Test
    fun `ai prompt lists the bluetooth sensors`() {
        val generator = RoutineAiGenerator(com.wafflehq.lightdeck.testutil.FakeGeminiGateway())
        val text = generator.buildUserText("x", HomeSnapshotDto(), emptyList(), sensors)

        assertTrue(text.contains("contactSensors") && text.contains(contact) && text.contains(climate))
    }

    @Test
    fun `events translate sensor values`() {
        val events = listOf(
            EventDto(1, "2026-12-05T10:00:00Z", EventSource.SENSOR, "contact", contact, "Window", "true"),
            EventDto(2, "2026-12-05T10:00:00Z", EventSource.SYSTEM, "heating_lock", "l", "Lock", "false"),
            EventDto(3, "2026-12-05T10:00:00Z", EventSource.SENSOR, "brightness", contact, "Window", "twilight"),
            EventDto(4, "2026-12-05T10:00:00Z", EventSource.SENSOR, "humidity", climate, "Bath", "55"),
        )
        rule.setThemedContent { EventsContent(Shell(), EventsState(events = events, loaded = true), null, false, EventsActions()) }

        rule.onNodeWithText(string(R.string.state_open)).assertExists()
        rule.onNodeWithText(string(R.string.event_lock_released)).assertExists()
        rule.onNodeWithText(string(R.string.brightness_twilight)).assertExists()
        rule.onNodeWithText("55").assertExists()
    }

    @Test
    fun `history shows door and climate charts`() {
        val state = ServerHistoryState(StatisticsRange.DAY, sensors = ServerTestData.sensorHistory)
        rule.setThemedContent { ServerHistoryContent(Shell(), state, null, false, ServerHistoryActions()) }

        rule.onNodeWithText(string(R.string.history_sensors_title)).assertExists()
        rule.onNodeWithText(string(R.string.history_sensor_temperature, 20.0, 21.0, 22.0)).assertExists()
        rule.onNodeWithText(string(R.string.history_valve_no_data)).assertExists()
    }
}
