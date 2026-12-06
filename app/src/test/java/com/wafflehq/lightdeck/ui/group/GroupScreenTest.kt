package com.wafflehq.lightdeck.ui.group

import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.SavedStateHandle
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.domain.model.BridgeConnection
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.model.LightCapabilities
import com.wafflehq.lightdeck.domain.model.LightColor
import com.wafflehq.lightdeck.domain.model.Preset
import com.wafflehq.lightdeck.testutil.Ceiling
import com.wafflehq.lightdeck.testutil.FakeApiFactory
import com.wafflehq.lightdeck.testutil.FakeHueApi
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.SampleConnection
import com.wafflehq.lightdeck.testutil.homeRepository
import com.wafflehq.lightdeck.testutil.light
import com.wafflehq.lightdeck.testutil.preset
import com.wafflehq.lightdeck.testutil.presetRepository
import com.wafflehq.lightdeck.testutil.scene
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.ui.components.BRIGHTNESS_TAG
import com.wafflehq.lightdeck.ui.components.COLOR_SWATCH_TAG
import com.wafflehq.lightdeck.ui.components.ColorChoices
import com.wafflehq.lightdeck.ui.components.LOADING_TAG
import com.wafflehq.lightdeck.ui.components.TEMPERATURE_SLIDER_TAG
import com.wafflehq.lightdeck.ui.components.TEMPERATURE_SWATCH_TAG
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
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
class GroupScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @After
    fun tearDown() = scope.cancel()

    private val actions = GroupActions(
        onToggle = { calls += "toggle:$it" },
        onBrightness = { calls += "brightness:${it.toInt()}" },
        onColor = { calls += "color:${it::class.simpleName}" },
        onLightToggle = { light, on -> calls += "lightToggle:${light.id}:$on" },
        onLightBrightness = { light, value -> calls += "lightBrightness:${light.id}:${value.toInt()}" },
        onLightColor = { light, color -> calls += "lightColor:${light.id}:${color::class.simpleName}" },
        onLightEffect = { light, effect -> calls += "effect:${light.id}:$effect" },
        onPreset = { calls += "preset:${it.name}" },
        onScene = { calls += "scene:${it.name}" },
        onSavePreset = { calls += "save:${it.name}:${it.id}" },
        onDeletePreset = { calls += "delete:${it.name}" },
        onMovePreset = { preset, offset -> calls += "move:${preset.name}:$offset" },
        newPresetDraft = { fromCurrent ->
            Preset(Preset.NEW_ID, if (fromCurrent) "Current" else "", "ceiling", 60, null, 0)
        },
        onRetry = { calls += "retry" },
        onSetup = { calls += "setup" },
    )

    private val ready = GroupUiState.Ready(
        group = Ceiling,
        lights = listOf(
            light("l1", "Middle", isOn = true),
            light("l2", "", capabilities = LightCapabilities.OnOffOnly),
        ),
        presets = listOf(preset(1, "ceiling", name = "Evening"), preset(2, "ceiling", name = "Night")),
        scenes = listOf(scene("s1", "ceiling", "Relax")),
        choices = ColorChoices(153..500, supportsColor = true),
    )

    private fun show(state: GroupUiState) {
        rule.setThemedContent {
            GroupScreen(state, { calls += "back" }, SnackbarHostState(), actions)
        }
    }

    private fun scrollTo(tag: String) {
        rule.onNodeWithTag(GROUP_LIST_TAG).performScrollToNode(hasTestTag(tag))
    }

    @Test
    fun `group controls change power brightness and color`() {
        show(ready)

        rule.onAllNodesWithText(string(R.string.action_turn_off))[0].performClick()
        rule.onNodeWithTag(BRIGHTNESS_TAG).performSemanticsAction(SemanticsActions.SetProgress) { it(25f) }
        rule.onNodeWithTag(TEMPERATURE_SWATCH_TAG + "0").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag(TEMPERATURE_SLIDER_TAG).performSemanticsAction(SemanticsActions.SetProgress) { it(4000f) }
        rule.onNodeWithTag(COLOR_SWATCH_TAG + "0").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithContentDescription(string(R.string.label_back)).performClick()

        assertEquals(
            listOf("toggle:false", "brightness:25", "color:Temperature", "color:Temperature", "color:Xy", "back"),
            calls,
        )
    }

    @Test
    fun `presets and scenes can be applied`() {
        show(ready)
        scrollTo(PRESET_TILE_TAG + 1)
        rule.onNodeWithTag(PRESET_TILE_TAG + 1).performClick()
        rule.onNodeWithTag(GROUP_LIST_TAG).performScrollToNode(hasText("Relax"))
        rule.onNodeWithText("Relax").performClick()

        assertEquals(listOf("preset:Evening", "scene:Relax"), calls)
    }

    @Test
    fun `long press edits moves and deletes presets`() {
        show(ready)
        scrollTo(PRESET_TILE_TAG + 1)
        rule.onNodeWithTag(PRESET_TILE_TAG + 1).performTouchInput { longClick() }
        rule.onNodeWithText(string(R.string.preset_edit_title)).assertIsDisplayed()
        rule.onNodeWithContentDescription(string(R.string.action_move_down)).performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithContentDescription(string(R.string.action_delete)).performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithText(string(R.string.preset_delete_message, "Evening")).assertExists()
        rule.onNodeWithText(string(com.wafflehq.lib.uicore.R.string.uicore_delete)).performClick()

        scrollTo(PRESET_TILE_TAG + 2)
        rule.onNodeWithTag(PRESET_TILE_TAG + 2).performTouchInput { longClick() }
        rule.onNodeWithContentDescription(string(R.string.action_move_up)).performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag(PRESET_NAME_TAG).performTextReplacement("Late")
        rule.onNodeWithTag(PRESET_SAVE_TAG).performClick()

        assertEquals(listOf("move:Evening:1", "delete:Evening", "move:Night:-1", "save:Late:2"), calls)
    }

    @Test
    fun `new presets start empty or from the current state`() {
        show(ready)
        scrollTo(NEW_PRESET_TAG)
        rule.onNodeWithTag(NEW_PRESET_TAG).performClick()
        rule.onNodeWithTag(PRESET_NAME_TAG).assertExists()
        rule.onNodeWithText(string(R.string.action_cancel)).performClick()

        scrollTo(SAVE_CURRENT_TAG)
        rule.onNodeWithTag(SAVE_CURRENT_TAG).performClick()
        rule.onNodeWithTag(PRESET_SAVE_TAG).performClick()

        assertEquals(listOf("save:Current:0"), calls)
    }

    @Test
    fun `lights can be switched dimmed and customized`() {
        show(ready)
        scrollTo(LIGHT_BRIGHTNESS_TAG + "l1")
        rule.onNodeWithTag(LIGHT_BRIGHTNESS_TAG + "l1").performSemanticsAction(SemanticsActions.SetProgress) { it(40f) }
        scrollTo(LIGHT_CARD_TAG + "l2")
        rule.onNodeWithText(string(R.string.light_unnamed)).assertIsDisplayed()
        rule.onAllNodesWithText(string(R.string.action_turn_on)).let { it[it.fetchSemanticsNodes().lastIndex] }.performClick()

        scrollTo(LIGHT_CARD_TAG + "l1")
        rule.onNodeWithContentDescription(string(R.string.cd_light_colors, "Middle")).performClick()
        rule.onNodeWithTag(LIGHT_DIALOG_TAG).assertIsDisplayed()
        rule.onNodeWithTag(LIGHT_DIALOG_TAG).performScrollToNode(hasTestTag(EFFECT_TAG + "CANDLE"))
        rule.onNodeWithTag(EFFECT_TAG + "CANDLE").performClick()
        rule.onAllNodesWithTag(TEMPERATURE_SWATCH_TAG + "0").onLast().performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag(LIGHT_DIALOG_CLOSE_TAG).performClick()

        assertEquals(
            listOf("lightBrightness:l1:40", "lightToggle:l2:true", "effect:l1:CANDLE", "lightColor:l1:Temperature"),
            calls,
        )
        assertTrue(rule.onAllNodesWithText(string(R.string.label_effects)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `loading missing and failed states`() {
        var state by mutableStateOf<GroupUiState>(GroupUiState.Loading)
        rule.setThemedContent { GroupScreen(state, {}, SnackbarHostState(), actions) }
        rule.onNodeWithTag(LOADING_TAG).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.group_title)).assertIsDisplayed()

        state = GroupUiState.Missing
        rule.onNodeWithText(string(R.string.group_missing)).assertIsDisplayed()

        state = GroupUiState.Failed(HueError.API)
        rule.onNodeWithText(string(R.string.action_retry)).performClick()
        assertEquals(listOf("retry"), calls)
    }

    @Test
    fun `route binds the view model`() {
        val api = FakeHueApi()
        val connection = MutableStateFlow<BridgeConnection?>(SampleConnection)
        val home = homeRepository(scope, connection, FakeApiFactory(api), interval = 0L)
        val viewModel = GroupViewModel(
            SavedStateHandle(mapOf(GroupViewModel.GROUP_ID_ARG to "ceiling")),
            home,
            presetRepository(),
            SettingsRepository(FakePreferencesDataStore()),
        )
        rule.setThemedContent { GroupRoute(onBack = {}, onOpenSetup = {}, viewModel = viewModel) }
        rule.waitUntil(5_000) { viewModel.uiState.value is GroupUiState.Ready }
        rule.onNodeWithText("Ceiling").assertIsDisplayed()
        rule.onNodeWithTag(COLOR_SWATCH_TAG + "3").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(5_000) { api.commands.isNotEmpty() }
        assertTrue(api.commands.single().second.color is LightColor.Xy)
    }
}
