package com.wafflehq.homeserver.server.variables

import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.server.persistence.VariableRepository
import com.wafflehq.homeserver.server.testutil.migratedDatabase
import com.wafflehq.homeserver.shared.model.VariableDto
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class VariableRepositoryTest {
    private val settings = SettingsRepository(migratedDatabase())
    private val repository = VariableRepository(settings)

    @Test
    fun `variables are stored and loaded`() = runTest {
        assertEquals(emptyList(), repository.load())
        val variables = listOf(VariableDto("a", "temp", 21.5), VariableDto("b", "night", -2.0))
        repository.save(variables)
        assertEquals(variables, repository.load())
    }

    @Test
    fun `corrupt storage loads as empty list`() = runTest {
        settings.put("variables", "{broken")
        assertEquals(emptyList(), repository.load())
    }
}
