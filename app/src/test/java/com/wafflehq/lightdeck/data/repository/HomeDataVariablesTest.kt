package com.wafflehq.lightdeck.data.repository

import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.ServerHomeFixture
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HomeDataVariablesTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeHomeServerApi().apply { variableList = listOf(VariableDto("v1", "temp", 21.0)) }
    private val repository = ServerHomeFixture(api).data

    @Test
    fun `variables load only with a reachable server`() = runBlocking {
        repository.refreshVariables()
        assertTrue(repository.data.value.variables.isEmpty())
        assertFalse("variables" in api.calls)

        repository.refreshAll()
        assertEquals(api.variableList, repository.data.value.variables)

        api.failures["variables"] = ServerException(ServerException.NETWORK)
        repository.refreshVariables()
        assertTrue(repository.data.value.variables.isEmpty())
    }

    @Test
    fun `variables can be replaced and are cleared with the server`() {
        val replaced = listOf(VariableDto("v2", "night", 17.0))
        repository.setVariables(replaced)
        assertEquals(replaced, repository.data.value.variables)

        repository.clear()
        assertTrue(repository.data.value.variables.isEmpty())
    }
}
