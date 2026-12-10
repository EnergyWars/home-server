package com.wafflehq.homeserver.shared

import com.wafflehq.homeserver.shared.heating.ConditionResult
import com.wafflehq.homeserver.shared.heating.HeatingLockEvaluator
import com.wafflehq.homeserver.shared.heating.HeatingLockIssue
import com.wafflehq.homeserver.shared.heating.HeatingLockValidator
import com.wafflehq.homeserver.shared.heating.HeatingRequest
import com.wafflehq.homeserver.shared.heating.HeatingRules
import com.wafflehq.homeserver.shared.model.Brightness
import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.model.HeatingLockStatusDto
import com.wafflehq.homeserver.shared.model.SensorReadingDto
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.shared.routine.BrightnessCondition
import com.wafflehq.homeserver.shared.routine.BrightnessTrigger
import com.wafflehq.homeserver.shared.routine.Comparison
import com.wafflehq.homeserver.shared.routine.ContactCondition
import com.wafflehq.homeserver.shared.routine.ContactTrigger
import com.wafflehq.homeserver.shared.routine.DelayAction
import com.wafflehq.homeserver.shared.routine.HumidityCondition
import com.wafflehq.homeserver.shared.routine.HumidityTrigger
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.routine.RoutineIssueCode
import com.wafflehq.homeserver.shared.routine.RoutineValidator
import com.wafflehq.homeserver.shared.util.ApiJson
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HeatingTest {

    private fun <T> run(block: suspend () -> T): T {
        var outcome: Result<T>? = null
        block.startCoroutine(Continuation(EmptyCoroutineContext) { outcome = it })
        return outcome!!.getOrThrow()
    }

    private val window = ContactCondition("a", true)
    private val humid = HumidityCondition("b", Comparison.ABOVE, 70)

    private fun triggered(lock: HeatingLockDto, vararg results: ConditionResult): Boolean = run {
        var index = 0
        HeatingLockEvaluator.isTriggered(lock) { results[index++] }
    }

    @Test
    fun `any or all conditions trigger a lock`() {
        val any = HeatingLockDto(name = "x", conditions = listOf(window, humid))
        assertTrue(triggered(any, ConditionResult.NOT_MET, ConditionResult.MET))
        assertFalse(triggered(any.copy(requireAll = true), ConditionResult.NOT_MET, ConditionResult.MET))
        assertTrue(triggered(any.copy(requireAll = true), ConditionResult.MET, ConditionResult.MET))
        assertFalse(triggered(any.copy(conditions = emptyList())))
    }

    @Test
    fun `unknown conditions follow the missing sensor setting`() {
        val lock = HeatingLockDto(name = "x", conditions = listOf(window))
        assertFalse(triggered(lock, ConditionResult.UNKNOWN))
        assertTrue(triggered(lock.copy(lockWhenSensorMissing = true), ConditionResult.UNKNOWN))
    }

    @Test
    fun `only requests that heat are considered heating`() {
        assertFalse(HeatingRequest.Target(4.0).heats)
        assertTrue(HeatingRequest.Target(4.5).heats)
        assertFalse(HeatingRequest.Stage(0).heats)
        assertTrue(HeatingRequest.Stage(1).heats)
        assertFalse(HeatingRequest.MinOpening(0).heats)
        assertTrue(HeatingRequest.MinOpening(30).heats)
        assertFalse(HeatingRequest.Position(0).heats)
        assertTrue(HeatingRequest.Position(1).heats)
        assertTrue(HeatingRequest.Boost.heats)
        assertTrue(HeatingRequest.ResumeThermostat.heats)
        assertTrue(HeatingRequest.Calibrate.heats)
    }

    @Test
    fun `valve states are classified as heating or off`() {
        assertTrue(HeatingRules.isHeating(ValveStatusDto(targetCelsius = 21.0)))
        assertFalse(HeatingRules.isHeating(ValveStatusDto(targetCelsius = 4.0)))
        assertTrue(HeatingRules.isHeating(ValveStatusDto(targetCelsius = 4.0, minValvePercent = 25)))
        assertTrue(HeatingRules.isHeating(ValveStatusDto(thermostatEnabled = false, valvePercent = 10)))
        assertFalse(HeatingRules.isHeating(ValveStatusDto(thermostatEnabled = false, valvePercent = 0)))
        assertTrue(HeatingRules.isHeating(ValveStatusDto(targetCelsius = 4.0, boostActive = true)))
    }

    @Test
    fun `locks apply to all or selected valves`() {
        val all = HeatingLockDto(id = "1", name = "all")
        val one = HeatingLockDto(id = "2", name = "one", valves = listOf("AA:BB"))
        val status = HeatingLockStatusDto(listOf(all, one))
        assertEquals(listOf("all", "one"), status.locksFor("aa:bb").map { it.name })
        assertEquals(listOf("all"), status.locksFor("CC:DD").map { it.name })
    }

    @Test
    fun `lock definitions are validated and serialized`() {
        val valid = HeatingLockDto(name = "Window", conditions = listOf(window, humid, BrightnessCondition("c", Brightness.DARK)))
        assertEquals(emptyList(), HeatingLockValidator.validate(valid))
        val decoded = ApiJson.decodeFromString(HeatingLockDto.serializer(), ApiJson.encodeToString(HeatingLockDto.serializer(), valid))
        assertEquals(valid, decoded)
        val invalid = HeatingLockDto(
            name = " ",
            valves = listOf(""),
            delaySeconds = -1,
        )
        assertEquals(
            listOf(
                HeatingLockIssue.NAME_BLANK,
                HeatingLockIssue.NO_CONDITION,
                HeatingLockIssue.MISSING_VALVE,
                HeatingLockIssue.DELAY_OUT_OF_RANGE,
            ),
            HeatingLockValidator.validate(invalid),
        )
        val broken = HeatingLockDto(name = "x".repeat(81), conditions = List(17) { ContactCondition("", true) })
        assertEquals(
            listOf(HeatingLockIssue.NAME_TOO_LONG, HeatingLockIssue.TOO_MANY_ENTRIES, HeatingLockIssue.INVALID_CONDITION),
            HeatingLockValidator.validate(broken),
        )
    }

    @Test
    fun `sensor routine parts are validated`() {
        val routine = RoutineDto(
            name = "x",
            triggers = listOf(
                ContactTrigger("", true),
                ContactTrigger("a", true, 2000),
                HumidityTrigger("a", Comparison.ABOVE, 101),
                BrightnessTrigger("", Brightness.DARK),
            ),
            conditions = listOf(HumidityCondition("a", Comparison.BELOW, -1), BrightnessCondition("", Brightness.DARK)),
            actions = listOf(DelayAction(1)),
        )
        assertEquals(
            listOf(
                RoutineIssueCode.MISSING_REFERENCE,
                RoutineIssueCode.MINUTES_OUT_OF_RANGE,
                RoutineIssueCode.VALUE_OUT_OF_RANGE,
                RoutineIssueCode.MISSING_REFERENCE,
                RoutineIssueCode.VALUE_OUT_OF_RANGE,
                RoutineIssueCode.MISSING_REFERENCE,
            ),
            RoutineValidator.validate(routine).map { it.code },
        )
    }

    @Test
    fun `newer readings keep values they do not carry`() {
        val first = SensorReadingDto(contactOpen = true, batteryPercent = 80, temperature = 20.0)
        val merged = first.mergedWith(SensorReadingDto(contactOpen = false, humidity = 40))
        assertEquals(SensorReadingDto(contactOpen = false, batteryPercent = 80, temperature = 20.0, humidity = 40), merged)
    }
}
