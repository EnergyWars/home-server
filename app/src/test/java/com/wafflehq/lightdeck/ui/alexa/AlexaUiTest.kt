package com.wafflehq.lightdeck.ui.alexa

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import com.wafflehq.homeserver.shared.alexa.AlexaActionDto
import com.wafflehq.homeserver.shared.alexa.AlexaActionType
import com.wafflehq.homeserver.shared.alexa.AlexaCommand
import com.wafflehq.homeserver.shared.alexa.AlexaConfigDto
import com.wafflehq.homeserver.shared.alexa.AlexaDeviceDto
import com.wafflehq.homeserver.shared.alexa.AlexaStateDto
import com.wafflehq.homeserver.shared.alexa.AlexaSuggestions
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.repository.HomeData
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.ServerHomeFixture
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lightdeck.testutil.choose
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.testutil.tap
import com.wafflehq.lightdeck.ui.components.Shell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w320dp-h1200dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AlexaUiTest {
    @get:Rule(order = 0)
    val main = MainDispatcherRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private val valve = ServerTestData.VALVE_ADDRESS
    private val api = FakeHomeServerApi()
    private val fixture = ServerHomeFixture(api)
    private val heater = AlexaSuggestions.valveDevice("Heater", valve).copy(id = 1)

    private fun existing() {
        api.alexaState = api.alexaState.copy(config = AlexaConfigDto(true, "Home Server", listOf(heater)))
    }

    private fun editor(id: String) =
        AlexaDeviceEditorViewModel(SavedStateHandle(mapOf(AlexaDeviceEditorViewModel.ARG_ID to id)), api, fixture.data)

    @Test
    fun `list view model loads toggles generates and deletes`() {
        val viewModel = AlexaViewModel(api, fixture.data)

        viewModel.refresh()
        assertEquals(AlexaConfigDto(), viewModel.uiState.value.alexa?.config)
        viewModel.setEnabled(true)
        assertTrue(api.savedAlexa.last().enabled)

        viewModel.generate()
        assertEquals(listOf("Volora", "Hallway", "Living room", "Downstairs", "Bedroom"), api.alexaState.config.devices.map { it.name })
        assertEquals(5, viewModel.uiState.value.generated)

        viewModel.generate()
        assertEquals(0, viewModel.uiState.value.generated)
        assertEquals(5, api.alexaState.config.devices.size)

        viewModel.delete(api.alexaState.config.devices.first())
        assertEquals(4, viewModel.uiState.value.alexa?.config?.devices?.size)
        assertNull(viewModel.error.value)
    }

    @Test
    fun `new device is validated and saved`() {
        val viewModel = editor(AlexaDeviceEditorViewModel.NEW_ID)
        assertTrue(viewModel.isNew)
        assertTrue(viewModel.editor.value.loaded)

        viewModel.save()
        assertEquals(UiText.Res(R.string.alexa_invalid), viewModel.error.value)
        assertTrue(api.savedAlexa.isEmpty())

        viewModel.setName(" Heater ")
        val action = AlexaActionDto(AlexaActionType.VALVE_TARGET, valve, 23.0)
        viewModel.putAction(AlexaCommand.ON, null, action)
        viewModel.putAction(AlexaCommand.ON, 5, action.copy(value = 22.0))
        viewModel.putAction(AlexaCommand.ON, 0, action.copy(value = 24.0))
        viewModel.putAction(AlexaCommand.OFF, null, action.copy(value = 4.0))
        viewModel.putAction(AlexaCommand.BRIGHTNESS, null, AlexaActionDto(AlexaActionType.VALVE_MIN_OPENING, valve))
        viewModel.removeAction(AlexaCommand.OFF, 0)
        viewModel.putAction(AlexaCommand.OFF, null, action.copy(value = 4.0))
        viewModel.save()

        assertTrue(viewModel.editor.value.saved)
        val saved = api.savedAlexa.single().devices.single()
        assertEquals("Heater", saved.name)
        assertEquals(listOf(24.0, 22.0), saved.onActions.map { it.value })
        assertEquals(listOf(4.0), saved.offActions.map { it.value })
        assertEquals(1, saved.brightnessActions.size)
    }

    @Test
    fun `name is limited in length`() {
        val viewModel = editor(AlexaDeviceEditorViewModel.NEW_ID)
        viewModel.setName("x".repeat(60))
        assertEquals(32, viewModel.editor.value.device.name.length)
    }

    @Test
    fun `existing device is loaded and replaced in place`() {
        existing()
        val viewModel = editor("1")
        assertEquals(heater, viewModel.editor.value.device)
        assertEquals(false, viewModel.isNew)

        viewModel.setName("Bedroom heater")
        viewModel.save()

        assertTrue(viewModel.editor.value.saved)
        val saved = api.savedAlexa.single().devices.single()
        assertEquals(1, saved.id)
        assertEquals("Bedroom heater", saved.name)
    }

    @Test
    fun `missing device shows an error`() {
        val viewModel = editor("9")

        assertNotNull(viewModel.error.value)
        assertEquals(false, viewModel.editor.value.loaded)
    }

    @Test
    fun `list content describes devices and reports actions`() {
        val calls = mutableListOf<String>()
        val actions = AlexaActions(
            onOpen = { calls += "open $it" },
            onCreate = { calls += "create" },
            onEnabled = { calls += "enabled $it" },
            onGenerate = { calls += "generate" },
            onDelete = { calls += "delete ${it.id}" },
        )
        val lamp = AlexaDeviceDto(2, "Lamp", onActions = listOf(AlexaActionDto(AlexaActionType.LIGHT_ON, "light-1")))
        val state = AlexaUiState(
            AlexaStateDto(AlexaConfigDto(true, "Home Server", listOf(heater, lamp)), listening = false, port = 80, bridgeId = "x"),
            generated = 3,
        )
        val data = HomeData(snapshot = ServerTestData.snapshot, valves = listOf(ServerTestData.valve))
        rule.setThemedContent { AlexaContent(Shell(), state, data, null, false, actions) }

        rule.onNodeWithText(string(R.string.alexa_not_listening, 80)).assertExists()
        rule.onNodeWithText(string(R.string.alexa_generated, 3)).assertExists()
        rule.onNodeWithText(string(R.string.alexa_summary, string(R.string.alexa_command_on), string(R.string.alexa_action_light_on, "Volora"))).assertExists()
        rule.onNodeWithTag(AlexaTags.ENABLED).tap()
        rule.onNodeWithTag(AlexaTags.GENERATE).tap()
        rule.onNodeWithTag(AlexaTags.card(1)).tap()
        rule.onNodeWithTag(AlexaTags.delete(2)).tap()
        rule.onNodeWithText("Delete").performClick()
        rule.onNodeWithTag(AlexaTags.ADD).performClick()

        assertEquals(listOf("enabled false", "generate", "open 1", "delete 2", "create"), calls)
    }

    @Test
    fun `list content shows the running bridge and the empty hint`() {
        val state = AlexaUiState(AlexaStateDto(AlexaConfigDto(true), listening = true, port = 8081, bridgeId = "x"), generated = 0)
        rule.setThemedContent { AlexaContent(Shell(), state, HomeData(), null, false, AlexaActions()) }

        rule.onNodeWithText(string(R.string.alexa_listening, 8081)).assertExists()
        rule.onNodeWithText(string(R.string.alexa_generated_none)).assertExists()
        rule.onNodeWithText(string(R.string.alexa_empty)).assertExists()
    }

    @Test
    fun `list content without state shows only the intro`() {
        rule.setThemedContent { AlexaContent(Shell(), AlexaUiState(), HomeData(), null, true, AlexaActions()) }

        rule.onNodeWithText(string(R.string.alexa_intro)).assertExists()
        rule.onNodeWithTag(AlexaTags.ENABLED).assertDoesNotExist()
    }

    @Test
    fun `editor content edits actions through the dialog`() {
        var state by mutableStateOf(AlexaEditorState(heater, loaded = true))
        val calls = mutableListOf<String>()
        val actions = AlexaEditorActions(
            onName = { state = state.copy(device = state.device.copy(name = it)) },
            onPutAction = { command, index, action -> calls += "put $command $index ${action.type} ${action.targetId} ${action.value}" },
            onRemoveAction = { command, index -> calls += "remove $command $index" },
        )
        val refs = RoutineReferences(ServerTestData.snapshot, listOf(ServerTestData.valve))
        rule.setThemedContent { AlexaDeviceEditorContent(false, state, refs, null, false, actions) }

        rule.onNodeWithTag(AlexaEditorTags.NAME).performTextReplacement("Renamed")
        rule.onNodeWithTag(AlexaEditorTags.add(AlexaCommand.ON)).tap()
        rule.onNodeWithTag(AlexaEditorTags.ITEM_SAVE).performClick()

        rule.onNodeWithTag(AlexaEditorTags.action(AlexaCommand.ON, 0)).tap()
        rule.onNodeWithTag(AlexaEditorTags.VALUE).performTextReplacement("25")
        rule.onNodeWithTag(AlexaEditorTags.ITEM_SAVE).performClick()

        rule.onNodeWithTag(AlexaEditorTags.add(AlexaCommand.BRIGHTNESS)).tap()
        rule.choose(AlexaEditorTags.TYPE, string(R.string.alexa_type_valve_opening))
        rule.onNodeWithTag(AlexaEditorTags.USE_ALEXA).tap()
        rule.onNodeWithTag(AlexaEditorTags.VALUE).performTextReplacement("30")
        rule.onNodeWithTag(AlexaEditorTags.ITEM_SAVE).performClick()

        rule.onNodeWithTag(AlexaEditorTags.add(AlexaCommand.OFF)).tap()
        rule.onNodeWithTag(AlexaEditorTags.ITEM_CANCEL).performClick()
        rule.onNodeWithTag(AlexaEditorTags.remove(AlexaCommand.OFF, 0)).tap()

        assertEquals("Renamed", state.device.name)
        assertEquals(
            listOf(
                "put ON null LIGHT_ON light-1 null",
                "put ON 0 VALVE_TARGET $valve 25.0",
                "put BRIGHTNESS null VALVE_MIN_OPENING $valve 30.0",
                "remove OFF 0",
            ),
            calls,
        )
    }

    @Test
    fun `editor content without targets disables the dialog and shows issues`() {
        val state = AlexaEditorState(AlexaDeviceDto(name = ""), loaded = true)
        rule.setThemedContent {
            AlexaDeviceEditorContent(true, state, RoutineReferences(null, null), UiText.Res(R.string.alexa_invalid), false, AlexaEditorActions())
        }

        rule.onNodeWithText(string(R.string.alexa_invalid)).assertExists()
        rule.onNodeWithTag(AlexaEditorTags.add(AlexaCommand.ON)).tap()
        rule.onNodeWithText(string(R.string.alexa_no_targets)).assertExists()
    }
}
