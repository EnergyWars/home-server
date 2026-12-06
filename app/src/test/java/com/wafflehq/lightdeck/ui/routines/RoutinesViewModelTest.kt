package com.wafflehq.lightdeck.ui.routines

import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.testutil.ServerHomeFixture
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.homeserver.shared.model.ErrorCodes
import com.wafflehq.homeserver.shared.routine.RoutineRunDto
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.ServerTestData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class RoutinesViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeHomeServerApi()
    private val repository = ServerHomeFixture(api).data
    private val viewModel by lazy { RoutinesViewModel(api, repository) }

    @Test
    fun `refresh loads routines and home data once`() {
        assertNull(viewModel.routines.value)

        viewModel.refresh()
        viewModel.refresh()

        assertEquals(listOf(ServerTestData.routine), viewModel.routines.value)
        assertEquals(ServerTestData.snapshot, viewModel.data.value.snapshot)
        assertEquals(1, api.calls.count { it == "status" })
    }

    @Test
    fun `refresh tolerates missing bridge`() {
        api.failures["status"] = ServerException(ErrorCodes.BRIDGE_NOT_CONFIGURED)

        viewModel.refresh()

        assertEquals(listOf(ServerTestData.routine), viewModel.routines.value)
        assertNull(viewModel.error.value)
    }

    @Test
    fun `toggle run and delete`() {
        viewModel.refresh()

        viewModel.setEnabled(ServerTestData.routine, false)
        assertFalse(viewModel.routines.value!!.single().enabled)

        viewModel.runNow(ServerTestData.routine)
        assertEquals(UiText.Res(R.string.routines_started, "Hall light"), viewModel.message.value)
        api.runResult = RoutineRunDto("r1", started = false, reason = "cooldown")
        viewModel.runNow(ServerTestData.routine)
        assertEquals(UiText.Res(R.string.routines_not_started, "Hall light"), viewModel.message.value)
        viewModel.dismissMessage()
        assertNull(viewModel.message.value)

        viewModel.delete(ServerTestData.routine)
        assertTrue(viewModel.routines.value!!.isEmpty())
    }
}
