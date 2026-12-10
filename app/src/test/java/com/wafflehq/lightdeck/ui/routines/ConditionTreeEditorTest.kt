package com.wafflehq.lightdeck.ui.routines

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.ConditionGroup
import com.wafflehq.homeserver.shared.routine.ContactCondition
import com.wafflehq.homeserver.shared.routine.DayPhase
import com.wafflehq.homeserver.shared.routine.DayPhaseCondition
import com.wafflehq.homeserver.shared.routine.LogicOperator
import com.wafflehq.homeserver.shared.routine.RoutineValidator
import com.wafflehq.homeserver.shared.routine.TimeWindowCondition
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lightdeck.testutil.choose
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.testutil.tap
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w320dp-h1200dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ConditionTreeEditorTest {
    @get:Rule
    val rule = createComposeRule()

    private val scope = "test"
    private val refs = RoutineReferences(ServerTestData.snapshot, listOf(ServerTestData.valve))
    private val dark = DayPhaseCondition(DayPhase.DARK)
    private val day = DayPhaseCondition(DayPhase.DAYLIGHT)
    private val window = ContactCondition("window", open = false)
    private val created = TimeWindowCondition("07:00", "22:00")

    private var root by mutableStateOf(ConditionGroup())

    private fun show(initial: ConditionGroup, operators: List<LogicOperator> = LogicOperator.entries) {
        root = initial
        rule.setThemedContent {
            Column {
                ConditionTreeEditor(
                    title = R.string.editor_conditions,
                    hint = R.string.editor_conditions_hint,
                    root = root,
                    rootOperators = operators,
                    refs = refs,
                    scope = scope,
                    onChange = { root = it },
                )
            }
        }
    }

    private fun bracket(operator: LogicOperator, vararg conditions: ConditionDto) = ConditionGroup(operator, conditions.toList())

    private fun menu(path: List<Int>, item: String) {
        rule.onNodeWithTag(ConditionTreeTags.menu(scope, path)).tap()
        rule.onNodeWithTag(item).tap()
        rule.waitForIdle()
    }

    @Test
    fun `empty tree shows hint and adds conditions and brackets`() {
        show(ConditionGroup())

        rule.onNodeWithText(string(R.string.editor_conditions_hint)).assertExists()
        rule.onNodeWithTag(ConditionTreeTags.add(scope)).tap()
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(ConditionTreeTags.addGroup(scope)).tap()
        rule.waitForIdle()

        assertEquals(bracket(LogicOperator.ALL, created, bracket(LogicOperator.ANY, created)), root)
        rule.onNodeWithTag(ConditionTreeTags.close(scope, listOf(1))).assertExists()
        rule.onNodeWithText(string(R.string.tree_drag_hint)).assertExists()
    }

    @Test
    fun `formula shows brackets and connectors`() {
        show(bracket(LogicOperator.ALL, bracket(LogicOperator.ANY, dark, day), window))

        rule.onNodeWithTag(ConditionTreeTags.formula(scope)).assertTextContains(string(R.string.connector_or), substring = true)
        rule.onNodeWithTag(ConditionTreeTags.formula(scope)).assertTextContains("(", substring = true)
        rule.onNodeWithText(string(R.string.tree_open)).assertExists()
        rule.onNodeWithText(string(R.string.tree_close)).assertExists()
        rule.onNodeWithTag(ConditionTreeTags.operator(scope, listOf(0))).assertTextContains(string(R.string.group_operator_any))
    }

    @Test
    fun `root and group operators can be chosen`() {
        show(bracket(LogicOperator.ALL, bracket(LogicOperator.ANY, dark, day), window))

        rule.choose(ConditionTreeTags.rootOperator(scope), string(R.string.logic_none))
        rule.onNodeWithTag(ConditionTreeTags.operator(scope, listOf(0))).tap()
        rule.onNodeWithTag(ConditionTreeTags.operatorOption(LogicOperator.ALL)).tap()
        rule.waitForIdle()

        assertEquals(bracket(LogicOperator.NONE, bracket(LogicOperator.ALL, dark, day), window), root)
        rule.onNodeWithText(string(R.string.tree_open_not)).assertDoesNotExist()
        rule.onNodeWithTag(ConditionTreeTags.operator(scope, listOf(0))).tap()
        rule.onNodeWithTag(ConditionTreeTags.operatorOption(LogicOperator.NONE)).tap()
        rule.waitForIdle()
        rule.onNodeWithText(string(R.string.tree_open_not)).assertExists()
    }

    @Test
    fun `root operator is hidden for a single condition`() {
        show(bracket(LogicOperator.ALL, dark))

        rule.onNodeWithTag(ConditionTreeTags.rootOperator(scope)).assertDoesNotExist()
    }

    @Test
    fun `nested conditions are edited by path`() {
        show(bracket(LogicOperator.ALL, bracket(LogicOperator.ANY, dark, day), window))

        rule.onNodeWithTag(ConditionTreeTags.row(scope, listOf(0, 1))).tap()
        rule.choose(EditorTags.ITEM_TYPE, string(R.string.condition_time_window))
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()
        rule.waitForIdle()

        assertEquals(bracket(LogicOperator.ALL, bracket(LogicOperator.ANY, dark, created), window), root)

        rule.onNodeWithTag(ConditionTreeTags.row(scope, listOf(1))).tap()
        rule.onNodeWithTag(EditorTags.ITEM_CANCEL).performClick()
        rule.waitForIdle()
        assertEquals(bracket(LogicOperator.ALL, bracket(LogicOperator.ANY, dark, created), window), root)
    }

    @Test
    fun `group menu adds wraps unwraps and deletes`() {
        show(bracket(LogicOperator.ALL, bracket(LogicOperator.ANY, dark), window))

        menu(listOf(0), ConditionTreeTags.MENU_ADD)
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()
        rule.waitForIdle()
        assertEquals(bracket(LogicOperator.ALL, bracket(LogicOperator.ANY, dark, created), window), root)

        menu(listOf(0), ConditionTreeTags.MENU_ADD_GROUP)
        assertEquals(bracket(LogicOperator.ALL, bracket(LogicOperator.ANY, dark, created, bracket(LogicOperator.ANY, created)), window), root)

        menu(listOf(1), ConditionTreeTags.MENU_WRAP)
        assertEquals(bracket(LogicOperator.ANY, window), (root.conditions[1]))

        menu(listOf(0, 2), ConditionTreeTags.MENU_UNWRAP)
        assertEquals(bracket(LogicOperator.ANY, dark, created, created), root.conditions[0])

        menu(listOf(0), ConditionTreeTags.MENU_DELETE)
        assertEquals(bracket(LogicOperator.ALL, bracket(LogicOperator.ANY, window)), root)

        menu(listOf(0, 0), ConditionTreeTags.MENU_DELETE)
        assertEquals(bracket(LogicOperator.ALL, bracket(LogicOperator.ANY)), root)
    }

    @Test
    fun `brackets cannot exceed the allowed depth`() {
        var deep: ConditionDto = dark
        repeat(RoutineValidator.MAX_GROUP_DEPTH) { deep = ConditionGroup(LogicOperator.ALL, listOf(deep)) }
        show(bracket(LogicOperator.ALL, deep))
        val innermost = List(RoutineValidator.MAX_GROUP_DEPTH + 1) { 0 }

        rule.onNodeWithTag(ConditionTreeTags.menu(scope, innermost)).tap()
        rule.onNodeWithTag(ConditionTreeTags.MENU_WRAP).assertIsNotEnabled()
    }

    @Test
    fun `dragging a condition before a closing bracket moves it inside`() {
        show(bracket(LogicOperator.ALL, bracket(LogicOperator.ANY, dark, day), window))
        val handle = rule.onNodeWithTag(ConditionTreeTags.handle(scope, listOf(1))).getBoundsInRoot()
        val close = rule.onNodeWithTag(ConditionTreeTags.close(scope, listOf(0))).getBoundsInRoot()
        val distance = close.top + (close.bottom - close.top) * 0.25f - (handle.top + handle.bottom) / 2

        rule.onNodeWithTag(ConditionTreeTags.handle(scope, listOf(1))).performTouchInput {
            down(center)
            advanceEventTime(1_000)
            moveBy(Offset(0f, distance.toPx()))
            up()
        }
        rule.waitForIdle()

        assertEquals(bracket(LogicOperator.ALL, bracket(LogicOperator.ANY, dark, day, window)), root)
    }

    @Test
    fun `dragging a bracket moves its whole content`() {
        show(bracket(LogicOperator.ALL, bracket(LogicOperator.ANY, dark, day), window))
        val handle = rule.onNodeWithTag(ConditionTreeTags.handle(scope, listOf(0)))

        handle.performTouchInput {
            down(center)
            advanceEventTime(1_000)
            moveBy(Offset(0f, 1f))
        }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        rule.onNodeWithTag(ConditionTreeTags.close(scope, listOf(0))).assertDoesNotExist()
        handle.performTouchInput {
            moveBy(Offset(0f, 600.dp.toPx()))
            up()
        }
        rule.waitForIdle()

        assertEquals(bracket(LogicOperator.ALL, window, bracket(LogicOperator.ANY, dark, day)), root)
    }

    @Test
    fun `releasing a bracket in place keeps the tree`() {
        val initial = bracket(LogicOperator.ALL, bracket(LogicOperator.ANY, dark, day), window)
        show(initial)

        rule.onNodeWithTag(ConditionTreeTags.handle(scope, listOf(0))).performTouchInput {
            down(center)
            advanceEventTime(1_000)
            up()
        }
        rule.waitForIdle()

        assertEquals(initial, root)
        rule.onNodeWithTag(ConditionTreeTags.close(scope, listOf(0))).assertExists()
    }
}
