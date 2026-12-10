package com.wafflehq.lightdeck.domain.alexa

import com.wafflehq.homeserver.shared.alexa.AlexaActionDto
import com.wafflehq.homeserver.shared.alexa.AlexaActionType
import com.wafflehq.homeserver.shared.alexa.AlexaCommand
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RefKind
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.lightdeck.testutil.ServerTestData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlexaDomainTest {
    private val refs = RoutineReferences(ServerTestData.snapshot, listOf(ServerTestData.valve))
    private val empty = RoutineReferences(null, null)

    @Test
    fun `every type has a kind and a label`() {
        AlexaActionType.entries.forEach {
            AlexaActionTemplates.kind(it)
            AlexaActionTemplates.label(it)
        }
        assertEquals(RefKind.LIGHT, AlexaActionTemplates.kind(AlexaActionType.LIGHT_ON))
        assertEquals(RefKind.GROUP, AlexaActionTemplates.kind(AlexaActionType.GROUP_BRIGHTNESS))
        assertEquals(RefKind.SCENE, AlexaActionTemplates.kind(AlexaActionType.SCENE_RECALL))
        assertEquals(RefKind.VALVE, AlexaActionTemplates.kind(AlexaActionType.VALVE_MIN_OPENING))
        assertEquals(RefKind.LIGHT, AlexaActionTemplates.kind(AlexaActionType.LIGHT_COLOR))
        assertEquals(RefKind.LIGHT, AlexaActionTemplates.kind(AlexaActionType.LIGHT_COLOR_TEMPERATURE))
        assertEquals(RefKind.GROUP, AlexaActionTemplates.kind(AlexaActionType.GROUP_COLOR))
        assertEquals(RefKind.GROUP, AlexaActionTemplates.kind(AlexaActionType.GROUP_COLOR_TEMPERATURE))
        assertEquals(AlexaActionType.entries.size, AlexaActionType.entries.map(AlexaActionTemplates::label).distinct().size)
    }

    @Test
    fun `commands have labels and hints and offer the allowed types`() {
        assertEquals(5, AlexaCommand.entries.map(AlexaActionTemplates::commandLabel).distinct().size)
        assertEquals(5, AlexaCommand.entries.map(AlexaActionTemplates::commandHint).distinct().size)
        assertEquals(
            setOf(AlexaActionType.LIGHT_COLOR, AlexaActionType.GROUP_COLOR),
            AlexaActionTemplates.types(AlexaCommand.COLOR).toSet(),
        )
        assertEquals(
            setOf(AlexaActionType.LIGHT_COLOR_TEMPERATURE, AlexaActionType.GROUP_COLOR_TEMPERATURE),
            AlexaActionTemplates.types(AlexaCommand.COLOR_TEMPERATURE).toSet(),
        )
        assertEquals(
            listOf(AlexaActionType.LIGHT_BRIGHTNESS, AlexaActionType.GROUP_BRIGHTNESS, AlexaActionType.VALVE_MIN_OPENING),
            AlexaActionTemplates.types(AlexaCommand.BRIGHTNESS),
        )
        assertTrue(AlexaActionType.LIGHT_BRIGHTNESS !in AlexaActionTemplates.types(AlexaCommand.ON))
    }

    @Test
    fun `templates pick the first target and sensible default values`() {
        assertEquals(AlexaActionDto(AlexaActionType.LIGHT_ON, "light-1"), AlexaActionTemplates.defaultAction(AlexaCommand.ON, refs))
        assertEquals(
            AlexaActionDto(AlexaActionType.VALVE_TARGET, ServerTestData.VALVE_ADDRESS, 23.0),
            AlexaActionTemplates.create(AlexaCommand.ON, AlexaActionType.VALVE_TARGET, refs),
        )
        assertEquals(4.0, AlexaActionTemplates.create(AlexaCommand.OFF, AlexaActionType.VALVE_TARGET, refs).value)
        assertEquals(0.0, AlexaActionTemplates.create(AlexaCommand.OFF, AlexaActionType.VALVE_MIN_OPENING, refs).value)
        assertEquals(null, AlexaActionTemplates.create(AlexaCommand.BRIGHTNESS, AlexaActionType.VALVE_MIN_OPENING, refs).value)
        assertEquals("scene-1", AlexaActionTemplates.create(AlexaCommand.ON, AlexaActionType.SCENE_RECALL, refs).targetId)
        assertEquals("room-1", AlexaActionTemplates.create(AlexaCommand.ON, AlexaActionType.GROUP_ON, refs).targetId)
        assertEquals(
            AlexaActionDto(AlexaActionType.LIGHT_COLOR, "light-1"),
            AlexaActionTemplates.defaultAction(AlexaCommand.COLOR, refs),
        )
        assertTrue(AlexaActionTemplates.isComplete(AlexaCommand.COLOR, AlexaActionTemplates.defaultAction(AlexaCommand.COLOR, refs)))
        assertEquals(null, AlexaActionTemplates.create(AlexaCommand.COLOR_TEMPERATURE, AlexaActionType.GROUP_COLOR_TEMPERATURE, refs).value)
    }

    @Test
    fun `actions without targets are incomplete`() {
        val action = AlexaActionTemplates.defaultAction(AlexaCommand.ON, empty)
        assertEquals("", action.targetId)
        assertFalse(AlexaActionTemplates.isComplete(AlexaCommand.ON, action))
        assertTrue(AlexaActionTemplates.isComplete(AlexaCommand.ON, AlexaActionTemplates.defaultAction(AlexaCommand.ON, refs)))
    }

    @Test
    fun `describer names targets and values`() {
        val describer = AlexaDescriber(refs)
        val valve = ServerTestData.VALVE_ADDRESS
        val bedroom = UiText.Plain("Bedroom")

        assertEquals(
            UiText.Res(R.string.alexa_action_light_on, UiText.Plain("Volora")),
            describer.action(AlexaActionDto(AlexaActionType.LIGHT_ON, "light-1")),
        )
        assertEquals(
            UiText.Res(R.string.alexa_action_valve_target, bedroom, 23.0),
            describer.action(AlexaActionDto(AlexaActionType.VALVE_TARGET, valve, 23.0)),
        )
        assertEquals(
            UiText.Res(R.string.alexa_action_valve_opening, bedroom, 30),
            describer.action(AlexaActionDto(AlexaActionType.VALVE_MIN_OPENING, valve, 30.4)),
        )
        assertEquals(
            UiText.Res(R.string.alexa_action_valve_opening_alexa, bedroom),
            describer.action(AlexaActionDto(AlexaActionType.VALVE_MIN_OPENING, valve)),
        )
        assertEquals(
            UiText.Res(R.string.alexa_action_light_color, UiText.Plain("Volora")),
            describer.action(AlexaActionDto(AlexaActionType.LIGHT_COLOR, "light-1")),
        )
        assertEquals(
            UiText.Res(R.string.alexa_action_group_color_temperature, UiText.Plain("Living room")),
            describer.action(AlexaActionDto(AlexaActionType.GROUP_COLOR_TEMPERATURE, "room-1")),
        )
        assertEquals(
            UiText.Res(R.string.alexa_action_valve_target, UiText.Res(R.string.ref_unknown, "gone"), 0.0),
            describer.action(AlexaActionDto(AlexaActionType.VALVE_TARGET, "gone")),
        )
    }

    @Test
    fun `describer covers every action type`() {
        val describer = AlexaDescriber(refs)
        val resources = AlexaActionType.entries.map { describer.action(AlexaActionDto(it, "x", 1.0)) }
        assertEquals(AlexaActionType.entries.size, resources.size)
        assertEquals(
            setOf(
                R.string.alexa_action_light_on, R.string.alexa_action_light_off, R.string.alexa_action_light_brightness,
                R.string.alexa_action_group_on, R.string.alexa_action_group_off, R.string.alexa_action_group_brightness,
                R.string.alexa_action_scene, R.string.alexa_action_valve_target, R.string.alexa_action_valve_opening,
            ),
            resources.map { (it as UiText.Res).id }.toSet(),
        )
    }
}
