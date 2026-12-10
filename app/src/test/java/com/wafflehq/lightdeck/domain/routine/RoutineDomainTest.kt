package com.wafflehq.lightdeck.domain.routine

import com.wafflehq.homeserver.shared.routine.ValveStageAction
import com.wafflehq.lightdeck.R
import com.wafflehq.homeserver.shared.routine.ConditionGroup
import com.wafflehq.homeserver.shared.routine.LogicOperator
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.XyColor
import com.wafflehq.homeserver.shared.routine.ButtonEvents
import com.wafflehq.homeserver.shared.routine.ButtonTrigger
import com.wafflehq.homeserver.shared.routine.Comparison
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
import com.wafflehq.homeserver.shared.routine.SceneAction
import com.wafflehq.homeserver.shared.routine.SunEvent
import com.wafflehq.homeserver.shared.routine.SunTrigger
import com.wafflehq.homeserver.shared.routine.TargetType
import com.wafflehq.homeserver.shared.routine.TemperatureCondition
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import com.wafflehq.homeserver.shared.routine.TemperatureTrigger
import com.wafflehq.homeserver.shared.routine.TimeTrigger
import com.wafflehq.homeserver.shared.routine.TimeWindowCondition
import com.wafflehq.homeserver.shared.routine.ValveBoostAction
import com.wafflehq.homeserver.shared.routine.ValveBoostStopAction
import com.wafflehq.homeserver.shared.routine.ValveLockAction
import com.wafflehq.homeserver.shared.routine.ValvePositionAction
import com.wafflehq.homeserver.shared.routine.ValveThermostatAction
import com.wafflehq.homeserver.shared.routine.ValveTargetAction
import com.wafflehq.homeserver.shared.routine.Weekday
import com.wafflehq.homeserver.shared.routine.WeekdayCondition
import com.wafflehq.lightdeck.testutil.ServerTestData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineReferencesTest {
    private val refs = RoutineReferences(ServerTestData.snapshot, listOf(ServerTestData.valve))

    @Test
    fun `builds options for every kind`() {
        assertEquals(listOf("motion-1"), refs.options(RefKind.MOTION).map { it.id })
        assertEquals(listOf("level-1"), refs.options(RefKind.LIGHT_LEVEL).map { it.id })
        assertEquals(listOf("temp-1"), refs.options(RefKind.TEMPERATURE).map { it.id })
        assertEquals(listOf(ServerTestData.VALVE_ADDRESS), refs.options(RefKind.VALVE).map { it.id })
        assertEquals(listOf("button-1"), refs.options(RefKind.BUTTON).map { it.id })
        assertEquals(listOf("light-1", "light-2"), refs.options(RefKind.LIGHT).map { it.id })
        assertEquals(listOf("room-1", "zone-1", "home-1"), refs.options(RefKind.GROUP).map { it.id })
        assertEquals(listOf("scene-1"), refs.options(RefKind.SCENE).map { it.id })
    }

    @Test
    fun `labels use names and context`() {
        assertEquals(UiText.Res(R.string.button_label, "Dimmer", 1), refs.label(RefKind.BUTTON, "button-1"))
        assertEquals(UiText.Res(R.string.scene_label, "Relax", UiText.Plain("Living room")), refs.label(RefKind.SCENE, "scene-1"))
        assertEquals(UiText.Res(R.string.group_home), refs.label(RefKind.GROUP, "home-1"))
        assertEquals(UiText.Plain("Bedroom"), refs.label(RefKind.VALVE, ServerTestData.VALVE_ADDRESS.lowercase()))
        assertEquals(UiText.Res(R.string.ref_unknown, "gone"), refs.label(RefKind.LIGHT, "gone"))
    }

    @Test
    fun `plain labels without context`() {
        val snapshot = ServerTestData.snapshot.copy(
            buttons = listOf(ServerTestData.button.copy(controlId = null)),
            scenes = listOf(ServerTestData.scene.copy(groupOwnerId = null)),
        )
        val plain = RoutineReferences(snapshot, null)

        assertEquals(UiText.Plain("Dimmer"), plain.label(RefKind.BUTTON, "button-1"))
        assertEquals(UiText.Plain("Relax"), plain.label(RefKind.SCENE, "scene-1"))
        assertTrue(plain.valves.isEmpty())
    }

    @Test
    fun `targets sources and existence`() {
        assertEquals(refs.lights, refs.targets(TargetType.LIGHT))
        assertEquals(refs.groups, refs.targets(TargetType.GROUP))
        assertEquals(refs.valves, refs.temperatureSources(TemperatureSource.VALVE))
        assertEquals(refs.temperatureSensors, refs.temperatureSources(TemperatureSource.HUE_SENSOR))
        assertTrue(refs.exists(RefKind.MOTION, "MOTION-1"))
        assertFalse(refs.exists(RefKind.MOTION, "x"))
        assertTrue(RoutineReferences(null, null).motionSensors.isEmpty())
    }
}

class RoutineDescriberTest {
    private val refs = RoutineReferences(ServerTestData.snapshot, listOf(ServerTestData.valve))
    private val describer = RoutineDescriber(refs)
    private val sensor = UiText.Plain("Hall sensor")
    private val valve = UiText.Plain("Bedroom")
    private val room = UiText.Plain("Living room")
    private val below = UiText.Res(R.string.comparison_below)
    private val above = UiText.Res(R.string.comparison_above)

    @Test
    fun `describes triggers`() {
        assertEquals(
            UiText.Res(R.string.desc_trigger_time, "07:00", UiText.Res(R.string.days_all)),
            describer.trigger(TimeTrigger("07:00")),
        )
        assertEquals(
            UiText.Res(R.string.desc_trigger_time, "07:00", UiText.Res(R.string.days_workdays)),
            describer.trigger(TimeTrigger("07:00", RoutineDescriber.WORKDAYS)),
        )
        assertEquals(
            UiText.Res(
                R.string.desc_trigger_sun, UiText.Res(R.string.sun_sunset), UiText.Res(R.string.desc_offset_before, 15),
                UiText.Res(R.string.days_weekend),
            ),
            describer.trigger(SunTrigger(SunEvent.SUNSET, -15, RoutineDescriber.WEEKEND)),
        )
        assertEquals(
            UiText.Res(
                R.string.desc_trigger_sun, UiText.Res(R.string.sun_sunrise), UiText.Res(R.string.desc_offset_after, 10),
                UiText.Joined(listOf(UiText.Res(R.string.weekday_mon), UiText.Res(R.string.weekday_sun))),
            ),
            describer.trigger(SunTrigger(SunEvent.SUNRISE, 10, setOf(Weekday.SUNDAY, Weekday.MONDAY))),
        )
        assertEquals(
            UiText.Res(R.string.desc_trigger_sun, UiText.Res(R.string.sun_sunrise), UiText.Res(R.string.desc_offset_none), UiText.Res(R.string.days_all)),
            describer.trigger(SunTrigger(SunEvent.SUNRISE)),
        )
        assertEquals(UiText.Res(R.string.desc_trigger_interval, 30), describer.trigger(IntervalTrigger(30)))
        assertEquals(UiText.Res(R.string.desc_trigger_motion, sensor), describer.trigger(MotionTrigger("motion-1")))
        assertEquals(UiText.Res(R.string.desc_trigger_no_motion, sensor, 5), describer.trigger(NoMotionTrigger("motion-1", 5)))
        assertEquals(
            UiText.Res(R.string.desc_trigger_light_level, sensor, below, "20"),
            describer.trigger(LightLevelTrigger("level-1", Comparison.BELOW, 20.0)),
        )
        assertEquals(
            UiText.Res(R.string.desc_trigger_temperature, valve, above, RoutineDescriber.number(21.5)),
            describer.trigger(TemperatureTrigger(TemperatureSource.VALVE, ServerTestData.VALVE_ADDRESS, Comparison.ABOVE, 21.5)),
        )
        assertEquals(
            UiText.Res(R.string.desc_trigger_temperature, sensor, below, "18"),
            describer.trigger(TemperatureTrigger(TemperatureSource.HUE_SENSOR, "temp-1", Comparison.BELOW, 18.0)),
        )
        assertEquals(
            UiText.Res(R.string.desc_trigger_button, UiText.Res(R.string.button_label, "Dimmer", 1), UiText.Res(R.string.button_event_long_press)),
            describer.trigger(ButtonTrigger("button-1", ButtonEvents.LONG_PRESS)),
        )
        assertEquals(
            UiText.Res(R.string.desc_trigger_light_state, UiText.Plain("Volora"), UiText.Res(R.string.state_on)),
            describer.trigger(LightStateTrigger(TargetType.LIGHT, "light-1", true)),
        )
    }

    @Test
    fun `describes conditions`() {
        assertEquals(UiText.Res(R.string.desc_condition_time, "22:00", "06:00"), describer.condition(TimeWindowCondition("22:00", "06:00")))
        assertEquals(
            UiText.Res(R.string.desc_condition_weekdays, UiText.Res(R.string.days_all)),
            describer.condition(WeekdayCondition(Weekday.ALL)),
        )
        assertEquals(UiText.Res(R.string.desc_condition_daylight), describer.condition(DayPhaseCondition(DayPhase.DAYLIGHT)))
        assertEquals(UiText.Res(R.string.desc_condition_dark), describer.condition(DayPhaseCondition(DayPhase.DARK)))
        assertEquals(
            UiText.Res(R.string.desc_condition_light_level, sensor, above, "100"),
            describer.condition(LightLevelCondition("level-1", Comparison.ABOVE, 100.0)),
        )
        assertEquals(
            UiText.Res(R.string.desc_condition_light_state, room, UiText.Res(R.string.state_off)),
            describer.condition(LightStateCondition(TargetType.GROUP, "room-1", false)),
        )
        assertEquals(UiText.Res(R.string.desc_condition_motion, sensor), describer.condition(MotionStateCondition("motion-1", true)))
        assertEquals(UiText.Res(R.string.desc_condition_no_motion, sensor), describer.condition(MotionStateCondition("motion-1", false)))
        assertEquals(
            UiText.Res(R.string.desc_condition_temperature, valve, below, "19"),
            describer.condition(TemperatureCondition(TemperatureSource.VALVE, ServerTestData.VALVE_ADDRESS, Comparison.BELOW, 19.0)),
        )
    }

    @Test
    fun `describes condition groups recursively`() {
        val dark = DayPhaseCondition(DayPhase.DARK)
        val motion = MotionStateCondition("motion-1", true)
        val darkText = UiText.Res(R.string.desc_condition_dark)
        val motionText = UiText.Res(R.string.desc_condition_motion, sensor)
        val orText = UiText.Res(R.string.formula_or, darkText, motionText)
        assertEquals(
            UiText.Res(R.string.formula_group, orText),
            describer.condition(ConditionGroup(LogicOperator.ANY, listOf(dark, motion))),
        )
        assertEquals(
            UiText.Res(R.string.formula_not, UiText.Res(R.string.formula_group, darkText)),
            describer.condition(ConditionGroup(LogicOperator.NONE, listOf(ConditionGroup(LogicOperator.ALL, listOf(dark))))),
        )
        assertEquals(UiText.Res(R.string.desc_condition_group_empty), describer.condition(ConditionGroup()))
        assertEquals(R.string.logic_all, RoutineDescriber.operatorLabel(LogicOperator.ALL))
        assertEquals(R.string.logic_any, RoutineDescriber.operatorLabel(LogicOperator.ANY))
        assertEquals(R.string.logic_none, RoutineDescriber.operatorLabel(LogicOperator.NONE))
        assertEquals(R.string.group_operator_all, RoutineDescriber.groupOperatorLabel(LogicOperator.ALL))
        assertEquals(R.string.group_operator_any, RoutineDescriber.groupOperatorLabel(LogicOperator.ANY))
        assertEquals(R.string.group_operator_none, RoutineDescriber.groupOperatorLabel(LogicOperator.NONE))
        assertEquals(R.string.connector_and, RoutineDescriber.connectorLabel(LogicOperator.ALL))
        assertEquals(R.string.connector_or, RoutineDescriber.connectorLabel(LogicOperator.ANY))
        assertEquals(R.string.connector_or, RoutineDescriber.connectorLabel(LogicOperator.NONE))
    }

    @Test
    fun `builds formula with brackets`() {
        val dark = DayPhaseCondition(DayPhase.DARK)
        val motion = MotionStateCondition("motion-1", true)
        val darkText = UiText.Res(R.string.desc_condition_dark)
        val motionText = UiText.Res(R.string.desc_condition_motion, sensor)
        val root = ConditionGroup(LogicOperator.ALL, listOf(ConditionGroup(LogicOperator.ANY, listOf(dark, motion)), dark))

        assertEquals(
            UiText.Res(R.string.formula_and, UiText.Res(R.string.formula_group, UiText.Res(R.string.formula_or, darkText, motionText)), darkText),
            describer.formula(root),
        )
        assertEquals(darkText, describer.formula(ConditionGroup(LogicOperator.ANY, listOf(dark))))
        assertEquals(UiText.Res(R.string.formula_not, UiText.Res(R.string.formula_or, darkText, motionText)), describer.formula(ConditionGroup(LogicOperator.NONE, listOf(dark, motion))))
        assertEquals(UiText.Res(R.string.desc_condition_group_empty), describer.formula(ConditionGroup()))
    }

    @Test
    fun `describes actions`() {
        assertEquals(
            UiText.Res(R.string.desc_action_light, room, UiText.Joined(listOf(UiText.Res(R.string.state_on)))),
            describer.action(LightAction(TargetType.GROUP, "room-1", LightCommandDto(on = true))),
        )
        assertEquals(
            UiText.Res(R.string.desc_action_scene, UiText.Res(R.string.scene_label, "Relax", room)),
            describer.action(SceneAction("scene-1")),
        )
        assertEquals(UiText.Res(R.string.desc_action_valve_target, valve, "21"), describer.action(ValveTargetAction(ServerTestData.VALVE_ADDRESS, 21.0)))
        assertEquals(UiText.Res(R.string.desc_action_valve_boost, valve, 30), describer.action(ValveBoostAction(ServerTestData.VALVE_ADDRESS, 1800)))
        assertEquals(UiText.Res(R.string.desc_action_valve_boost_stop, valve), describer.action(ValveBoostStopAction(ServerTestData.VALVE_ADDRESS)))
        assertEquals(UiText.Res(R.string.desc_action_valve_stage, valve, 4), describer.action(ValveStageAction(ServerTestData.VALVE_ADDRESS, 4)))
        assertEquals(UiText.Res(R.string.desc_action_valve_position, valve, 0), describer.action(ValvePositionAction(ServerTestData.VALVE_ADDRESS, 0)))
        assertEquals(UiText.Res(R.string.desc_action_valve_thermostat, valve), describer.action(ValveThermostatAction(ServerTestData.VALVE_ADDRESS)))
        assertEquals(UiText.Res(R.string.desc_action_valve_lock_on, valve), describer.action(ValveLockAction(ServerTestData.VALVE_ADDRESS, true)))
        assertEquals(UiText.Res(R.string.desc_action_valve_lock_off, valve), describer.action(ValveLockAction(ServerTestData.VALVE_ADDRESS, false)))
        assertEquals(UiText.Res(R.string.desc_action_sensor_on, sensor), describer.action(MotionSensorAction("motion-1", true)))
        assertEquals(UiText.Res(R.string.desc_action_sensor_off, sensor), describer.action(MotionSensorAction("motion-1", false)))
        assertEquals(UiText.Res(R.string.desc_action_delay, 60), describer.action(DelayAction(60)))
    }

    @Test
    fun `describes full light command`() {
        val command = LightCommandDto(
            on = false, brightness = 55.5, mirek = 300, xy = XyColor(0.3, 0.3), gradient = listOf(XyColor(0.3, 0.3)),
            effect = "candle", timedEffect = "sunrise", alert = "breathe", signal = "on_off",
        )

        assertEquals(
            UiText.Joined(
                listOf(
                    UiText.Res(R.string.state_off), UiText.Res(R.string.desc_cmd_brightness, 55), UiText.Res(R.string.desc_cmd_mirek, 300),
                    UiText.Res(R.string.desc_cmd_color), UiText.Res(R.string.desc_cmd_gradient), UiText.Res(R.string.effect_candle),
                    UiText.Res(R.string.effect_sunrise), UiText.Res(R.string.desc_cmd_alert), UiText.Res(R.string.signal_on_off),
                ),
            ),
            describer.command(command),
        )
    }

    @Test
    fun `companion helpers`() {
        val days = listOf(R.string.weekday_mon, R.string.weekday_tue, R.string.weekday_wed, R.string.weekday_thu, R.string.weekday_fri, R.string.weekday_sat, R.string.weekday_sun)
        assertEquals(days, Weekday.entries.map(RoutineDescriber::weekdayShort))
        val events = listOf(
            R.string.button_event_initial_press, R.string.button_event_repeat, R.string.button_event_short_release,
            R.string.button_event_long_press, R.string.button_event_long_release, R.string.button_event_double_short_release,
        )
        assertEquals(events.map { UiText.Res(it) }, ButtonEvents.ALL.map(RoutineDescriber::buttonEvent))
        assertEquals(UiText.Plain("custom"), RoutineDescriber.buttonEvent("custom"))
        assertEquals("5", RoutineDescriber.number(5.0))
    }
}

class RoutineTemplatesTest {
    private val refs = RoutineReferences(ServerTestData.snapshot, listOf(ServerTestData.valve))

    @Test
    fun `every template creates its own type with first references`() {
        listOf(RoutineTemplates.triggers, RoutineTemplates.conditions, RoutineTemplates.actions).forEach { types ->
            types.forEach { type ->
                val item = type.create(refs)
                assertTrue(type.type.isInstance(item))
                @Suppress("UNCHECKED_CAST")
                assertEquals(type, RoutineTemplates.typeOf(types as List<ItemType<Any>>, item))
            }
        }
        assertEquals(MotionTrigger("motion-1"), RoutineTemplates.triggers[3].create(refs))
        assertEquals(ValveTargetAction(ServerTestData.VALVE_ADDRESS, 20.0), RoutineTemplates.actions[2].create(refs))
        assertEquals(ValvePositionAction(ServerTestData.VALVE_ADDRESS, 0), RoutineTemplates.actions[5].create(refs))
        assertEquals(ValveThermostatAction(ServerTestData.VALVE_ADDRESS), RoutineTemplates.actions[6].create(refs))
        assertEquals(ValveLockAction(ServerTestData.VALVE_ADDRESS, true), RoutineTemplates.actions[7].create(refs))
        assertEquals(ValveStageAction(ServerTestData.VALVE_ADDRESS, 3), RoutineTemplates.actions[8].create(refs))
    }

    @Test
    fun `condition templates contain no brackets`() {
        assertTrue(RoutineTemplates.conditions.none { it.type == ConditionGroup::class })
    }

    @Test
    fun `templates use empty ids without devices`() {
        val empty = RoutineReferences(null, null)

        assertEquals(MotionTrigger(""), RoutineTemplates.triggers[3].create(empty))
        assertEquals(SceneAction(""), RoutineTemplates.actions[1].create(empty))
    }
}
