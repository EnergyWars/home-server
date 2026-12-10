package com.wafflehq.lightdeck.ui.variables

import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.homeserver.shared.routine.ValveTargetAction
import com.wafflehq.homeserver.shared.routine.VariableSlots
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.ServerHomeFixture
import com.wafflehq.lightdeck.testutil.ServerTestData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class VariablesViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val address = ServerTestData.VALVE_ADDRESS
    private val temp = VariableDto("v1", "temp", 21.0)
    private val heating = ServerTestData.routine.copy(
        id = "r2", name = "Heating",
        actions = listOf(ValveTargetAction(address, 21.0, mapOf(VariableSlots.CELSIUS to temp.id))),
    )
    private val lock = ServerTestData.heatingLock.copy(delaySeconds = 21, vars = mapOf(VariableSlots.DELAY_SECONDS to temp.id))
    private val api = FakeHomeServerApi().apply {
        variableList = listOf(temp, VariableDto("v2", "idle", 5.0))
        routineList = listOf(ServerTestData.routine, heating)
        lockList = listOf(lock)
    }
    private val repository = ServerHomeFixture(api).data
    private val viewModel = VariablesViewModel(api, repository)

    @Test
    fun `variables load with the places that use them`() {
        viewModel.refresh()

        val state = viewModel.uiState.value
        assertEquals(api.variableList, state.variables)
        assertEquals(listOf("Heating", lock.name), state.usage["v1"])
        assertEquals(emptyList<String>(), state.usage["v2"])
        assertEquals(api.variableList, repository.data.value.variables)
    }

    @Test
    fun `variables are added changed and deleted`() {
        api.routineList = emptyList()
        api.lockList = emptyList()
        viewModel.refresh()

        viewModel.save(null, " night ", 17.0)
        val created = viewModel.uiState.value.variables.orEmpty().last()
        assertEquals("night", created.name)
        assertTrue(created.id.isNotBlank())

        viewModel.save(created.id, "night", 18.5)
        assertEquals(18.5, viewModel.uiState.value.variables.orEmpty().last().value, 0.0)

        viewModel.delete(created.id)
        assertEquals(listOf(temp.id, "v2"), viewModel.uiState.value.variables.orEmpty().map { it.id })
        assertEquals(3, api.savedVariables.size)
        assertEquals(viewModel.uiState.value.variables, repository.data.value.variables)
    }

    @Test
    fun `values that break a routine or a heating lock are refused`() {
        viewModel.refresh()

        viewModel.save(temp.id, temp.name, 45.0)
        assertEquals(UiText.Res(R.string.variables_conflict, "Heating"), viewModel.error.value)

        viewModel.save(temp.id, temp.name, 5000.0)
        assertEquals(UiText.Res(R.string.variables_conflict, "Heating, ${lock.name}"), viewModel.error.value)
        assertTrue(api.savedVariables.isEmpty())

        viewModel.save(temp.id, temp.name, 22.0)
        assertNull(viewModel.error.value)
        assertEquals(listOf(22.0, 5.0), api.savedVariables.single().map { it.value })
    }

    @Test
    fun `nothing is saved before the list is loaded`() {
        viewModel.save(null, "x", 1.0)
        viewModel.delete(temp.id)

        assertTrue(api.savedVariables.isEmpty())
    }

    @Test
    fun `server errors are shown`() {
        api.failures["variables"] = ServerException(ServerException.NETWORK)
        viewModel.refresh()

        assertNotNull(viewModel.error.value)
        assertNull(viewModel.uiState.value.variables)
    }
}
