package com.wafflehq.homeserver.server.alexa

import com.wafflehq.homeserver.server.persistence.AlexaRepository
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.server.testutil.migratedDatabase
import com.wafflehq.homeserver.shared.alexa.AlexaActionDto
import com.wafflehq.homeserver.shared.alexa.AlexaActionType
import com.wafflehq.homeserver.shared.alexa.AlexaColors
import com.wafflehq.homeserver.shared.alexa.AlexaConfigDto
import com.wafflehq.homeserver.shared.alexa.AlexaDeviceDto
import com.wafflehq.homeserver.shared.alexa.AlexaSuggestions
import com.wafflehq.homeserver.shared.alexa.HueSaturation
import com.wafflehq.homeserver.shared.model.GroupDto
import com.wafflehq.homeserver.shared.model.GroupKind
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCapabilities
import com.wafflehq.homeserver.shared.model.LightDto
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.shared.model.XyColor
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val VALVE = "AA:BB:CC:DD:EE:FF"

class AlexaServiceTest {
    private val backend = FakeAlexaBackend()
    private var now = 1_000L
    private val service = newAlexaService(backend, clock = { now })

    private suspend fun install(vararg devices: AlexaDeviceDto) {
        service.load()
        service.save(AlexaConfigDto(true, "Haus", devices.toList()))
    }

    private fun light(id: String, on: Boolean = true, brightness: Double? = 50.0) = LightDto(id, null, id, on, brightness = brightness)

    private val valveDevice = AlexaSuggestions.valveDevice("Heizung", VALVE)

    @Test
    fun `saving assigns ids trims names and never reuses ids`() = runTest {
        service.load()
        val action = AlexaActionDto(AlexaActionType.LIGHT_ON, "l1")
        val first = service.save(AlexaConfigDto(true, " Haus ", listOf(AlexaDeviceDto(0, " A ", listOf(action)), AlexaDeviceDto(0, "B", listOf(action)))))
        assertEquals(listOf(1, 2), first.config.devices.map { it.id })
        assertEquals(listOf("A", "B"), first.config.devices.map { it.name })
        assertEquals("Haus", first.config.bridgeName)

        val second = service.save(first.config.copy(devices = listOf(first.config.devices[1], AlexaDeviceDto(0, "C", listOf(action)), AlexaDeviceDto(99, "D", listOf(action)))))
        assertEquals(listOf(2, 3, 4), second.config.devices.map { it.id })

        assertEquals(second.config.devices.first(), service.device(2))
        assertEquals(null, service.device(1))
    }

    @Test
    fun `configuration survives a restart with the same identity`() = runTest {
        val repository = AlexaRepository(SettingsRepository(migratedDatabase()))
        val first = AlexaService(repository, backend, 8081)
        first.load()
        first.save(AlexaConfigDto(true, "Haus", listOf(valveDevice)))
        first.listening = true

        val second = AlexaService(repository, backend, 8081)
        second.load()

        assertEquals(first.identity, second.identity)
        assertEquals(first.state().copy(listening = false), second.state())
        assertTrue(second.enabled)
        assertEquals(8081, second.port)
        assertTrue(first.state().listening)
    }

    @Test
    fun `bridge identity is derived from the mac`() {
        val identity = BridgeIdentity("02:aa:bb:cc:dd:ee")
        assertEquals("02AABBFFFECCDDEE", identity.bridgeId)
        assertEquals("uuid:2f402f80-da50-11e1-9b23-02aabbccddee", identity.udn)
    }

    @Test
    fun `on and off map to the configured temperatures`() = runTest {
        install(valveDevice)

        assertTrue(service.execute(1, AlexaStateRequest(on = true, brightness = null)))
        assertTrue(service.execute(1, AlexaStateRequest(on = false, brightness = null)))

        assertEquals(listOf("target $VALVE 23.0", "target $VALVE 4.0"), backend.calls)
    }

    @Test
    fun `brightness maps to the minimum valve opening`() = runTest {
        install(valveDevice)

        service.execute(1, AlexaStateRequest(on = null, brightness = 127))
        service.execute(1, AlexaStateRequest(on = null, brightness = 254))
        service.execute(1, AlexaStateRequest(on = null, brightness = 1))

        assertEquals(listOf("opening $VALVE 50", "opening $VALVE 100", "opening $VALVE 0"), backend.calls)
    }

    @Test
    fun `switching on with brightness keeps a running heating and only sets the opening`() = runTest {
        install(valveDevice)
        backend.valveStatuses[VALVE] = ValveStatusDto(targetCelsius = 21.0, minValvePercent = 0)

        service.execute(1, AlexaStateRequest(on = true, brightness = 76))

        assertEquals(listOf("opening $VALVE 30"), backend.calls)
    }

    @Test
    fun `switching on with brightness heats first when the valve is off`() = runTest {
        install(valveDevice)
        backend.valveStatuses[VALVE] = ValveStatusDto(targetCelsius = 4.0, minValvePercent = 0)

        service.execute(1, AlexaStateRequest(on = true, brightness = 76))

        assertEquals(listOf("target $VALVE 23.0", "opening $VALVE 30"), backend.calls)
    }

    @Test
    fun `switching off ignores a simultaneous brightness`() = runTest {
        install(valveDevice)

        service.execute(1, AlexaStateRequest(on = false, brightness = 200))

        assertEquals(listOf("target $VALVE 4.0"), backend.calls)
    }

    @Test
    fun `lights and groups pass on off and brightness through`() = runTest {
        val lamp = AlexaDeviceDto(
            0, "Lampe",
            listOf(AlexaActionDto(AlexaActionType.LIGHT_ON, "l1"), AlexaActionDto(AlexaActionType.GROUP_ON, "g1")),
            listOf(AlexaActionDto(AlexaActionType.LIGHT_OFF, "l1"), AlexaActionDto(AlexaActionType.GROUP_OFF, "g1")),
            listOf(AlexaActionDto(AlexaActionType.LIGHT_BRIGHTNESS, "l1"), AlexaActionDto(AlexaActionType.GROUP_BRIGHTNESS, "g1")),
        )
        install(lamp)

        service.execute(1, AlexaStateRequest(on = true, brightness = null))
        service.execute(1, AlexaStateRequest(on = false, brightness = null))
        service.execute(1, AlexaStateRequest(on = null, brightness = 254))

        assertEquals(
            listOf(
                "light l1 on=true bri=null", "group g1 on=true bri=null",
                "light l1 on=false bri=null", "group g1 on=false bri=null",
                "light l1 on=null bri=100.0", "group g1 on=null bri=100.0",
            ),
            backend.calls,
        )
    }

    @Test
    fun `scenes and fixed openings run without brightness`() = runTest {
        install(
            AlexaDeviceDto(
                0, "Szene",
                listOf(AlexaActionDto(AlexaActionType.SCENE_RECALL, "s1"), AlexaActionDto(AlexaActionType.VALVE_MIN_OPENING, VALVE, 0.0)),
                brightnessActions = listOf(AlexaActionDto(AlexaActionType.VALVE_MIN_OPENING, VALVE, 33.0)),
            ),
        )

        service.execute(1, AlexaStateRequest(on = true, brightness = null))
        service.execute(1, AlexaStateRequest(on = null, brightness = 100))

        assertEquals(listOf("scene s1", "opening $VALVE 0", "opening $VALVE 33"), backend.calls)
    }

    @Test
    fun `unmapped commands do nothing`() = runTest {
        install(AlexaDeviceDto(0, "Nur an", listOf(AlexaActionDto(AlexaActionType.LIGHT_ON, "l1"))))

        assertTrue(service.execute(1, AlexaStateRequest(on = false, brightness = null)))
        assertTrue(service.execute(1, AlexaStateRequest(on = null, brightness = 100)))
        assertTrue(service.execute(1, AlexaStateRequest(on = null, brightness = null)))

        assertTrue(backend.calls.isEmpty())
    }

    @Test
    fun `unknown devices are rejected`() = runTest {
        install(valveDevice)
        assertFalse(service.execute(7, AlexaStateRequest(on = true, brightness = null)))
        assertTrue(backend.calls.isEmpty())
    }

    @Test
    fun `a failing action is reported and the others still run`() = runTest {
        install(
            AlexaDeviceDto(
                0, "Mix",
                listOf(AlexaActionDto(AlexaActionType.LIGHT_ON, "l1"), AlexaActionDto(AlexaActionType.GROUP_ON, "g1")),
            ),
        )
        backend.failOn = "light"

        assertFalse(service.execute(1, AlexaStateRequest(on = true, brightness = null)))
        assertEquals(listOf("light l1 on=true bri=null", "group g1 on=true bri=null"), backend.calls)
    }

    @Test
    fun `lamp state follows lights groups and valves`() = runTest {
        val lightLamp = AlexaDeviceDto(0, "L", listOf(AlexaActionDto(AlexaActionType.LIGHT_ON, "l1")))
        val groupLamp = AlexaDeviceDto(0, "G", brightnessActions = listOf(AlexaActionDto(AlexaActionType.GROUP_BRIGHTNESS, "g1")))
        val missing = AlexaDeviceDto(0, "M", listOf(AlexaActionDto(AlexaActionType.LIGHT_ON, "nope")))
        val scene = AlexaDeviceDto(0, "S", listOf(AlexaActionDto(AlexaActionType.SCENE_RECALL, "s1")))
        install(lightLamp, groupLamp, valveDevice, missing, scene)
        backend.snapshotValue = HomeSnapshotDto(
            lights = listOf(light("l1", on = true, brightness = 50.0)),
            groups = listOf(GroupDto("g1", "o", "G", GroupKind.ROOM, on = false, brightness = null)),
        )

        assertEquals(AlexaLampState(true, 127), service.lampState(service.device(1)!!))
        assertEquals(AlexaLampState(false, 254), service.lampState(service.device(2)!!))
        assertEquals(AlexaLampState(false, 1), service.lampState(service.device(3)!!))
        backend.valveStatuses[VALVE] = ValveStatusDto(targetCelsius = 23.0, minValvePercent = 0)
        assertEquals(AlexaLampState(true, 1), service.lampState(service.device(3)!!))
        backend.valveStatuses[VALVE] = ValveStatusDto(targetCelsius = 4.0, minValvePercent = 50)
        assertEquals(AlexaLampState(true, 127), service.lampState(service.device(3)!!))
        backend.valveStatuses[VALVE] = ValveStatusDto(targetCelsius = 4.0, minValvePercent = null)
        assertEquals(AlexaLampState(false, 1), service.lampState(service.device(3)!!))
        assertEquals(AlexaLampState(false, 1), service.lampState(service.device(4)!!))
        assertEquals(AlexaLampState(false, 1), service.lampState(service.device(5)!!))
    }

    @Test
    fun `a requested state is reported until it expires`() = runTest {
        install(valveDevice)
        backend.valveStatuses[VALVE] = ValveStatusDto(targetCelsius = 4.0, minValvePercent = 0)
        val device = service.device(1)!!

        service.remember(1, AlexaStateRequest(on = true, brightness = 200))
        assertEquals(AlexaLampState(true, 200), service.lampState(device))

        now += 29_999
        assertEquals(AlexaLampState(true, 200), service.lampState(device))

        now += 1
        assertEquals(AlexaLampState(false, 1), service.lampState(device))
        assertEquals(AlexaLampState(false, 1), service.lampState(device))
    }

    @Test
    fun `requested states merge and ignore brightness while switching off`() = runTest {
        install(valveDevice)
        backend.valveStatuses[VALVE] = ValveStatusDto(targetCelsius = 23.0, minValvePercent = 50)
        val device = service.device(1)!!

        service.remember(1, AlexaStateRequest(on = null, brightness = null))
        assertEquals(AlexaLampState(true, 127), service.lampState(device))

        service.remember(1, AlexaStateRequest(on = null, brightness = 30))
        assertEquals(AlexaLampState(true, 30), service.lampState(device))

        service.remember(1, AlexaStateRequest(on = false, brightness = 200))
        assertEquals(AlexaLampState(false, 30), service.lampState(device))

        now += 30_000
        service.remember(1, AlexaStateRequest(on = true, brightness = null))
        assertEquals(AlexaLampState(true, 127), service.lampState(device))
    }

    @Test
    fun `a failed command drops the requested state`() = runTest {
        install(valveDevice)
        backend.valveStatuses[VALVE] = ValveStatusDto(targetCelsius = 4.0, minValvePercent = 0)
        backend.failOn = "target"

        service.remember(1, AlexaStateRequest(on = true, brightness = null))
        assertFalse(service.execute(1, AlexaStateRequest(on = true, brightness = null)))

        assertEquals(AlexaLampState(false, 1), service.lampState(service.device(1)!!))
    }

    @Test
    fun `a successful command keeps the requested state`() = runTest {
        install(valveDevice)
        backend.valveStatuses[VALVE] = ValveStatusDto(targetCelsius = 4.0, minValvePercent = 0)

        service.remember(1, AlexaStateRequest(on = true, brightness = null))
        assertTrue(service.execute(1, AlexaStateRequest(on = true, brightness = null)))

        assertEquals(AlexaLampState(true, 1), service.lampState(service.device(1)!!))
    }

    @Test
    fun `a requested state does not hide that the valve still has to be switched on`() = runTest {
        install(valveDevice)
        backend.valveStatuses[VALVE] = ValveStatusDto(targetCelsius = 4.0, minValvePercent = 0)

        service.remember(1, AlexaStateRequest(on = true, brightness = 127))
        assertTrue(service.execute(1, AlexaStateRequest(on = true, brightness = 127)))

        assertEquals(listOf("target $VALVE 23.0", "opening $VALVE 50"), backend.calls)
    }

    private val colorLamp = AlexaDeviceDto(
        0, "Farbe",
        onActions = listOf(AlexaActionDto(AlexaActionType.LIGHT_ON, "c1")),
        offActions = listOf(AlexaActionDto(AlexaActionType.LIGHT_OFF, "c1")),
        colorActions = listOf(AlexaActionDto(AlexaActionType.LIGHT_COLOR, "c1"), AlexaActionDto(AlexaActionType.GROUP_COLOR, "g1")),
        colorTemperatureActions = listOf(
            AlexaActionDto(AlexaActionType.LIGHT_COLOR_TEMPERATURE, "c1"),
            AlexaActionDto(AlexaActionType.LIGHT_COLOR_TEMPERATURE, "unknown"),
            AlexaActionDto(AlexaActionType.GROUP_COLOR_TEMPERATURE, "g1"),
        ),
    )

    private fun colorLight(on: Boolean = true, xy: XyColor? = XyColor(0.2, 0.3), mirek: Int? = null) = LightDto(
        "c1", null, "c1", on, brightness = 100.0, xy = xy, mirek = mirek,
        capabilities = LightCapabilities(colorTemperature = true, mirekMin = 200, mirekMax = 400, color = true),
    )

    @Test
    fun `colors are sent as xy to lights and groups`() = runTest {
        install(colorLamp)
        backend.snapshotValue = HomeSnapshotDto(lights = listOf(colorLight()))

        assertTrue(service.execute(1, AlexaStateRequest(xy = XyColor(0.6, 0.3))))
        assertEquals(listOf("light c1 on=null bri=null xy=0.6,0.3", "group g1 on=null bri=null xy=0.6,0.3"), backend.calls)

        backend.calls.clear()
        assertTrue(service.execute(1, AlexaStateRequest(hue = 0, saturation = 254)))
        val red = AlexaColors.xyOf(HueSaturation(0, 254))
        assertEquals("light c1 on=null bri=null xy=${red.x},${red.y}", backend.calls.first())
    }

    @Test
    fun `a single hue or saturation is completed from the current color`() = runTest {
        install(colorLamp)
        val current = AlexaColors.hueSaturationOf(XyColor(0.2, 0.3))
        backend.snapshotValue = HomeSnapshotDto(lights = listOf(colorLight()))

        service.execute(1, AlexaStateRequest(saturation = 100))

        val expected = AlexaColors.xyOf(HueSaturation(current.hue, 100))
        assertEquals("light c1 on=null bri=null xy=${expected.x},${expected.y}", backend.calls.first())
    }

    @Test
    fun `color temperatures are clamped to the light and group range`() = runTest {
        install(colorLamp)
        backend.snapshotValue = HomeSnapshotDto(lights = listOf(colorLight()))

        assertTrue(service.execute(1, AlexaStateRequest(mirek = 153)))
        assertEquals(listOf("light c1 on=null bri=null ct=200", "light unknown on=null bri=null ct=153", "group g1 on=null bri=null ct=153"), backend.calls)

        backend.calls.clear()
        service.execute(1, AlexaStateRequest(mirek = 500))
        assertEquals(listOf("light c1 on=null bri=null ct=400", "light unknown on=null bri=null ct=500", "group g1 on=null bri=null ct=500"), backend.calls)
    }

    @Test
    fun `switching on with a color keeps a lit lamp and switching off ignores colors`() = runTest {
        install(colorLamp)
        backend.snapshotValue = HomeSnapshotDto(lights = listOf(colorLight(on = true)))

        service.execute(1, AlexaStateRequest(on = true, xy = XyColor(0.5, 0.4)))
        assertEquals(listOf("light c1 on=null bri=null xy=0.5,0.4", "group g1 on=null bri=null xy=0.5,0.4"), backend.calls)

        backend.calls.clear()
        backend.snapshotValue = HomeSnapshotDto(lights = listOf(colorLight(on = false)))
        service.execute(1, AlexaStateRequest(on = true, mirek = 300))
        assertEquals("light c1 on=true bri=null", backend.calls.first())

        backend.calls.clear()
        service.execute(1, AlexaStateRequest(on = false, xy = XyColor(0.5, 0.4), hue = 5, mirek = 300))
        assertEquals(listOf("light c1 on=false bri=null"), backend.calls)
    }

    @Test
    fun `light state reports color and color temperature`() = runTest {
        install(colorLamp)
        backend.snapshotValue = HomeSnapshotDto(lights = listOf(colorLight(xy = XyColor(0.4, 0.4))))
        val device = service.device(1)!!
        assertEquals(AlexaLampState(true, 254, XyColor(0.4, 0.4), colorMode = AlexaColorMode.XY), service.lampState(device))

        backend.snapshotValue = HomeSnapshotDto(lights = listOf(colorLight(xy = XyColor(0.4, 0.4), mirek = 250)))
        assertEquals(AlexaColorMode.CT, service.lampState(device).colorMode)
        assertEquals(250, service.lampState(device).reportedMirek)

        backend.snapshotValue = HomeSnapshotDto(lights = listOf(colorLight(xy = null)))
        val plain = service.lampState(device)
        assertEquals(null, plain.colorMode)
        assertEquals(AlexaColors.WHITE, plain.reportedXy)
        assertEquals(AlexaColors.DEFAULT_MIREK, plain.reportedMirek)
    }

    @Test
    fun `requested colors are reported exactly as Alexa sent them`() = runTest {
        install(colorLamp)
        backend.snapshotValue = HomeSnapshotDto(lights = listOf(colorLight(xy = XyColor(0.4, 0.4))))
        val device = service.device(1)!!

        service.remember(1, AlexaStateRequest(hue = 10000, saturation = 200))
        val hs = service.lampState(device)
        assertEquals(HueSaturation(10000, 200), hs.reportedHueSaturation)
        assertEquals(AlexaColors.xyOf(HueSaturation(10000, 200)), hs.reportedXy)
        assertEquals(AlexaColorMode.HS, hs.colorMode)

        service.remember(1, AlexaStateRequest(hue = 20000))
        assertEquals(HueSaturation(20000, 200), service.lampState(device).reportedHueSaturation)

        service.remember(1, AlexaStateRequest(xy = XyColor(0.3, 0.2)))
        val xy = service.lampState(device)
        assertEquals(XyColor(0.3, 0.2), xy.reportedXy)
        assertEquals(AlexaColors.hueSaturationOf(XyColor(0.3, 0.2)), xy.reportedHueSaturation)
        assertEquals(AlexaColorMode.XY, xy.colorMode)

        service.remember(1, AlexaStateRequest(mirek = 300))
        val ct = service.lampState(device)
        assertEquals(300, ct.reportedMirek)
        assertEquals(AlexaColorMode.CT, ct.colorMode)
        assertEquals(XyColor(0.4, 0.4), ct.reportedXy)

        service.remember(1, AlexaStateRequest(on = false, xy = XyColor(0.1, 0.1)))
        val off = service.lampState(device)
        assertFalse(off.on)
        assertEquals(300, off.reportedMirek)

        service.remember(1, AlexaStateRequest(brightness = 50))
        assertEquals(AlexaColorMode.CT, service.lampState(device).colorMode)
    }

    @Test
    fun `remembering an unknown device does nothing`() = runTest {
        install(colorLamp)
        service.remember(9, AlexaStateRequest(on = true))
        assertTrue(backend.calls.isEmpty())
    }
}
