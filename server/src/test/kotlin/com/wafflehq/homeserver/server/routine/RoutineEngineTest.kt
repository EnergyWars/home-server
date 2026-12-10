package com.wafflehq.homeserver.server.routine

import com.wafflehq.homeserver.shared.routine.RoutineBranchDto
import com.wafflehq.homeserver.shared.routine.ValveStageAction
import com.wafflehq.homeserver.server.events.EventBus
import com.wafflehq.homeserver.server.events.HomeEvent
import com.wafflehq.homeserver.server.hue.HueApiFactory
import com.wafflehq.homeserver.core.hue.HueDiscoveryClient
import com.wafflehq.homeserver.core.hue.HueHttpClientFactory
import com.wafflehq.homeserver.core.hue.HuePairingClient
import com.wafflehq.homeserver.server.hue.HueService
import com.wafflehq.homeserver.server.persistence.RoutineRepository
import com.wafflehq.homeserver.server.persistence.SensorRepository
import com.wafflehq.homeserver.server.sensor.SensorService
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.server.persistence.StoredBridge
import com.wafflehq.homeserver.server.persistence.StoredValve
import com.wafflehq.homeserver.server.persistence.ValveRepository
import com.wafflehq.homeserver.core.testutil.FakeBleRadio
import com.wafflehq.homeserver.core.testutil.FakeHueApi
import com.wafflehq.homeserver.server.testutil.MutableTime
import com.wafflehq.homeserver.server.TimeSource
import com.wafflehq.homeserver.server.testutil.VirtualTime
import com.wafflehq.homeserver.server.testutil.migratedDatabase
import com.wafflehq.homeserver.core.valve.ShellyValveClient
import com.wafflehq.homeserver.core.valve.ValveClientTiming
import com.wafflehq.homeserver.server.valve.ValveService
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.LightDto
import com.wafflehq.homeserver.shared.model.GroupDto
import com.wafflehq.homeserver.shared.model.GroupKind
import com.wafflehq.homeserver.shared.model.MotionSensorDto
import com.wafflehq.homeserver.shared.model.ServerSettingsDto
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.shared.model.Brightness
import com.wafflehq.homeserver.shared.model.SensorDto
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.homeserver.shared.model.SensorReadingDto
import com.wafflehq.homeserver.shared.heating.ConditionResult
import com.wafflehq.homeserver.shared.routine.BrightnessCondition
import com.wafflehq.homeserver.shared.routine.BrightnessTrigger
import com.wafflehq.homeserver.shared.routine.ContactCondition
import com.wafflehq.homeserver.shared.routine.ContactTrigger
import com.wafflehq.homeserver.shared.routine.HumidityCondition
import com.wafflehq.homeserver.shared.routine.HumidityTrigger
import com.wafflehq.homeserver.shared.routine.ActionDto
import com.wafflehq.homeserver.shared.routine.ButtonTrigger
import com.wafflehq.homeserver.shared.routine.Comparison
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.ConditionGroup
import com.wafflehq.homeserver.shared.routine.LogicOperator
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
import com.wafflehq.homeserver.shared.routine.ValveLockAction
import com.wafflehq.homeserver.shared.routine.ValvePositionAction
import com.wafflehq.homeserver.shared.routine.ValveThermostatAction
import com.wafflehq.homeserver.shared.routine.ValveTargetAction
import com.wafflehq.homeserver.shared.routine.Weekday
import com.wafflehq.homeserver.shared.routine.WeekdayCondition
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecordingExecutor : ActionExecutor {
    val executed = mutableListOf<ActionDto>()
    var failOn: Class<*>? = null

    override suspend fun execute(action: ActionDto) {
        if (failOn?.isInstance(action) == true) error("device offline")
        executed += action
    }
}

class FakeState(var snapshot: HomeSnapshotDto = HomeSnapshotDto(), val valves: MutableMap<String, ValveStatusDto> = mutableMapOf()) : HomeStateView {
    override suspend fun snapshot(): HomeSnapshotDto = snapshot

    override fun valveStatus(address: String): ValveStatusDto? = valves[address]

    val sensors = mutableMapOf<String, SensorDto>()

    override fun sensor(address: String): SensorDto? = sensors[address]
}

private val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")
private val ORIGIN: Instant = ZonedDateTime.of(2026, 12, 7, 6, 59, 30, 0, BERLIN).toInstant()

@OptIn(ExperimentalCoroutinesApi::class)
class RoutineEngineTest {
    private val db = migratedDatabase()
    private val settings = SettingsRepository(db)
    private val bus = EventBus()
    private val executor = RecordingExecutor()
    private val state = FakeState()
    private val on = LightAction(TargetType.GROUP, "g1", LightCommandDto(on = true))
    private val off = LightAction(TargetType.GROUP, "g1", LightCommandDto(on = false))

    private inner class Harness(scope: TestScope) {
        val time = VirtualTime(scope, ORIGIN, BERLIN)
        val repository = RoutineRepository(db, time)
        val sun = SunSchedule(settings)
        val engine = RoutineEngine(repository, executor, ConditionEvaluator(state, sun, time), sun, bus, time)
        val finished = mutableListOf<HomeEvent.RoutineFinished>()

        suspend fun add(
            triggers: List<TriggerDto>,
            actions: List<ActionDto> = listOf(on),
            conditions: List<ConditionDto> = emptyList(),
            cooldown: Int = 0,
            enabled: Boolean = true,
        ): RoutineDto = repository.create(
            RoutineDto(name = "r", enabled = enabled, triggers = triggers, conditions = conditions, actions = actions, cooldownSeconds = cooldown),
        ).also { engine.reload() }
    }

    private fun TestScope.harness(): Harness {
        val h = Harness(this)
        backgroundScope.launch { bus.events.collect { if (it is HomeEvent.RoutineFinished) h.finished += it } }
        return h
    }

    private fun at(hour: Int, minute: Int, day: Int = 7) = ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, BERLIN)

    @Test
    fun `each variant is gated by its own conditions`() = runTest {
        val h = harness()
        h.engine.start(backgroundScope)
        runCurrent()
        state.snapshot = HomeSnapshotDto(lights = listOf(LightDto("l1", null, "Lampe", on = false)))
        h.repository.create(
            RoutineDto(
                name = "variants",
                triggers = listOf(TimeTrigger("07:00")),
                conditions = listOf(LightStateCondition(TargetType.LIGHT, "l1", true)),
                branches = listOf(
                    RoutineBranchDto(
                        listOf(ContactTrigger("c1", true)),
                        listOf(LightStateCondition(TargetType.LIGHT, "l1", false)),
                    ),
                ),
                actions = listOf(on),
            ),
        )
        h.engine.reload()

        h.engine.tick(at(7, 0))
        runCurrent()
        assertTrue(executor.executed.isEmpty())

        bus.publish(HomeEvent.ContactChanged("c1", "Fenster", true, ORIGIN))
        runCurrent()
        assertEquals(1, executor.executed.size)

        state.snapshot = HomeSnapshotDto(lights = listOf(LightDto("l1", null, "Lampe", on = true)))
        bus.publish(HomeEvent.ContactChanged("c1", "Fenster", true, ORIGIN))
        runCurrent()
        assertEquals(1, executor.executed.size)
        h.engine.tick(at(7, 0, day = 8))
        runCurrent()
        assertEquals(2, executor.executed.size)
    }

    @Test
    fun `a delayed variant keeps its conditions and a blocked trigger does not cancel a run`() = runTest {
        val h = harness()
        h.engine.start(backgroundScope)
        runCurrent()
        state.snapshot = HomeSnapshotDto(lights = listOf(LightDto("l1", null, "Lampe", on = false)))
        h.repository.create(
            RoutineDto(
                name = "variants",
                triggers = listOf(MotionTrigger("m1")),
                branches = listOf(
                    RoutineBranchDto(
                        listOf(ContactTrigger("c1", true, 1)),
                        listOf(LightStateCondition(TargetType.LIGHT, "l1", true)),
                    ),
                ),
                actions = listOf(on, DelayAction(120), off),
            ),
        )
        h.engine.reload()

        bus.publish(HomeEvent.MotionChanged("m1", "Flur", true, ORIGIN))
        runCurrent()
        bus.publish(HomeEvent.ContactChanged("c1", "Fenster", true, ORIGIN))
        runCurrent()
        advanceTimeBy(121_000)
        runCurrent()

        assertEquals(listOf<ActionDto>(on, off), executor.executed)
    }

    @Test
    fun `contact humidity and brightness triggers run routines`() = runTest {
        val h = harness()
        h.engine.start(backgroundScope)
        runCurrent()
        h.add(listOf(ContactTrigger("c1", true)))
        h.add(listOf(ContactTrigger("c1", true, 5)), actions = listOf(off))
        h.add(listOf(HumidityTrigger("h1", Comparison.ABOVE, 70)))
        h.add(listOf(BrightnessTrigger("h1", Brightness.DARK)))
        bus.publish(HomeEvent.ContactChanged("C1", "Window", true, ORIGIN))
        runCurrent()
        assertEquals(listOf<ActionDto>(on), executor.executed)
        advanceTimeBy(4 * 60_000L)
        bus.publish(HomeEvent.ContactChanged("c1", "Window", false, ORIGIN))
        runCurrent()
        advanceTimeBy(5 * 60_000L)
        assertEquals(1, executor.executed.size)
        bus.publish(HomeEvent.ContactChanged("c1", "Window", true, ORIGIN))
        runCurrent()
        advanceTimeBy(5 * 60_000L + 1)
        assertEquals(listOf<ActionDto>(on, on, off), executor.executed)
        bus.publish(HomeEvent.HumidityChanged("h1", "Bath", 75, ORIGIN))
        bus.publish(HomeEvent.HumidityChanged("h1", "Bath", 80, ORIGIN))
        bus.publish(HomeEvent.BrightnessChanged("h1", "Bath", Brightness.DARK, ORIGIN))
        bus.publish(HomeEvent.BrightnessChanged("h1", "Bath", Brightness.BRIGHT, ORIGIN))
        runCurrent()
        assertEquals(5, executor.executed.size)
    }

    @Test
    fun `sensor conditions use sensor readings and report unknown values`() = runTest {
        val evaluator = ConditionEvaluator(state, SunSchedule(settings), MutableTime(ORIGIN))
        state.sensors["s"] = SensorDto(
            "s", "S", SensorKind.CLIMATE,
            SensorReadingDto(
                contactOpen = true, motion = true, brightness = Brightness.DARK, temperature = 19.0, humidity = 65, lux = 12.0,
            ),
            stale = false,
        )
        val met = listOf(
            ContactCondition("s", true),
            HumidityCondition("s", Comparison.ABOVE, 60),
            BrightnessCondition("s", Brightness.DARK),
            TemperatureCondition(TemperatureSource.BLE_SENSOR, "s", Comparison.BELOW, 20.0),
            MotionStateCondition("s", true),
            LightLevelCondition("s", Comparison.BELOW, 20.0),
        )
        assertTrue(evaluator.allMet(met))
        assertEquals(ConditionResult.NOT_MET, evaluator.result(ContactCondition("s", false)))
        assertEquals(ConditionResult.UNKNOWN, evaluator.result(ContactCondition("other", true)))
        state.sensors["s"] = state.sensors.getValue("s").copy(stale = true)
        assertEquals(ConditionResult.UNKNOWN, evaluator.result(ContactCondition("s", true)))
        assertEquals(ConditionResult.UNKNOWN, evaluator.result(ContactCondition("s", false)))
    }

    @Test
    fun `condition groups combine sensor readings with and or not`() = runTest {
        val evaluator = ConditionEvaluator(state, SunSchedule(settings), MutableTime(ORIGIN))
        state.sensors["s"] = SensorDto("s", "S", SensorKind.CLIMATE, SensorReadingDto(contactOpen = false, humidity = 65), stale = false)
        val open = ContactCondition("s", true)
        val humid = HumidityCondition("s", Comparison.ABOVE, 60)
        val missing = ContactCondition("other", true)
        assertEquals(ConditionResult.MET, evaluator.result(ConditionGroup(LogicOperator.ANY, listOf(open, humid))))
        assertEquals(ConditionResult.NOT_MET, evaluator.result(ConditionGroup(LogicOperator.ALL, listOf(open, humid))))
        assertEquals(ConditionResult.MET, evaluator.result(ConditionGroup(LogicOperator.NONE, listOf(open))))
        assertEquals(ConditionResult.UNKNOWN, evaluator.result(ConditionGroup(LogicOperator.ANY, listOf(open, missing))))
        val humidAndNotOpen = ConditionGroup(LogicOperator.ALL, listOf(humid, ConditionGroup(LogicOperator.NONE, listOf(open, missing))))
        assertEquals(ConditionResult.UNKNOWN, evaluator.result(humidAndNotOpen))
        assertTrue(evaluator.isMet(humidAndNotOpen.copy(conditions = listOf(humid, ConditionGroup(LogicOperator.NONE, listOf(open))))))
    }

    @Test
    fun `routine with an or group runs when one alternative holds`() = runTest {
        val h = harness()
        h.engine.start(backgroundScope)
        runCurrent()
        state.sensors["s"] = SensorDto("s", "S", SensorKind.CLIMATE, SensorReadingDto(contactOpen = false, humidity = 50), stale = false)
        val either = ConditionGroup(LogicOperator.ANY, listOf(ContactCondition("s", true), HumidityCondition("s", Comparison.ABOVE, 60)))
        h.add(listOf(MotionTrigger("m1")), conditions = listOf(either))
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", true, ORIGIN))
        runCurrent()
        assertTrue(executor.executed.isEmpty())
        state.sensors["s"] = state.sensors.getValue("s").copy(reading = SensorReadingDto(contactOpen = true, humidity = 50))
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", true, ORIGIN))
        runCurrent()
        assertEquals(listOf<ActionDto>(on), executor.executed)
    }

    @Test
    fun `motion trigger runs actions and records result`() = runTest {
        val h = harness()
        h.engine.start(backgroundScope)
        runCurrent()
        val routine = h.add(listOf(MotionTrigger("m1")))
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", true, ORIGIN))
        runCurrent()
        assertEquals(listOf<ActionDto>(on), executor.executed)
        assertEquals("ok", h.repository.find(routine.id)?.lastResult)
        assertTrue(h.finished.single().success)
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", false, ORIGIN))
        bus.publish(HomeEvent.MotionChanged("m2", "Bad", true, ORIGIN))
        runCurrent()
        assertEquals(1, executor.executed.size)
    }

    @Test
    fun `disabled routines are ignored`() = runTest {
        val h = harness()
        h.engine.start(backgroundScope)
        runCurrent()
        h.add(listOf(MotionTrigger("m1")), enabled = false)
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", true, ORIGIN))
        runCurrent()
        assertEquals(emptyList(), executor.executed)
        assertEquals(emptyList(), h.engine.activeRoutines())
    }

    @Test
    fun `no motion timer is restarted by motion`() = runTest {
        val h = harness()
        h.engine.start(backgroundScope)
        runCurrent()
        h.add(listOf(NoMotionTrigger("m1", 5)), actions = listOf(off))
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", false, ORIGIN))
        runCurrent()
        advanceTimeBy(4 * 60_000L)
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", true, ORIGIN))
        runCurrent()
        advanceTimeBy(2 * 60_000L)
        assertEquals(emptyList(), executor.executed)
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", false, ORIGIN))
        runCurrent()
        advanceTimeBy(5 * 60_000L + 1)
        assertEquals(listOf<ActionDto>(off), executor.executed)
    }

    @Test
    fun `threshold triggers fire only when crossing`() = runTest {
        val h = harness()
        h.engine.start(backgroundScope)
        runCurrent()
        h.add(listOf(LightLevelTrigger("ll", Comparison.BELOW, 10.0), TemperatureTrigger(TemperatureSource.VALVE, "AA", Comparison.ABOVE, 22.0)))
        bus.publish(HomeEvent.LightLevelChanged("ll", "x", 5.0, ORIGIN))
        runCurrent()
        bus.publish(HomeEvent.LightLevelChanged("ll", "x", 4.0, ORIGIN))
        runCurrent()
        assertEquals(1, executor.executed.size)
        bus.publish(HomeEvent.LightLevelChanged("ll", "x", 50.0, ORIGIN))
        bus.publish(HomeEvent.LightLevelChanged("other", "x", 1.0, ORIGIN))
        runCurrent()
        bus.publish(HomeEvent.LightLevelChanged("ll", "x", 2.0, ORIGIN))
        runCurrent()
        assertEquals(2, executor.executed.size)
        bus.publish(HomeEvent.TemperatureChanged(TemperatureSource.VALVE, "aa", "Bad", 23.0, ORIGIN))
        bus.publish(HomeEvent.TemperatureChanged(TemperatureSource.HUE_SENSOR, "AA", "Bad", 30.0, ORIGIN))
        runCurrent()
        assertEquals(3, executor.executed.size)
    }

    @Test
    fun `button and light state triggers`() = runTest {
        val h = harness()
        h.engine.start(backgroundScope)
        runCurrent()
        h.add(listOf(ButtonTrigger("b1", "long_press"), LightStateTrigger(TargetType.LIGHT, "l1", false)))
        bus.publish(HomeEvent.ButtonPressed("b1", "Dimmer", "short_release", ORIGIN))
        bus.publish(HomeEvent.LightStateChanged(TargetType.LIGHT, "l1", "Lampe", true, ORIGIN))
        bus.publish(HomeEvent.LightStateChanged(TargetType.GROUP, "l1", "Lampe", false, ORIGIN))
        runCurrent()
        assertEquals(0, executor.executed.size)
        bus.publish(HomeEvent.ButtonPressed("b1", "Dimmer", "long_press", ORIGIN))
        runCurrent()
        bus.publish(HomeEvent.LightStateChanged(TargetType.LIGHT, "l1", "Lampe", false, ORIGIN))
        runCurrent()
        assertEquals(2, executor.executed.size)
    }

    @Test
    fun `conditions gate execution`() = runTest {
        val h = harness()
        h.engine.start(backgroundScope)
        runCurrent()
        state.snapshot = HomeSnapshotDto(
            lights = listOf(LightDto("l1", null, "Lampe", on = false)),
            motionSensors = listOf(MotionSensorDto("m1", null, "Flur", true, motion = true, lightLevelId = "ll", lightLevelLux = 3.0)),
        )
        h.add(
            listOf(MotionTrigger("m1")),
            conditions = listOf(
                LightLevelCondition("ll", Comparison.BELOW, 10.0),
                LightStateCondition(TargetType.LIGHT, "l1", false),
                TimeWindowCondition("06:00", "08:00"),
            ),
        )
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", true, ORIGIN))
        runCurrent()
        assertEquals(1, executor.executed.size)
        state.snapshot = state.snapshot.copy(lights = listOf(LightDto("l1", null, "Lampe", on = true)))
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", true, ORIGIN))
        runCurrent()
        assertEquals(1, executor.executed.size)
    }

    @Test
    fun `cooldown suppresses repeated runs but run now ignores it`() = runTest {
        val h = harness()
        h.engine.start(backgroundScope)
        runCurrent()
        val routine = h.add(listOf(MotionTrigger("m1")), cooldown = 60, conditions = listOf(TimeWindowCondition("20:00", "21:00")))
        val unconditional = h.add(listOf(MotionTrigger("m1")), cooldown = 60)
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", true, ORIGIN))
        runCurrent()
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", true, ORIGIN))
        runCurrent()
        assertEquals(1, executor.executed.size)
        advanceTimeBy(61_000)
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", true, ORIGIN))
        runCurrent()
        assertEquals(2, executor.executed.size)
        assertTrue(h.engine.runNow(routine.id).started)
        runCurrent()
        assertEquals(3, executor.executed.size)
        assertFalse(h.engine.runNow("missing").started)
        assertTrue(unconditional.id.isNotBlank())
    }

    @Test
    fun `delays run sequentially and retrigger restarts`() = runTest {
        val h = harness()
        h.engine.start(backgroundScope)
        runCurrent()
        h.add(listOf(MotionTrigger("m1")), actions = listOf(on, DelayAction(60), off))
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", true, ORIGIN))
        runCurrent()
        advanceTimeBy(30_000)
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", true, ORIGIN))
        runCurrent()
        advanceTimeBy(45_000)
        assertEquals(listOf<ActionDto>(on, on), executor.executed)
        advanceTimeBy(20_000)
        assertEquals(listOf<ActionDto>(on, on, off), executor.executed)
    }

    @Test
    fun `failures are collected and reported`() = runTest {
        val h = harness()
        h.engine.start(backgroundScope)
        runCurrent()
        executor.failOn = SceneAction::class.java
        val routine = h.add(listOf(MotionTrigger("m1")), actions = listOf(SceneAction("s"), on))
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", true, ORIGIN))
        runCurrent()
        assertEquals(listOf<ActionDto>(on), executor.executed)
        assertEquals("SceneAction: device offline", h.repository.find(routine.id)?.lastResult)
        assertFalse(h.finished.single().success)
    }

    @Test
    fun `time and interval triggers fire on matching minutes`() = runTest {
        val h = harness()
        h.add(listOf(TimeTrigger("07:00", setOf(Weekday.MONDAY))))
        h.add(listOf(TimeTrigger("07:00", setOf(Weekday.TUESDAY))))
        h.add(listOf(IntervalTrigger(15)))
        h.engine.start(backgroundScope)
        runCurrent()
        runCurrent()
        advanceTimeBy(31_000)
        assertEquals(2, executor.executed.size)
        h.engine.tick(at(7, 0))
        runCurrent()
        assertEquals(2, executor.executed.size)
        h.engine.tick(at(7, 1))
        h.engine.tick(at(7, 15))
        runCurrent()
        assertEquals(3, executor.executed.size)
    }

    @Test
    fun `scheduler keeps running after a failed check`() = runTest {
        val h = harness()
        var failures = 1
        val flaky = object : TimeSource by h.time {
            override fun localNow(): ZonedDateTime {
                if (failures-- > 0) error("clock unavailable")
                return h.time.localNow()
            }
        }
        h.add(listOf(IntervalTrigger(1)))
        val engine = RoutineEngine(h.repository, executor, ConditionEvaluator(state, h.sun, h.time), h.sun, bus, flaky)
        engine.start(backgroundScope)

        advanceTimeBy(31_000)
        runCurrent()
        assertEquals(0, executor.executed.size)
        advanceTimeBy(60_000)
        runCurrent()

        assertEquals(1, executor.executed.size)
    }

    @Test
    fun `sun triggers use configured location`() = runTest {
        val h = harness()
        h.engine.start(backgroundScope)
        runCurrent()
        h.add(listOf(SunTrigger(SunEvent.SUNSET, offsetMinutes = -10)))
        h.engine.tick(at(12, 0))
        runCurrent()
        settings.saveServerSettings(ServerSettingsDto(latitude = 52.52, longitude = 13.405))
        val times = h.sun.times(LocalDate.of(2026, 12, 7), BERLIN)!!
        h.engine.tick(at(times.sunset.hour, times.sunset.minute).minusMinutes(10))
        runCurrent()
        assertEquals(1, executor.executed.size)
        h.add(listOf(SunTrigger(SunEvent.SUNRISE, days = setOf(Weekday.SATURDAY))))
        h.engine.tick(at(times.sunrise.hour, times.sunrise.minute))
        runCurrent()
        assertEquals(1, executor.executed.size)
    }

    @Test
    fun `reload drops timers of deleted routines`() = runTest {
        val h = harness()
        h.engine.start(backgroundScope)
        runCurrent()
        val routine = h.add(listOf(NoMotionTrigger("m1", 1), LightLevelTrigger("ll", Comparison.BELOW, 5.0)), actions = listOf(DelayAction(600), off))
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", false, ORIGIN))
        bus.publish(HomeEvent.LightLevelChanged("ll", "x", 1.0, ORIGIN))
        runCurrent()
        h.repository.delete(routine.id)
        h.engine.reload()
        advanceTimeBy(700_000)
        assertEquals(emptyList(), executor.executed)
    }

    @Test
    fun `last run is restored for cooldown`() = runTest {
        val h = harness()
        val routine = h.add(listOf(MotionTrigger("m1")), cooldown = 3600)
        h.repository.recordRun(routine.id, ORIGIN.minusSeconds(10), "ok")
        h.engine.start(backgroundScope)
        runCurrent()
        bus.publish(HomeEvent.MotionChanged("m1", "Flur", true, ORIGIN))
        runCurrent()
        assertEquals(emptyList(), executor.executed)
    }
}

class ConditionEvaluatorTest {
    private val db = migratedDatabase()
    private val settings = SettingsRepository(db)
    private val state = FakeState(
        HomeSnapshotDto(
            lights = listOf(LightDto("l1", null, "Lampe", on = true)),
            groups = listOf(GroupDto("g1", "r", "Raum", GroupKind.ROOM, on = false)),
            motionSensors = listOf(
                MotionSensorDto("m1", null, "Flur", true, motion = false, temperatureId = "t1", temperatureCelsius = 19.0, lightLevelId = "ll", lightLevelLux = 50.0),
            ),
        ),
        mutableMapOf("AA" to ValveStatusDto(currentCelsius = 21.5)),
    )
    private val time = MutableTime(ZonedDateTime.of(2026, 12, 7, 12, 0, 0, 0, BERLIN).toInstant(), BERLIN)
    private val evaluator = ConditionEvaluator(state, SunSchedule(settings), time)

    private fun check(condition: ConditionDto): Boolean = kotlinx.coroutines.runBlocking { evaluator.isMet(condition) }

    @Test
    fun `time and weekday conditions`() {
        assertTrue(check(TimeWindowCondition("11:00", "13:00")))
        assertFalse(check(TimeWindowCondition("13:00", "14:00")))
        assertFalse(check(TimeWindowCondition("x", "14:00")))
        assertFalse(check(TimeWindowCondition("13:00", "x")))
        assertTrue(check(WeekdayCondition(setOf(Weekday.MONDAY))))
        assertFalse(check(WeekdayCondition(setOf(Weekday.SUNDAY))))
    }

    @Test
    fun `day phase needs location`() {
        assertFalse(check(DayPhaseCondition(DayPhase.DAYLIGHT)))
        kotlinx.coroutines.runBlocking { settings.saveServerSettings(ServerSettingsDto(latitude = 52.52, longitude = 13.405)) }
        assertTrue(check(DayPhaseCondition(DayPhase.DAYLIGHT)))
        assertFalse(check(DayPhaseCondition(DayPhase.DARK)))
        time.instant = ZonedDateTime.of(2026, 12, 7, 22, 0, 0, 0, BERLIN).toInstant()
        assertTrue(check(DayPhaseCondition(DayPhase.DARK)))
    }

    @Test
    fun `polar night has no sun times`() = kotlinx.coroutines.runBlocking {
        settings.saveServerSettings(ServerSettingsDto(latitude = 89.0, longitude = 0.0))
        assertNull(SunSchedule(settings).times(LocalDate.of(2026, 12, 21), BERLIN))
    }

    @Test
    fun `state conditions`() {
        assertTrue(check(LightStateCondition(TargetType.LIGHT, "l1", true)))
        assertTrue(check(LightStateCondition(TargetType.GROUP, "g1", false)))
        assertFalse(check(LightStateCondition(TargetType.GROUP, "missing", false)))
        assertTrue(check(MotionStateCondition("m1", false)))
        assertFalse(check(MotionStateCondition("missing", false)))
        assertTrue(check(LightLevelCondition("ll", Comparison.ABOVE, 10.0)))
        assertTrue(check(LightLevelCondition("m1", Comparison.BELOW, 60.0)))
        assertFalse(check(LightLevelCondition("missing", Comparison.BELOW, 60.0)))
        assertTrue(check(TemperatureCondition(TemperatureSource.HUE_SENSOR, "t1", Comparison.BELOW, 20.0)))
        assertTrue(check(TemperatureCondition(TemperatureSource.VALVE, "AA", Comparison.ABOVE, 21.0)))
        assertFalse(check(TemperatureCondition(TemperatureSource.VALVE, "BB", Comparison.ABOVE, 21.0)))
    }
}

class HomeActionExecutorTest {

    @Test
    fun `actions are dispatched to hue and valves`() = kotlinx.coroutines.runBlocking {
        val db = migratedDatabase()
        val settings = SettingsRepository(db)
        settings.saveBridge(StoredBridge("h", "k", null, null, null, null))
        val api = FakeHueApi()
        val time = MutableTime(ORIGIN)
        val bus = EventBus()
        val hue = HueService(
            settings, HueApiFactory { _, _ -> api }, HuePairingClient(HueHttpClientFactory()),
            HueDiscoveryClient(OkHttpClient()), bus, time,
        )
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Unconfined)
        hue.start(scope)
        hue.refresh()
        val radio = FakeBleRadio()
        val valveRepository = ValveRepository(db, time)
        valveRepository.upsert(StoredValve("AA:BB:CC:DD:EE:FF", "Bad"))
        val valves = ValveService(radio, ShellyValveClient(radio, ValveClientTiming(pollIntervalMs = 1)), valveRepository, settings, bus, time)
        val executor = HomeActionExecutor(hue, valves)
        executor.execute(LightAction(TargetType.LIGHT, "light-bulb", LightCommandDto(on = true)))
        executor.execute(LightAction(TargetType.GROUP, "gl-hall", LightCommandDto(on = true)))
        executor.execute(SceneAction("scene-read"))
        executor.execute(MotionSensorAction("motion-1", false))
        executor.execute(DelayAction(1))
        executor.execute(ValveTargetAction("AA:BB:CC:DD:EE:FF", 19.0))
        executor.execute(ValveBoostAction("AA:BB:CC:DD:EE:FF", 60))
        executor.execute(ValveBoostStopAction("AA:BB:CC:DD:EE:FF"))
        executor.execute(ValvePositionAction("AA:BB:CC:DD:EE:FF", 0))
        assertEquals(0, radio.device.position)
        executor.execute(ValveLockAction("AA:BB:CC:DD:EE:FF", true))
        assertEquals(true, radio.device.childLock)
        executor.execute(ValveThermostatAction("AA:BB:CC:DD:EE:FF"))
        assertEquals(true, radio.device.thermostatEnabled)
        executor.execute(ValveStageAction("AA:BB:CC:DD:EE:FF", 2))
        assertEquals(25, radio.device.minPosition)
        assertEquals(4.0, radio.device.target)
        executor.execute(ValveTargetAction("AA:BB:CC:DD:EE:FF", 19.0))
        assertEquals(0, radio.device.minPosition)
        assertEquals(listOf("light", "grouped_light", "scene", "motion"), api.puts.map { it.first })
        assertEquals(19.0, radio.device.target)
        val live = LiveHomeState(hue, valves, SensorService(radio, SensorRepository(db, time), bus, time))
        assertNull(live.sensor("aa:bb:cc:dd:ee:ff"))
        assertEquals(2, live.snapshot().lights.size)
        assertEquals(20.5, live.valveStatus("aa:bb:cc:dd:ee:ff")?.currentCelsius)
        hue.stop()
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        Unit
    }
}
