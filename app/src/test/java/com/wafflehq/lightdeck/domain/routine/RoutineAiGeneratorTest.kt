package com.wafflehq.lightdeck.domain.routine

import com.wafflehq.homeserver.shared.routine.MotionTrigger
import com.wafflehq.lightdeck.testutil.FakeGeminiGateway
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lib.gemini.GeminiError
import com.wafflehq.lib.gemini.GeminiResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineAiGeneratorTest {
    private val gateway = FakeGeminiGateway()
    private val generator = RoutineAiGenerator(gateway)
    private val routineJson =
        """{"id":"x","name":"Hall","lastRunAt":"t","lastResult":"ok","triggers":[{"type":"motion","sensorId":"motion-1"}],""" +
            """"actions":[{"type":"delay","seconds":5}]}"""

    @Test
    fun `parses wrapped routine and resets server fields`() = runTest {
        gateway.result = GeminiResult.Success("""{"routine":$routineJson}""")

        val result = generator.generate("  light on motion  ", ServerTestData.snapshot, listOf(ServerTestData.valve))

        val routine = (result as GeminiResult.Success).value
        assertEquals("", routine.id)
        assertEquals("Hall", routine.name)
        assertEquals(null, routine.lastRunAt)
        assertEquals(null, routine.lastResult)
        assertEquals(listOf(MotionTrigger("motion-1")), routine.triggers)
        val request = gateway.requests.single()
        assertEquals(RoutineAiGenerator.SYSTEM_PROMPT, request.systemPrompt)
        assertTrue(request.systemPrompt.contains("\"type\":\"group\",\"operator\":\"ALL|ANY|NONE\""))
        assertTrue(request.userText.endsWith("Request: light on motion"))
        listOf("light-1", "room-1", "(room)", "scene-1", "lightLevelId", "temp-1", "button-1", "Dimmer 1", ServerTestData.VALVE_ADDRESS).forEach {
            assertTrue(it, request.userText.contains(it))
        }
    }

    @Test
    fun `parses bare routine object in code fence`() {
        val result = generator.parse("```json\n$routineJson\n```")

        assertEquals("Hall", (result as GeminiResult.Success).value.name)
    }

    @Test
    fun `invalid responses fail`() {
        assertEquals(GeminiResult.Failure(GeminiError.InvalidResponse), generator.parse("no json"))
        assertEquals(GeminiResult.Failure(GeminiError.InvalidResponse), generator.parse("""{"routine":{"triggers":[]}}"""))
        assertEquals(
            GeminiResult.Failure(GeminiError.InvalidResponse),
            generator.parse("""{"name":"x","triggers":[{"type":"unknown"}]}"""),
        )
    }

    @Test
    fun `gateway failures pass through and missing data is tolerated`() = runTest {
        gateway.result = GeminiResult.Failure(GeminiError.NoApiKey)

        assertEquals(GeminiResult.Failure(GeminiError.NoApiKey), generator.generate("x".repeat(2_000), null, null))
        val text = gateway.requests.single().userText
        assertTrue(text.endsWith("x".repeat(RoutineAiGenerator.MAX_DESCRIPTION_LENGTH)))
        assertTrue(!text.contains("x".repeat(RoutineAiGenerator.MAX_DESCRIPTION_LENGTH + 1)))
    }
}
