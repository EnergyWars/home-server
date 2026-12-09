package com.wafflehq.lightdeck.ui.routines

import com.wafflehq.homeserver.shared.routine.RoutineBranchDto
import androidx.compose.ui.test.assertTextContains
import com.wafflehq.lib.quickpicker.QuickPickerTestTags
import com.wafflehq.homeserver.shared.routine.ValveStageAction
import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.routine.ActionDto
import com.wafflehq.homeserver.shared.routine.ButtonEvents
import com.wafflehq.homeserver.shared.routine.ButtonTrigger
import com.wafflehq.homeserver.shared.routine.Comparison
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.DayPhase
import com.wafflehq.homeserver.shared.routine.DayPhaseCondition
import com.wafflehq.homeserver.shared.routine.DelayAction
import com.wafflehq.homeserver.shared.routine.IntervalTrigger
import com.wafflehq.homeserver.shared.routine.LightAction
import com.wafflehq.homeserver.shared.routine.LightLevelCondition
import com.wafflehq.homeserver.shared.routine.LightLevelTrigger
import com.wafflehq.homeserver.shared.routine.LightStateCondition
import com.wafflehq.homeserver.shared.routine.LightStateTrigger
import com.wafflehq.homeserver.shared.routine.MotionSensorAction
import com.wafflehq.homeserver.shared.routine.MotionStateCondition
import com.wafflehq.homeserver.shared.routine.MotionTrigger
import com.wafflehq.homeserver.shared.routine.NoMotionTrigger
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.routine.RoutineIssue
import com.wafflehq.homeserver.shared.routine.RoutineIssueCode
import com.wafflehq.homeserver.shared.routine.RoutinePart
import com.wafflehq.homeserver.shared.routine.SceneAction
import com.wafflehq.homeserver.shared.routine.SunEvent
import com.wafflehq.homeserver.shared.routine.SunTrigger
import com.wafflehq.homeserver.shared.routine.TargetType
import com.wafflehq.homeserver.shared.routine.TemperatureCondition
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import com.wafflehq.homeserver.shared.routine.TemperatureTrigger
import com.wafflehq.homeserver.shared.routine.TimeTrigger
import com.wafflehq.homeserver.shared.routine.TimeWindowCondition
import com.wafflehq.homeserver.shared.routine.TriggerDto
import com.wafflehq.homeserver.shared.routine.ValveBoostAction
import com.wafflehq.homeserver.shared.routine.ValveBoostStopAction
import com.wafflehq.homeserver.shared.routine.ValveTargetAction
import com.wafflehq.homeserver.shared.routine.Weekday
import com.wafflehq.homeserver.shared.routine.WeekdayCondition
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lightdeck.testutil.choose
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.testutil.tap
import com.wafflehq.lib.gemini.GeminiError
import org.junit.Assert.assertEquals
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
class RoutineEditorScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val refs = RoutineReferences(ServerTestData.snapshot, listOf(ServerTestData.valve))
    private val address = ServerTestData.VALVE_ADDRESS

    private val triggers: List<TriggerDto> = listOf(
        TimeTrigger("07:00"), SunTrigger(SunEvent.SUNSET, -10), IntervalTrigger(30), MotionTrigger("motion-1"),
        NoMotionTrigger("motion-1", 5), LightLevelTrigger("level-1", Comparison.BELOW, 20.0),
        TemperatureTrigger(TemperatureSource.HUE_SENSOR, "temp-1", Comparison.BELOW, 20.0), ButtonTrigger("button-1"),
        LightStateTrigger(TargetType.GROUP, "room-1", true),
    )
    private val conditions: List<ConditionDto> = listOf(
        TimeWindowCondition("07:00", "22:00"), WeekdayCondition(Weekday.ALL), DayPhaseCondition(DayPhase.DARK),
        LightLevelCondition("level-1", Comparison.BELOW, 20.0), LightStateCondition(TargetType.GROUP, "room-1", false),
        MotionStateCondition("motion-1", true), TemperatureCondition(TemperatureSource.VALVE, address, Comparison.BELOW, 19.0),
    )
    private val actions: List<ActionDto> = listOf(
        LightAction(TargetType.GROUP, "room-1", LightCommandDto(on = true, brightness = 80.0)), SceneAction("scene-1"),
        ValveTargetAction(address, 21.0), ValveBoostAction(address, 1800), ValveBoostStopAction(address),
        MotionSensorAction("motion-1", false), DelayAction(60), ValveStageAction(address, 2),
    )
    private val routine = RoutineDto(id = "r1", name = "All", triggers = triggers, conditions = conditions, actions = actions)

    private val savedTriggers = mutableListOf<Pair<Int?, TriggerDto>>()
    private val savedConditions = mutableListOf<Pair<Int?, ConditionDto>>()
    private val savedActions = mutableListOf<Pair<Int?, ActionDto>>()
    private val calls = mutableListOf<String>()

    private var editorState by mutableStateOf(EditorState(routine, loaded = true))

    private fun editRoutine(transform: (RoutineDto) -> RoutineDto) {
        editorState = editorState.copy(routine = transform(editorState.routine))
    }

    private val editorActions = EditorActions(
        onBack = { calls += "back" },
        onSave = { calls += "save" },
        onName = { name ->
            calls += "name $name"
            editRoutine { it.copy(name = name) }
        },
        onEnabled = { enabled ->
            calls += "enabled $enabled"
            editRoutine { it.copy(enabled = enabled) }
        },
        onCooldown = { seconds ->
            calls += "cooldown $seconds"
            editRoutine { it.copy(cooldownSeconds = seconds) }
        },
        onTrigger = { i, t -> savedTriggers += i to t },
        onCondition = { i, c -> savedConditions += i to c },
        onAction = { i, a -> savedActions += i to a },
        onRemove = { s, i -> calls += "remove $s $i" },
        onMove = { i, o -> calls += "move $i $o" },
        onGenerate = { calls += "generate $it" },
        onDismissAiError = { calls += "dismissAi" },
    )

    private fun show(
        editor: EditorState = EditorState(routine, loaded = true),
        references: RoutineReferences = refs,
        aiConfigured: Boolean = true,
        ai: AiState = AiState(),
        isNew: Boolean = false,
        error: UiText? = null,
    ) {
        editorState = editor
        rule.setThemedContent { RoutineEditorContent(isNew, editorState, references, aiConfigured, ai, error, false, editorActions) }
    }

    private fun roundTrip(section: Section, index: Int) {
        rule.onNodeWithTag(EditorTags.item(section, index)).tap()
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()
        rule.waitForIdle()
    }

    @Test
    fun `variants have their own items and can be added and removed`() {
        val branch = RoutineBranchDto(listOf(IntervalTrigger(5)), listOf(DayPhaseCondition(DayPhase.DARK)))
        val seen = mutableListOf<String>()
        editorState = EditorState(RoutineDto(name = "v", branches = listOf(branch)), loaded = true)
        val branchActions = EditorActions(
            onAddBranch = { seen += "add" },
            onRemoveBranch = { seen += "removeBranch $it" },
            onBranchTrigger = { b, i, _ -> seen += "trigger $b $i" },
            onBranchCondition = { b, i, _ -> seen += "condition $b $i" },
            onBranchRemove = { b, s, i -> seen += "remove $b $s $i" },
        )
        rule.setThemedContent { RoutineEditorContent(false, editorState, refs, false, AiState(), null, false, branchActions) }

        rule.onNodeWithTag(EditorTags.item(Section.TRIGGER, 0, 1)).tap()
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(EditorTags.item(Section.CONDITION, 0, 1)).tap()
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(EditorTags.remove(Section.TRIGGER, 0, 1)).tap()
        rule.onNodeWithTag(EditorTags.remove(Section.CONDITION, 0, 1)).tap()
        rule.onNodeWithTag(EditorTags.ADD_BRANCH).tap()
        rule.onNodeWithTag(EditorTags.removeBranch(1)).tap()

        assertEquals(
            listOf("trigger 1 0", "condition 1 0", "remove 1 TRIGGER 0", "remove 1 CONDITION 0", "add", "removeBranch 1"),
            seen,
        )
    }

    @Test
    fun `every item type round trips through its dialog`() {
        show()

        triggers.indices.forEach { roundTrip(Section.TRIGGER, it) }
        conditions.indices.forEach { roundTrip(Section.CONDITION, it) }
        actions.indices.forEach { roundTrip(Section.ACTION, it) }

        assertEquals(triggers.mapIndexed { i, t -> i to t }, savedTriggers)
        assertEquals(conditions.mapIndexed { i, c -> i to c }, savedConditions)
        assertEquals(actions.mapIndexed { i, a -> i to a }, savedActions)
    }

    @Test
    fun `a heating level can be chosen for a routine`() {
        show()
        val index = actions.lastIndex

        rule.onNodeWithTag(EditorTags.item(Section.ACTION, index)).tap()
        rule.choose(ItemFieldTags.STAGE, string(R.string.field_stage_option, 4))
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()

        assertEquals(listOf<Pair<Int?, ActionDto>>(index to ValveStageAction(address, 4)), savedActions)
    }

    @Test
    fun `header fields and list controls`() {
        show(error = UiText.Res(R.string.editor_invalid))

        rule.onNodeWithText(string(R.string.editor_title_edit)).assertExists()
        rule.onNodeWithText(string(R.string.editor_invalid)).assertExists()
        rule.onNodeWithTag(EditorTags.NAME).performTextReplacement("Night")
        rule.onNodeWithTag(EditorTags.ENABLED).tap()
        rule.onNodeWithTag(EditorTags.COOLDOWN).performTextReplacement("120")
        rule.onNodeWithTag(EditorTags.remove(Section.TRIGGER, 0)).tap()
        rule.onNodeWithTag(EditorTags.up(1)).tap()
        rule.onNodeWithTag(EditorTags.down(0)).tap()

        assertEquals(listOf("name Night", "enabled false", "cooldown 120", "remove TRIGGER 0", "move 1 -1", "move 0 1"), calls)
    }

    @Test
    fun `adding items starts with first template and type can change`() {
        show(EditorState(RoutineDto(name = ""), loaded = true), isNew = true)

        rule.onNodeWithText(string(R.string.editor_title_new)).assertExists()
        rule.onNodeWithText(string(R.string.editor_triggers_hint)).assertExists()
        rule.onNodeWithTag(EditorTags.add(Section.TRIGGER)).tap()
        rule.choose(EditorTags.ITEM_TYPE, string(R.string.trigger_interval))
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()

        rule.onNodeWithTag(EditorTags.add(Section.CONDITION)).tap()
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()
        rule.onNodeWithTag(EditorTags.add(Section.ACTION)).tap()
        rule.onNodeWithTag(EditorTags.ITEM_CANCEL).performClick()

        assertEquals(listOf<Pair<Int?, TriggerDto>>(null to IntervalTrigger(30)), savedTriggers)
        assertEquals(listOf<Pair<Int?, ConditionDto>>(null to TimeWindowCondition("07:00", "22:00")), savedConditions)
        assertTrue(savedActions.isEmpty())
    }

    private fun typeTime(fieldTag: String, digits: String) {
        rule.onNodeWithTag(fieldTag).performClick()
        digits.forEach { rule.onNodeWithTag(QuickPickerTestTags.digit(it.digitToInt())).performClick() }
        rule.waitForIdle()
    }

    @Test
    fun `an unreadable time can be replaced with the quick picker`() {
        show(EditorState(routine.copy(triggers = listOf(TimeTrigger("later"))), loaded = true))

        rule.onNodeWithTag(EditorTags.item(Section.TRIGGER, 0)).tap()
        rule.onNodeWithTag(ItemFieldTags.TIME).assertTextContains("00:00")
        typeTime(ItemFieldTags.TIME, "0615")
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()

        assertEquals(listOf<Pair<Int?, TriggerDto>>(0 to TimeTrigger("06:15")), savedTriggers)
    }

    @Test
    fun `trigger fields edit values`() {
        show()

        rule.onNodeWithTag(EditorTags.item(Section.TRIGGER, 0)).tap()
        typeTime(ItemFieldTags.TIME, "0830")
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()

        rule.onNodeWithTag(EditorTags.item(Section.TRIGGER, 1)).tap()
        rule.choose(ItemFieldTags.CHOICE, string(R.string.sun_sunrise))
        rule.onNodeWithTag(ItemFieldTags.NUMBER).performTextReplacement("15")
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()

        rule.onNodeWithTag(EditorTags.item(Section.TRIGGER, 6)).tap()
        rule.choose(ItemFieldTags.SOURCE, string(R.string.source_valve))
        rule.choose(ItemFieldTags.COMPARISON, string(R.string.comparison_above))
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()

        rule.onNodeWithTag(EditorTags.item(Section.TRIGGER, 7)).tap()
        rule.choose(ItemFieldTags.CHOICE, string(R.string.button_event_long_press))
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()

        rule.onNodeWithTag(EditorTags.item(Section.TRIGGER, 8)).tap()
        rule.choose(ItemFieldTags.TARGET_TYPE, string(R.string.target_light))
        rule.onNodeWithTag(ItemFieldTags.SWITCH).tap()
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()
        rule.waitForIdle()

        assertEquals(
            listOf<Pair<Int?, TriggerDto>>(
                0 to TimeTrigger("08:30"),
                1 to SunTrigger(SunEvent.SUNRISE, 15),
                6 to TemperatureTrigger(TemperatureSource.VALVE, address, Comparison.ABOVE, 20.0),
                7 to ButtonTrigger("button-1", ButtonEvents.LONG_PRESS),
                8 to LightStateTrigger(TargetType.LIGHT, "light-1", false),
            ),
            savedTriggers,
        )
    }

    @Test
    fun `condition fields edit values`() {
        show()

        rule.onNodeWithTag(EditorTags.item(Section.CONDITION, 0)).tap()
        typeTime(ItemFieldTags.TIME_TO, "2300")
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()

        rule.onNodeWithTag(EditorTags.item(Section.CONDITION, 2)).tap()
        rule.choose(ItemFieldTags.CHOICE, string(R.string.day_phase_daylight))
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()

        rule.onNodeWithTag(EditorTags.item(Section.CONDITION, 3)).tap()
        rule.onNodeWithTag(ItemFieldTags.NUMBER).performTextReplacement("50")
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()

        rule.onNodeWithTag(EditorTags.item(Section.CONDITION, 5)).tap()
        rule.onNodeWithTag(ItemFieldTags.SWITCH).tap()
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()

        rule.onNodeWithTag(EditorTags.item(Section.CONDITION, 6)).tap()
        rule.choose(ItemFieldTags.SOURCE, string(R.string.source_hue_sensor))
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()
        rule.waitForIdle()

        assertEquals(
            listOf<Pair<Int?, ConditionDto>>(
                0 to TimeWindowCondition("07:00", "23:00"),
                2 to DayPhaseCondition(DayPhase.DAYLIGHT),
                3 to LightLevelCondition("level-1", Comparison.BELOW, 50.0),
                5 to MotionStateCondition("motion-1", false),
                6 to TemperatureCondition(TemperatureSource.HUE_SENSOR, "temp-1", Comparison.BELOW, 19.0),
            ),
            savedConditions,
        )
    }

    @Test
    fun `action fields edit values`() {
        show()

        rule.onNodeWithTag(EditorTags.item(Section.ACTION, 0)).tap()
        rule.onNodeWithTag(ItemFieldTags.BRIGHTNESS).performTextReplacement("50")
        rule.onNodeWithTag(ItemFieldTags.MIREK).performTextReplacement("300")
        rule.choose(ItemFieldTags.EFFECT, string(R.string.effect_candle))
        rule.choose(ItemFieldTags.TARGET_TYPE, string(R.string.target_light))
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()

        rule.onNodeWithTag(EditorTags.item(Section.ACTION, 0)).tap()
        rule.onNodeWithTag(ItemFieldTags.SWITCH).tap()
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()

        rule.onNodeWithTag(EditorTags.item(Section.ACTION, 1)).tap()
        rule.onNodeWithTag(ItemFieldTags.BRIGHTNESS).performTextReplacement("40")
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()

        rule.onNodeWithTag(EditorTags.item(Section.ACTION, 3)).tap()
        rule.onNodeWithTag(ItemFieldTags.NUMBER).performTextReplacement("10")
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()

        rule.onNodeWithTag(EditorTags.item(Section.ACTION, 5)).tap()
        rule.onNodeWithTag(ItemFieldTags.SWITCH).tap()
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()
        rule.waitForIdle()

        assertEquals(
            listOf<Pair<Int?, ActionDto>>(
                0 to LightAction(TargetType.LIGHT, "light-1", LightCommandDto(on = true, brightness = 50.0, mirek = 300, effect = "candle")),
                0 to LightAction(TargetType.GROUP, "room-1", LightCommandDto(on = false, brightness = 80.0)),
                1 to SceneAction("scene-1", brightness = 40.0),
                3 to ValveBoostAction(address, 600),
                5 to MotionSensorAction("motion-1", true),
            ),
            savedActions,
        )
    }

    @Test
    fun `missing devices show hint`() {
        show(EditorState(RoutineDto(name = "x", triggers = listOf(MotionTrigger(""))), loaded = true), references = RoutineReferences(null, null))

        rule.onNodeWithTag(EditorTags.item(Section.TRIGGER, 0)).tap()

        rule.onNodeWithText(string(R.string.field_no_options)).assertExists()
    }

    @Test
    fun `ai card generates and reports errors`() {
        show(ai = AiState(error = GeminiError.RateLimited))

        rule.onNodeWithTag(EditorTags.AI_INPUT).performTextReplacement("Lights on at dusk")
        rule.onNodeWithTag(EditorTags.AI_RUN).tap()
        rule.onNodeWithTag(EditorTags.AI_ERROR).tap()

        assertEquals(listOf("generate Lights on at dusk", "dismissAi"), calls)
    }

    @Test
    fun `ai card hint and running state`() {
        show(aiConfigured = false)
        rule.onNodeWithTag(EditorTags.AI_HINT).assertExists()
    }

    @Test
    fun `issues are listed`() {
        val issues = listOf(RoutineIssue(RoutineIssueCode.NAME_BLANK, RoutinePart.ROUTINE), RoutineIssue(RoutineIssueCode.MISSING_REFERENCE, RoutinePart.ACTION, 0))
        show(EditorState(routine, loaded = true, issues = issues))

        rule.onNodeWithTag(EditorTags.ISSUES).assertExists()
        rule.onNodeWithText(
            string(R.string.issue_format, string(R.string.issue_part_routine), string(R.string.issue_name_blank)) + "\n" +
                string(R.string.issue_format, string(R.string.issue_part_action) + " 1", string(R.string.issue_missing_reference)),
        ).assertExists()
    }

    @Test
    fun `every issue code has its own label`() {
        assertEquals(RoutineIssueCode.entries.size, RoutineIssueCode.entries.map(::issueCodeLabel).toSet().size)
    }
}
