package com.wafflehq.lightdeck.ui.routines

import com.wafflehq.homeserver.shared.routine.DayPhase
import com.wafflehq.homeserver.shared.routine.DayPhaseCondition
import com.wafflehq.homeserver.shared.routine.RoutineBranchDto
import androidx.lifecycle.SavedStateHandle
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.testutil.ServerHomeFixture
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RoutineAiGenerator
import com.wafflehq.homeserver.shared.routine.DelayAction
import com.wafflehq.homeserver.shared.routine.IntervalTrigger
import com.wafflehq.homeserver.shared.routine.MotionTrigger
import com.wafflehq.homeserver.shared.routine.RoutineIssueCode
import com.wafflehq.homeserver.shared.routine.RoutineValidator
import com.wafflehq.homeserver.shared.routine.TimeWindowCondition
import com.wafflehq.lightdeck.testutil.FakeGeminiGateway
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.homeserver.shared.routine.VariableSlots
import kotlinx.coroutines.runBlocking
import com.wafflehq.lib.gemini.GeminiError
import com.wafflehq.lib.gemini.GeminiResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class RoutineEditorViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeHomeServerApi()
    private val repository = ServerHomeFixture(api).data
    private val gateway = FakeGeminiGateway()

    private fun editor(id: String? = RoutineEditorViewModel.NEW_ID) = RoutineEditorViewModel(
        SavedStateHandle(id?.let { mapOf(RoutineEditorViewModel.ARG_ID to it) } ?: emptyMap()),
        api, repository, RoutineAiGenerator(gateway), gateway,
    )

    @Test
    fun `variants are edited independently`() {
        val viewModel = editor()

        viewModel.addBranch()
        viewModel.putBranchTrigger(1, null, MotionTrigger("motion-1"))
        viewModel.putBranchTrigger(1, 0, IntervalTrigger(5))
        viewModel.setConditions(1, listOf(DayPhaseCondition(DayPhase.DARK)))
        viewModel.putBranchTrigger(7, null, IntervalTrigger(1))
        viewModel.setConditions(7, listOf(DayPhaseCondition(DayPhase.DAYLIGHT)))

        val routine = viewModel.editor.value.routine
        assertEquals(listOf(RoutineBranchDto(listOf(IntervalTrigger(5)), listOf(DayPhaseCondition(DayPhase.DARK)))), routine.branches)
        assertTrue(routine.triggers.isEmpty())

        viewModel.removeBranchItem(1, Section.TRIGGER, 0)
        viewModel.setConditions(1, emptyList())
        viewModel.removeBranchItem(1, Section.ACTION, 0)
        assertEquals(listOf(RoutineBranchDto()), viewModel.editor.value.routine.branches)

        viewModel.removeBranch(1)
        assertTrue(viewModel.editor.value.routine.branches.isEmpty())
    }

    @Test
    fun `cooldown can use a variable and variables are refreshed`() {
        api.variableList = listOf(VariableDto("v1", "pause", 120.0))
        runBlocking { repository.refreshAll() }
        api.variableList = api.variableList + VariableDto("v2", "other", 1.0)
        val viewModel = editor()
        assertEquals(listOf("v1", "v2"), viewModel.references.value.variables.map { it.id })

        viewModel.bindVariable(VariableSlots.COOLDOWN_SECONDS, "v1")
        assertEquals(120, viewModel.editor.value.routine.cooldownSeconds)
        assertEquals(mapOf(VariableSlots.COOLDOWN_SECONDS to "v1"), viewModel.editor.value.routine.vars)

        viewModel.bindVariable(VariableSlots.COOLDOWN_SECONDS, null)
        assertTrue(viewModel.editor.value.routine.vars.isEmpty())
        assertEquals(120, viewModel.editor.value.routine.cooldownSeconds)
    }

    @Test
    fun `new routine starts empty and loads references`() {
        val viewModel = editor()

        assertTrue(viewModel.isNew)
        assertTrue(viewModel.editor.value.loaded)
        assertEquals("", viewModel.editor.value.routine.name)
        assertEquals(listOf("motion-1"), viewModel.references.value.motionSensors.map { it.id })
        assertTrue(viewModel.aiConfigured.value)
        assertTrue(editor(null).isNew)
    }

    @Test
    fun `existing routine is loaded and updated`() {
        val viewModel = editor("r1")

        assertFalse(viewModel.isNew)
        assertEquals(ServerTestData.routine, viewModel.editor.value.routine)

        viewModel.setName("Renamed ")
        viewModel.save()

        assertEquals("r1", api.savedRoutines.single().id)
        assertEquals("Renamed", api.savedRoutines.single().name)
        assertTrue(viewModel.editor.value.saved)
    }

    @Test
    fun `editing operations`() {
        val viewModel = editor()

        viewModel.setName("x".repeat(100))
        assertEquals(RoutineValidator.MAX_NAME_LENGTH, viewModel.editor.value.routine.name.length)
        viewModel.setEnabled(false)
        viewModel.setCooldown(-5)
        assertEquals(0, viewModel.editor.value.routine.cooldownSeconds)
        viewModel.setCooldown(1_000_000)
        assertEquals(RoutineValidator.MAX_COOLDOWN_SECONDS, viewModel.editor.value.routine.cooldownSeconds)

        viewModel.putTrigger(null, MotionTrigger("motion-1"))
        viewModel.putTrigger(0, IntervalTrigger(5))
        viewModel.putTrigger(7, IntervalTrigger(10))
        viewModel.setConditions(0, listOf(TimeWindowCondition("07:00", "08:00")))
        assertEquals(listOf(TimeWindowCondition("07:00", "08:00")), viewModel.editor.value.routine.conditions)
        viewModel.putAction(null, DelayAction(1))
        viewModel.putAction(null, DelayAction(2))
        viewModel.putAction(null, DelayAction(3))

        viewModel.move(0, 1)
        viewModel.move(2, 1)
        viewModel.move(5, -1)
        viewModel.remove(Section.TRIGGER, 1)
        viewModel.setConditions(0, emptyList())
        viewModel.remove(Section.ACTION, 2)

        val routine = viewModel.editor.value.routine
        assertFalse(routine.enabled)
        assertEquals(listOf(IntervalTrigger(5)), routine.triggers)
        assertTrue(routine.conditions.isEmpty())
        assertEquals(listOf(DelayAction(2), DelayAction(1)), routine.actions)
    }

    @Test
    fun `invalid routine is not saved and issues update while editing`() {
        val viewModel = editor()

        viewModel.save()

        assertEquals(UiText.Res(R.string.editor_invalid), viewModel.error.value)
        val codes = viewModel.editor.value.issues.map { it.code }
        assertTrue(codes.containsAll(listOf(RoutineIssueCode.NAME_BLANK, RoutineIssueCode.NO_TRIGGER, RoutineIssueCode.NO_ACTION)))

        viewModel.setName("Ok")
        assertFalse(viewModel.editor.value.issues.any { it.code == RoutineIssueCode.NAME_BLANK })
        assertTrue(api.savedRoutines.isEmpty())
    }

    @Test
    fun `valid new routine is created`() {
        val viewModel = editor()
        viewModel.setName("Night")
        viewModel.putTrigger(null, MotionTrigger("motion-1"))
        viewModel.putAction(null, DelayAction(1))

        viewModel.save()

        assertEquals("", api.savedRoutines.single().id)
        assertEquals("created", viewModel.editor.value.routine.id)
        assertTrue(viewModel.editor.value.saved)
    }

    @Test
    fun `ai generation fills routine`() {
        gateway.result = GeminiResult.Success(
            """{"routine":{"name":"AI","triggers":[{"type":"interval","minutes":5}],"actions":[{"type":"delay","seconds":1}]}}""",
        )
        val viewModel = editor()

        viewModel.generate("   ")
        assertTrue(gateway.requests.isEmpty())

        viewModel.generate("every five minutes")

        assertEquals("AI", viewModel.editor.value.routine.name)
        assertTrue(viewModel.editor.value.issues.isEmpty())
        assertEquals(AiState(), viewModel.ai.value)
    }

    @Test
    fun `ai failure is shown and dismissable`() {
        gateway.result = GeminiResult.Failure(GeminiError.RateLimited)
        val viewModel = editor()

        viewModel.generate("x")

        assertEquals(GeminiError.RateLimited, viewModel.ai.value.error)
        viewModel.dismissAiError()
        assertNull(viewModel.ai.value.error)
    }

    @Test
    fun `missing bridge does not block loading`() {
        api.failures["status"] = com.wafflehq.lightdeck.data.api.ServerException("bridge_not_configured")

        val viewModel = editor("r1")

        assertEquals(ServerTestData.routine, viewModel.editor.value.routine)
        assertNull(viewModel.error.value)
    }
}
