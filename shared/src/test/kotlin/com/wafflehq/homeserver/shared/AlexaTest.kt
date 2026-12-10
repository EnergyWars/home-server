package com.wafflehq.homeserver.shared

import com.wafflehq.homeserver.shared.alexa.AlexaActionDto
import com.wafflehq.homeserver.shared.alexa.AlexaActionType
import com.wafflehq.homeserver.shared.alexa.AlexaCommand
import com.wafflehq.homeserver.shared.alexa.AlexaConfigDto
import com.wafflehq.homeserver.shared.alexa.AlexaDeviceDto
import com.wafflehq.homeserver.shared.alexa.AlexaLimits
import com.wafflehq.homeserver.shared.alexa.AlexaSuggestions
import com.wafflehq.homeserver.shared.alexa.AlexaValidator
import com.wafflehq.homeserver.shared.model.GroupDto
import com.wafflehq.homeserver.shared.model.GroupKind
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCapabilities
import com.wafflehq.homeserver.shared.model.LightDto
import com.wafflehq.homeserver.shared.model.ValveDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AlexaValidatorTest {
    private val lightOn = AlexaActionDto(AlexaActionType.LIGHT_ON, "l1")
    private fun device(name: String = "Lampe", id: Int = 0, on: List<AlexaActionDto> = listOf(lightOn)) =
        AlexaDeviceDto(id, name, onActions = on)

    private fun problems(vararg devices: AlexaDeviceDto, bridge: String = "Home") =
        AlexaValidator.validate(AlexaConfigDto(true, bridge, devices.toList()))

    @Test
    fun `a valid configuration has no problems`() {
        assertTrue(problems(device()).isEmpty())
        assertTrue(AlexaValidator.validate(AlexaConfigDto()).isEmpty())
    }

    @Test
    fun `bridge and device names are checked`() {
        assertTrue(problems(device(), bridge = " ").isNotEmpty())
        assertTrue(problems(device(), bridge = "x".repeat(33)).isNotEmpty())
        assertTrue(problems(device(name = " ")).isNotEmpty())
        assertTrue(problems(device(name = "x".repeat(33))).isNotEmpty())
        assertTrue(problems(device("Lampe"), device(" lampe ")).any { it.contains("duplicate") })
    }

    @Test
    fun `ids and counts are checked`() {
        assertTrue(problems(device(id = -1)).any { it.contains("id invalid") })
        assertTrue(problems(device("A", id = 2), device("B", id = 2)).any { it.contains("id duplicate") })
        assertTrue(problems(device("A"), device("B")).isEmpty())
        val many = (1..AlexaLimits.MAX_DEVICES + 1).map { device("L$it") }
        assertTrue(AlexaValidator.validate(AlexaConfigDto(devices = many)).any { it.contains("too many devices") })
        assertTrue(problems(device(on = List(AlexaLimits.MAX_ACTIONS_PER_COMMAND + 1) { lightOn })).any { it.contains("too many actions") })
        assertTrue(problems(device(on = emptyList())).any { it.contains("no actions") })
    }

    @Test
    fun `action types are restricted per command`() {
        val brightness = AlexaActionDto(AlexaActionType.LIGHT_BRIGHTNESS, "l1")
        assertTrue(AlexaValidator.validateAction(AlexaCommand.ON, brightness).isNotEmpty())
        assertTrue(AlexaValidator.validateAction(AlexaCommand.BRIGHTNESS, brightness).isEmpty())
        assertTrue(AlexaValidator.validateAction(AlexaCommand.BRIGHTNESS, lightOn).isNotEmpty())
        assertTrue(AlexaValidator.validateAction(AlexaCommand.OFF, lightOn).isEmpty())
        assertTrue(AlexaValidator.validateAction(AlexaCommand.ON, lightOn.copy(targetId = " ")).isNotEmpty())
        assertTrue(AlexaValidator.validateAction(AlexaCommand.ON, lightOn.copy(targetId = "x".repeat(65))).isNotEmpty())
        assertTrue(AlexaValidator.validateAction(AlexaCommand.ON, lightOn.copy(value = 1.0)).isNotEmpty())
        assertEquals(3, AlexaValidator.allowedTypes(AlexaCommand.BRIGHTNESS).size)
    }

    @Test
    fun `color commands accept only color actions without value`() {
        val color = AlexaActionDto(AlexaActionType.LIGHT_COLOR, "l1")
        val groupColor = AlexaActionDto(AlexaActionType.GROUP_COLOR, "g1")
        val temperature = AlexaActionDto(AlexaActionType.LIGHT_COLOR_TEMPERATURE, "l1")
        val groupTemperature = AlexaActionDto(AlexaActionType.GROUP_COLOR_TEMPERATURE, "g1")
        assertTrue(AlexaValidator.validateAction(AlexaCommand.COLOR, color).isEmpty())
        assertTrue(AlexaValidator.validateAction(AlexaCommand.COLOR, groupColor).isEmpty())
        assertTrue(AlexaValidator.validateAction(AlexaCommand.COLOR_TEMPERATURE, temperature).isEmpty())
        assertTrue(AlexaValidator.validateAction(AlexaCommand.COLOR_TEMPERATURE, groupTemperature).isEmpty())
        assertTrue(AlexaValidator.validateAction(AlexaCommand.COLOR, temperature).isNotEmpty())
        assertTrue(AlexaValidator.validateAction(AlexaCommand.COLOR_TEMPERATURE, color).isNotEmpty())
        assertTrue(AlexaValidator.validateAction(AlexaCommand.COLOR, lightOn).isNotEmpty())
        assertTrue(AlexaValidator.validateAction(AlexaCommand.ON, color).isNotEmpty())
        assertTrue(AlexaValidator.validateAction(AlexaCommand.BRIGHTNESS, color).isNotEmpty())
        assertTrue(AlexaValidator.validateAction(AlexaCommand.COLOR, color.copy(value = 1.0)).isNotEmpty())
        assertEquals(
            setOf(AlexaActionType.LIGHT_COLOR, AlexaActionType.GROUP_COLOR),
            AlexaValidator.allowedTypes(AlexaCommand.COLOR),
        )
        assertTrue(problems(device(on = emptyList()).copy(colorActions = listOf(color))).isEmpty())
    }

    @Test
    fun `valve targets need a temperature and openings a percentage`() {
        fun target(value: Double?) = AlexaValidator.validateAction(AlexaCommand.ON, AlexaActionDto(AlexaActionType.VALVE_TARGET, "a", value))
        assertTrue(target(23.0).isEmpty())
        assertTrue(target(4.0).isEmpty())
        assertTrue(target(null).isNotEmpty())
        assertTrue(target(3.0).isNotEmpty())
        assertTrue(target(31.0).isNotEmpty())
        assertTrue(target(Double.NaN).isNotEmpty())

        fun opening(command: AlexaCommand, value: Double?) =
            AlexaValidator.validateAction(command, AlexaActionDto(AlexaActionType.VALVE_MIN_OPENING, "a", value))
        assertTrue(opening(AlexaCommand.ON, 0.0).isEmpty())
        assertTrue(opening(AlexaCommand.OFF, null).isNotEmpty())
        assertTrue(opening(AlexaCommand.BRIGHTNESS, null).isEmpty())
        assertTrue(opening(AlexaCommand.BRIGHTNESS, 50.0).isEmpty())
        assertTrue(opening(AlexaCommand.BRIGHTNESS, 101.0).isNotEmpty())
        assertTrue(opening(AlexaCommand.BRIGHTNESS, -1.0).isNotEmpty())
        assertTrue(opening(AlexaCommand.BRIGHTNESS, Double.NaN).isNotEmpty())
    }
}

class AlexaModelsTest {
    @Test
    fun `brightness and percent convert in both directions`() {
        assertEquals(100.0, AlexaLimits.percentOf(254))
        assertEquals(50.0, AlexaLimits.percentOf(127))
        assertEquals(AlexaLimits.percentOf(1), AlexaLimits.percentOf(-5))
        assertEquals(254, AlexaLimits.percentOf(999).let { AlexaLimits.brightnessOf(it) })
        assertEquals(1, AlexaLimits.brightnessOf(0.0))
        assertEquals(127, AlexaLimits.brightnessOf(50.0))
        assertEquals(254, AlexaLimits.brightnessOf(150.0))
    }

    @Test
    fun `device exposes actions per command`() {
        val on = AlexaActionDto(AlexaActionType.LIGHT_ON, "a")
        val off = AlexaActionDto(AlexaActionType.LIGHT_OFF, "a")
        val bri = AlexaActionDto(AlexaActionType.LIGHT_BRIGHTNESS, "a")
        val color = AlexaActionDto(AlexaActionType.LIGHT_COLOR, "a")
        val ct = AlexaActionDto(AlexaActionType.LIGHT_COLOR_TEMPERATURE, "a")
        val device = AlexaDeviceDto(1, "x", listOf(on), listOf(off), listOf(bri), listOf(color), listOf(ct))
        assertEquals(listOf(on), device.actions(AlexaCommand.ON))
        assertEquals(listOf(off), device.actions(AlexaCommand.OFF))
        assertEquals(listOf(bri), device.actions(AlexaCommand.BRIGHTNESS))
        assertEquals(listOf(color), device.actions(AlexaCommand.COLOR))
        assertEquals(listOf(ct), device.actions(AlexaCommand.COLOR_TEMPERATURE))
        assertEquals(listOf(on, off, bri, color, ct), device.allActions)
        assertTrue(device.dimmable)
        assertTrue(device.colorful)
        assertTrue(device.tunable)
        assertFalse(device.copy(brightnessActions = emptyList()).dimmable)
        assertFalse(device.copy(colorActions = emptyList()).colorful)
        assertFalse(device.copy(colorTemperatureActions = emptyList()).tunable)
        val replacement = listOf(AlexaActionDto(AlexaActionType.GROUP_ON, "g"))
        assertEquals(replacement, device.withActions(AlexaCommand.ON, replacement).onActions)
        assertEquals(replacement, device.withActions(AlexaCommand.OFF, replacement).offActions)
        assertEquals(replacement, device.withActions(AlexaCommand.BRIGHTNESS, replacement).brightnessActions)
        assertEquals(replacement, device.withActions(AlexaCommand.COLOR, replacement).colorActions)
        assertEquals(replacement, device.withActions(AlexaCommand.COLOR_TEMPERATURE, replacement).colorTemperatureActions)
        assertEquals(listOf(off), device.withActions(AlexaCommand.ON, replacement).offActions)
    }
}

class AlexaSuggestionsTest {
    private fun light(id: String, name: String, dimming: Boolean = true, color: Boolean = false, ct: Boolean = false) =
        LightDto(id, null, name, false, capabilities = LightCapabilities(dimming = dimming, colorTemperature = ct, color = color))

    private val snapshot = HomeSnapshotDto(
        lights = listOf(light("l1", "Decke"), light("l2", "Stecker", dimming = false)),
        groups = listOf(
            GroupDto("g1", "o1", "Wohnzimmer", GroupKind.ROOM, false),
            GroupDto("g2", "o2", "Haus", GroupKind.HOME, false),
        ),
    )

    @Test
    fun `color capable lights and groups get color mappings`() {
        val snapshot = HomeSnapshotDto(
            lights = listOf(
                light("c", "Farbe", color = true, ct = true),
                light("w", "Weiß", ct = true),
                light("d", "Dimmbar"),
            ),
            groups = listOf(
                GroupDto("g1", "o1", "Bunt", GroupKind.ROOM, false, lightIds = listOf("d", "c")),
                GroupDto("g2", "o2", "Warm", GroupKind.ZONE, false, lightIds = listOf("w", "unknown")),
                GroupDto("g3", "o3", "Leer", GroupKind.ZONE, false),
            ),
        )

        val devices = AlexaSuggestions.missing(snapshot, emptyList(), emptyList()).associateBy { it.name }

        assertEquals(AlexaActionType.LIGHT_COLOR, devices.getValue("Farbe").colorActions.single().type)
        assertEquals(AlexaActionType.LIGHT_COLOR_TEMPERATURE, devices.getValue("Farbe").colorTemperatureActions.single().type)
        assertFalse(devices.getValue("Weiß").colorful)
        assertTrue(devices.getValue("Weiß").tunable)
        assertFalse(devices.getValue("Dimmbar").colorful || devices.getValue("Dimmbar").tunable)
        assertEquals(AlexaActionDto(AlexaActionType.GROUP_COLOR, "g1"), devices.getValue("Bunt").colorActions.single())
        assertEquals(AlexaActionType.GROUP_COLOR_TEMPERATURE, devices.getValue("Bunt").colorTemperatureActions.single().type)
        assertFalse(devices.getValue("Warm").colorful)
        assertTrue(devices.getValue("Warm").tunable)
        assertFalse(devices.getValue("Leer").colorful || devices.getValue("Leer").tunable)
        devices.values.forEach { assertTrue(AlexaValidator.validate(AlexaConfigDto(devices = listOf(it))).isEmpty()) }
    }

    @Test
    fun `color actions count as mapped targets`() {
        val snapshot = HomeSnapshotDto(lights = listOf(light("c", "Farbe", color = true)))
        val existing = listOf(AlexaDeviceDto(1, "Bunt", colorActions = listOf(AlexaActionDto(AlexaActionType.LIGHT_COLOR, "c"))))
        assertTrue(AlexaSuggestions.missing(snapshot, emptyList(), existing).isEmpty())
    }
    private val valves = listOf(ValveDto("AA:BB", "Bad"))

    @Test
    fun `every light group and valve becomes a device with explicit mappings`() {
        val devices = AlexaSuggestions.missing(snapshot, valves, emptyList())

        assertEquals(listOf("Decke", "Stecker", "Wohnzimmer", "Bad"), devices.map { it.name })
        assertEquals(AlexaActionType.LIGHT_BRIGHTNESS, devices[0].brightnessActions.single().type)
        assertTrue(devices[1].brightnessActions.isEmpty())
        assertEquals(AlexaActionType.GROUP_ON, devices[2].onActions.single().type)
        val valve = devices[3]
        assertEquals(23.0, valve.onActions.single().value)
        assertEquals(4.0, valve.offActions.single().value)
        assertEquals(AlexaActionType.VALVE_MIN_OPENING, valve.brightnessActions.single().type)
        assertEquals(null, valve.brightnessActions.single().value)
        devices.forEach { assertTrue(AlexaValidator.validate(AlexaConfigDto(devices = listOf(it))).isEmpty()) }
    }

    @Test
    fun `already mapped targets are skipped and names stay unique`() {
        val existing = listOf(
            AlexaDeviceDto(1, "Decke", onActions = listOf(AlexaActionDto(AlexaActionType.LIGHT_ON, "l1"))),
            AlexaSuggestions.valveDevice("Heizung", "AA:BB"),
            AlexaDeviceDto(3, "Stecker", onActions = listOf(AlexaActionDto(AlexaActionType.SCENE_RECALL, "s1"))),
        )

        val devices = AlexaSuggestions.missing(snapshot, valves, existing)

        assertEquals(listOf("Stecker 2", "Wohnzimmer"), devices.map { it.name })
    }

    @Test
    fun `long names are shortened to fit the suffix`() {
        val long = "x".repeat(AlexaLimits.MAX_NAME_LENGTH)
        val snapshot = HomeSnapshotDto(lights = listOf(light("a", long), light("b", long)))
        val names = AlexaSuggestions.missing(snapshot, emptyList(), emptyList()).map { it.name }
        assertEquals(2, names.distinct().size)
        assertTrue(names.all { it.length <= AlexaLimits.MAX_NAME_LENGTH })
        assertTrue(names[1].endsWith(" 2"))
    }
}
