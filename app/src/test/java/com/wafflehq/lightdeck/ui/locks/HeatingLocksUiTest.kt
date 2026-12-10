package com.wafflehq.lightdeck.ui.locks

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
import com.wafflehq.homeserver.shared.heating.HeatingLockIssue
import com.wafflehq.homeserver.shared.model.LockOffMode
import com.wafflehq.homeserver.shared.routine.ConditionGroup
import com.wafflehq.homeserver.shared.routine.ContactCondition
import com.wafflehq.homeserver.shared.routine.LogicOperator
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.repository.HomeData
import com.wafflehq.lightdeck.data.trv.Thermostat
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.lightdeck.domain.trv.TrvDevice
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.ServerHomeFixture
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.homeserver.shared.routine.VariableSlots
import com.wafflehq.homeserver.shared.routine.Variables
import com.wafflehq.lightdeck.ui.components.VariableFieldTags
import androidx.compose.ui.test.assertTextContains
import kotlinx.coroutines.runBlocking
import com.wafflehq.lightdeck.testutil.choose
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.testutil.tap
import com.wafflehq.lightdeck.ui.components.Shell
import com.wafflehq.lightdeck.ui.routines.EditorTags
import com.wafflehq.lightdeck.ui.routines.ConditionTreeTags
import com.wafflehq.lightdeck.ui.routines.ItemFieldTags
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
class HeatingLocksUiTest {
    @get:Rule(order = 0)
    val main = MainDispatcherRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private val lock = ServerTestData.heatingLock
    private val api = FakeHomeServerApi().apply {
        sensorList = listOf(ServerTestData.contactSensor)
        lockList = listOf(lock)
        activeLockIds = setOf(lock.id)
    }
    private val fixture = ServerHomeFixture(api)
    private val thermostat = Thermostat(TrvDevice(ServerTestData.VALVE_ADDRESS, "Bedroom"), onServer = true, onPhone = false)

    private fun editor(id: String) =
        HeatingLockEditorViewModel(SavedStateHandle(mapOf(HeatingLockEditorViewModel.ARG_ID to id)), api, fixture.data, fixture.directory)

    @Test
    fun `list view model loads toggles and deletes`() {
        val viewModel = HeatingLocksViewModel(api, fixture.data, fixture.directory)

        viewModel.refresh()
        viewModel.refresh()
        assertEquals(setOf(lock.id), viewModel.uiState.value.activeIds)
        viewModel.setEnabled(lock, false)
        assertEquals(false, viewModel.uiState.value.locks?.single()?.enabled)
        viewModel.delete(lock)

        assertEquals(emptyList<Any>(), viewModel.uiState.value.locks)
    }

    @Test
    fun `new lock is prefilled with the window sensor and saved`() {
        val viewModel = editor(HeatingLockEditorViewModel.NEW_ID)
        assertTrue(viewModel.isNew)
        assertEquals(listOf(ContactCondition(ServerTestData.CONTACT_ADDRESS, true)), viewModel.editor.value.lock.conditions)

        viewModel.save()
        assertEquals(listOf(HeatingLockIssue.NAME_BLANK), viewModel.editor.value.issues)
        viewModel.setName("Window")
        viewModel.setAllThermostats(false)
        viewModel.save()
        assertEquals(listOf(HeatingLockIssue.MISSING_VALVE), viewModel.editor.value.issues)
        viewModel.toggleThermostat(ServerTestData.VALVE_ADDRESS, true)
        viewModel.update { it.copy(conditions = it.conditions + ContactCondition(ServerTestData.CONTACT_ADDRESS, false), requireAll = true) }
        viewModel.update { it.copy(conditions = it.conditions.take(1)) }
        viewModel.save()

        assertTrue(viewModel.editor.value.saved)
        val saved = api.savedLocks.single()
        assertEquals(listOf(ServerTestData.VALVE_ADDRESS), saved.valves)
        assertEquals(1, saved.conditions.size)
        assertTrue(saved.requireAll)
    }

    @Test
    fun `existing lock is loaded and updated`() {
        val viewModel = editor(lock.id)
        assertEquals(lock, viewModel.editor.value.lock)
        viewModel.toggleThermostat(ServerTestData.VALVE_ADDRESS, true)
        viewModel.toggleThermostat(ServerTestData.VALVE_ADDRESS, false)
        viewModel.save()

        assertTrue(api.calls.contains("updateHeatingLock(${lock.id})"))
    }

    @Test
    fun `missing lock shows an error`() {
        val viewModel = editor("gone")

        assertTrue(viewModel.error.value != null)
        assertEquals(false, viewModel.editor.value.loaded)
    }

    @Test
    fun `list content describes locks and reports actions`() {
        val calls = mutableListOf<String>()
        val actions = HeatingLocksActions(
            onOpen = { calls += "open $it" },
            onCreate = { calls += "create" },
            onToggle = { l, e -> calls += "toggle ${l.id} $e" },
            onDelete = { calls += "delete ${it.id}" },
        )
        val second = lock.copy(id = "lock-2", name = "Door", valves = listOf(ServerTestData.VALVE_ADDRESS))
        val state = HeatingLocksState(listOf(lock, second), setOf(lock.id))
        rule.setThemedContent {
            HeatingLocksContent(Shell(), state, HomeData(sensors = api.sensorList), listOf(thermostat), null, false, actions)
        }

        rule.onNodeWithTag(HeatingLocksTags.active(lock.id), useUnmergedTree = true).assertExists()
        rule.onNodeWithText(string(R.string.lock_thermostats_list, "Bedroom")).assertExists()
        rule.onNodeWithTag(HeatingLocksTags.toggle(lock.id)).tap()
        rule.onNodeWithTag(HeatingLocksTags.card(lock.id)).tap()
        rule.onNodeWithTag(HeatingLocksTags.delete(lock.id)).tap()
        rule.onNodeWithText("Delete").performClick()
        rule.onNodeWithTag(HeatingLocksTags.ADD).performClick()

        assertEquals(listOf("toggle lock-1 false", "open lock-1", "delete lock-1", "create"), calls)
    }

    @Test
    fun `editor content edits every option`() {
        var state by mutableStateOf(LockEditorState(lock, allThermostats = false, loaded = true, issues = listOf(HeatingLockIssue.MISSING_VALVE)))
        val calls = mutableListOf<String>()
        val actions = LockEditorActions(
            onSave = { calls += "save" },
            onName = { state = state.copy(lock = state.lock.copy(name = it)) },
            onChange = { state = state.copy(lock = it(state.lock)) },
            onThermostat = { address, on -> calls += "thermostat $address $on" },
        )
        val refs = RoutineReferences(null, null, api.sensorList)
        rule.setThemedContent { HeatingLockEditorContent(false, state, refs, listOf(thermostat), null, false, actions) }

        rule.onNodeWithText(string(R.string.lock_issue_missing_valve)).assertExists()
        rule.onNodeWithTag(LockEditorTags.NAME).performTextReplacement("Renamed")
        rule.onNodeWithTag(LockEditorTags.ENABLED).tap()
        rule.onNodeWithTag(LockEditorTags.thermostat(ServerTestData.VALVE_ADDRESS)).tap()
        rule.onNodeWithTag(LockEditorTags.DELAY).performTextReplacement("30")
        rule.onNodeWithTag(LockEditorTags.RELEASE_DELAY).performTextReplacement("60")
        rule.choose(LockEditorTags.OFF_MODE, string(R.string.lock_off_close))
        rule.onNodeWithTag(LockEditorTags.RESTORE).tap()
        rule.onNodeWithTag(LockEditorTags.CHILD_LOCK).tap()
        rule.onNodeWithTag(LockEditorTags.SENSOR_MISSING).tap()
        val scope = LockEditorTags.CONDITION_SCOPE
        rule.onNodeWithTag(ConditionTreeTags.add(scope)).tap()
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()
        rule.onNodeWithTag(ConditionTreeTags.row(scope, listOf(0))).tap()
        rule.onNodeWithTag(ItemFieldTags.SWITCH).tap()
        rule.onNodeWithTag(EditorTags.ITEM_SAVE).performClick()
        rule.choose(ConditionTreeTags.rootOperator(scope), string(R.string.logic_all))
        rule.onNodeWithTag(ConditionTreeTags.menu(scope, listOf(1))).tap()
        rule.onNodeWithTag(ConditionTreeTags.MENU_WRAP).tap()
        rule.onNodeWithTag(ConditionTreeTags.menu(scope, listOf(0))).tap()
        rule.onNodeWithTag(ConditionTreeTags.MENU_DELETE).tap()

        val edited = state.lock
        assertEquals("Renamed", edited.name)
        assertEquals(false, edited.enabled)
        assertEquals(30, edited.delaySeconds)
        assertEquals(60, edited.releaseDelaySeconds)
        assertEquals(LockOffMode.CLOSE, edited.offMode)
        assertEquals(false, edited.restore)
        assertTrue(edited.childLock && edited.lockWhenSensorMissing)
        assertEquals(listOf(ConditionGroup(LogicOperator.ANY, listOf(ContactCondition(ServerTestData.CONTACT_ADDRESS, true)))), edited.conditions)
        assertTrue(edited.requireAll)
        assertEquals(listOf("thermostat ${ServerTestData.VALVE_ADDRESS} true"), calls)
    }

    @Test
    fun `lock delays can use variables`() {
        api.variableList = listOf(VariableDto("v1", "wait", 90.0))
        runBlocking { fixture.data.refreshAll() }
        val viewModel = editor(lock.id)
        assertEquals(listOf("v1"), viewModel.references.value.variables.map { it.id })

        viewModel.bindVariable(VariableSlots.DELAY_SECONDS, "v1")
        assertEquals(90, viewModel.editor.value.lock.delaySeconds)
        assertEquals(mapOf(VariableSlots.DELAY_SECONDS to "v1"), viewModel.editor.value.lock.vars)
        viewModel.bindVariable(VariableSlots.DELAY_SECONDS, null)
        assertTrue(viewModel.editor.value.lock.vars.isEmpty())
    }

    @Test
    fun `editor content binds delays to variables`() {
        val variable = VariableDto("v1", "wait", 90.0)
        var state by mutableStateOf(LockEditorState(lock, loaded = true))
        val actions = LockEditorActions(
            onVariable = { slot, id -> state = state.copy(lock = Variables.bind(state.lock, slot, id, mapOf(variable.id to variable.value))) },
        )
        val refs = RoutineReferences(null, null, api.sensorList, listOf(variable))
        rule.setThemedContent { HeatingLockEditorContent(false, state, refs, listOf(thermostat), null, false, actions) }

        rule.onNodeWithTag(VariableFieldTags.picker(LockEditorTags.DELAY)).tap()
        rule.onNodeWithTag(VariableFieldTags.option(variable.id)).tap()
        rule.onNodeWithTag(VariableFieldTags.picker(LockEditorTags.RELEASE_DELAY)).tap()
        rule.onNodeWithTag(VariableFieldTags.option(variable.id)).tap()

        rule.onNodeWithTag(LockEditorTags.DELAY).assertTextContains(string(R.string.variable_bound, "wait", "90"))
        assertEquals(90, state.lock.delaySeconds)
        assertEquals(90, state.lock.releaseDelaySeconds)
    }

    @Test
    fun `every issue and off mode has a label`() {
        assertEquals(HeatingLockIssue.entries.size, HeatingLockIssue.entries.map(::lockIssueLabel).size)
        assertEquals(2, LockOffMode.entries.map(::offModeLabel).distinct().size)
    }
}
