package com.wafflehq.homeserver.server.alexa

import com.wafflehq.homeserver.shared.alexa.AlexaActionDto
import com.wafflehq.homeserver.shared.alexa.AlexaActionType
import com.wafflehq.homeserver.shared.alexa.AlexaColors
import com.wafflehq.homeserver.shared.alexa.AlexaConfigDto
import com.wafflehq.homeserver.shared.alexa.AlexaDeviceDto
import com.wafflehq.homeserver.shared.alexa.AlexaSuggestions
import com.wafflehq.homeserver.shared.alexa.HueSaturation
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightDto
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.shared.model.XyColor
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val VALVE = "AA:BB:CC:DD:EE:FF"

class HueEmulationTest {
    private val backend = FakeAlexaBackend()
    private val service = newAlexaService(backend)

    private fun configure(enabled: Boolean = true, bridgeName: String = "Haus & Hof") = runBlocking {
        service.load()
        val plug = AlexaDeviceDto(0, "Stecker", onActions = listOf(AlexaActionDto(AlexaActionType.LIGHT_ON, "l1")))
        service.save(AlexaConfigDto(enabled, bridgeName, listOf(AlexaSuggestions.valveDevice("Heizung", VALVE), plug)))
    }

    private fun withBridge(block: suspend ApplicationTestBuilder.(HttpClient) -> Unit) = testApplication {
        application { hueEmulationModule(service, CoroutineScope(Dispatchers.Unconfined)) }
        block(client)
    }

    private suspend fun io.ktor.client.statement.HttpResponse.json(): JsonElement = Json.parseToJsonElement(bodyAsText())

    @Test
    fun `everything is hidden while the emulation is disabled`() {
        configure(enabled = false)
        withBridge { client ->
            assertEquals(HttpStatusCode.NotFound, client.get("/description.xml").status)
            assertEquals(HttpStatusCode.NotFound, client.get("/api/config").status)
            assertEquals(HttpStatusCode.NotFound, client.post("/api") { setBody("{}") }.status)
        }
    }

    @Test
    fun `description announces the bridge with escaped name and identity`() {
        configure()
        withBridge { client ->
            val xml = client.get("/description.xml").bodyAsText()
            assertTrue(xml.contains("<URLBase>http://localhost:80/</URLBase>"))
            assertTrue(xml.contains("Haus &amp; Hof (localhost)"))
            assertTrue(xml.contains("<UDN>${service.identity.udn}</UDN>"))
            assertTrue(xml.contains("<serialNumber>${service.identity.mac.replace(":", "")}</serialNumber>"))
        }
    }

    @Test
    fun `description includes a non default port`() {
        val custom = newAlexaService(backend, port = 8081)
        runBlocking {
            custom.load()
            custom.save(AlexaConfigDto(true))
        }
        assertTrue(descriptionXml(custom, "10.0.0.5", 8081).contains("<URLBase>http://10.0.0.5:8081/</URLBase>"))
    }

    @Test
    fun `clients can register and read the configuration`() {
        configure()
        withBridge { client ->
            val created = client.post("/api") { setBody("""{"devicetype":"alexa#echo"}""") }.json().jsonArray
            val username = created[0].jsonObject["success"]!!.jsonObject["username"]!!.jsonPrimitive.content
            assertEquals(32, username.length)

            val public = client.get("/api/config").json().jsonObject
            assertEquals("Haus & Hof", public["name"]!!.jsonPrimitive.content)
            assertEquals(service.identity.bridgeId, public["bridgeid"]!!.jsonPrimitive.content)
            assertEquals("BSB002", public["modelid"]!!.jsonPrimitive.content)

            val full = client.get("/api/$username/config").json().jsonObject
            assertTrue(full.containsKey("whitelist"))
            assertTrue(full["linkbutton"]!!.jsonPrimitive.boolean)

            val state = client.get("/api/$username").json().jsonObject
            assertEquals(setOf("lights", "groups", "config", "schedules", "scenes", "rules", "sensors", "resourcelinks"), state.keys)
            assertEquals(setOf("1", "2"), state["lights"]!!.jsonObject.keys)

            val updated = client.put("/api/$username/config") { setBody("""{"name":"x"}""") }.json().jsonArray
            assertTrue(updated[0].jsonObject.containsKey("success"))
        }
    }

    @Test
    fun `devices appear as dimmable lights or plugs with their state`() {
        configure()
        backend.valveStatuses[VALVE] = ValveStatusDto(targetCelsius = 4.0, minValvePercent = 50)
        withBridge { client ->
            val lights = client.get("/api/u/lights").json().jsonObject
            val heating = lights["1"]!!.jsonObject
            assertEquals("Dimmable light", heating["type"]!!.jsonPrimitive.content)
            assertEquals("Heizung", heating["name"]!!.jsonPrimitive.content)
            assertEquals(true, heating["state"]!!.jsonObject["on"]!!.jsonPrimitive.boolean)
            assertEquals(127, heating["state"]!!.jsonObject["bri"]!!.jsonPrimitive.int)
            val plug = lights["2"]!!.jsonObject
            assertEquals("On/Off plug-in unit", plug["type"]!!.jsonPrimitive.content)
            assertTrue(!plug["state"]!!.jsonObject.containsKey("bri"))
            assertEquals("00:17:88:01:00:00:00:01-0b", heating["uniqueid"]!!.jsonPrimitive.content)
            assertEquals("00:17:88:01:00:00:00:02-0b", plug["uniqueid"]!!.jsonPrimitive.content)

            assertEquals("Heizung", client.get("/api/u/lights/1").json().jsonObject["name"]!!.jsonPrimitive.content)
            assertTrue(client.get("/api/u/lights/9").json().jsonArray[0].jsonObject.containsKey("error"))
            assertTrue(client.get("/api/u/lights/abc").json().jsonArray[0].jsonObject.containsKey("error"))
        }
    }

    @Test
    fun `state commands run the mapped actions`() {
        configure()
        withBridge { client ->
            val response = client.put("/api/u/lights/1/state") { setBody("""{"on":true,"bri":127,"transitiontime":4}""") }.json().jsonArray
            assertEquals(2, response.size)
            assertEquals(
                "/lights/1/state/on",
                response[0].jsonObject["success"]!!.jsonObject.keys.single(),
            )
            assertEquals(listOf("target $VALVE 23.0", "opening $VALVE 50"), backend.calls)

            val state = client.get("/api/u/lights/1").json().jsonObject["state"]!!.jsonObject
            assertEquals(true, state["on"]!!.jsonPrimitive.boolean)
            assertEquals(127, state["bri"]!!.jsonPrimitive.int)
        }
    }

    private fun configureColors() = runBlocking {
        service.load()
        fun action(type: AlexaActionType, id: String) = listOf(AlexaActionDto(type, id))
        service.save(
            AlexaConfigDto(
                true, "Haus",
                listOf(
                    AlexaDeviceDto(
                        0, "Bunt",
                        onActions = action(AlexaActionType.LIGHT_ON, "c1"),
                        brightnessActions = action(AlexaActionType.LIGHT_BRIGHTNESS, "c1"),
                        colorActions = action(AlexaActionType.LIGHT_COLOR, "c1"),
                        colorTemperatureActions = action(AlexaActionType.LIGHT_COLOR_TEMPERATURE, "c1"),
                    ),
                    AlexaDeviceDto(0, "Farbig", colorActions = action(AlexaActionType.LIGHT_COLOR, "c2")),
                    AlexaDeviceDto(0, "Weiß", colorTemperatureActions = action(AlexaActionType.LIGHT_COLOR_TEMPERATURE, "c3")),
                ),
            ),
        )
        backend.snapshotValue = HomeSnapshotDto(
            lights = listOf(LightDto("c1", null, "c1", true, brightness = 50.0, xy = XyColor(0.4, 0.4))),
        )
    }

    @Test
    fun `color lamps announce their color capabilities`() {
        configureColors()
        withBridge { client ->
            val lights = client.get("/api/u/lights").json().jsonObject
            fun JsonElement.field(name: String) = jsonObject[name]!!.jsonPrimitive.content
            fun JsonElement.state() = jsonObject["state"]!!.jsonObject

            val extended = lights["1"]!!
            assertEquals("Extended color light", extended.field("type"))
            assertEquals("LCT015", extended.field("modelid"))
            val state = extended.state()
            assertEquals("xy", state["colormode"]!!.jsonPrimitive.content)
            assertEquals(listOf(0.4, 0.4), state["xy"]!!.jsonArray.map { it.jsonPrimitive.double })
            assertEquals(AlexaColors.hueSaturationOf(XyColor(0.4, 0.4)).hue, state["hue"]!!.jsonPrimitive.int)
            assertEquals(AlexaColors.DEFAULT_MIREK, state["ct"]!!.jsonPrimitive.int)
            assertEquals(127, state["bri"]!!.jsonPrimitive.int)
            assertEquals("none", state["effect"]!!.jsonPrimitive.content)

            val color = lights["2"]!!
            assertEquals("Color light", color.field("type"))
            assertEquals("xy", color.state()["colormode"]!!.jsonPrimitive.content)
            assertTrue(!color.state().containsKey("ct"))
            assertTrue(color.state().containsKey("bri"))

            val white = lights["3"]!!
            assertEquals("Color temperature light", white.field("type"))
            assertEquals("LTW001", white.field("modelid"))
            assertEquals("ct", white.state()["colormode"]!!.jsonPrimitive.content)
            assertTrue(!white.state().containsKey("xy"))
            assertTrue(!white.state().containsKey("hue"))
        }
    }

    @Test
    fun `color commands are executed and reported back`() {
        configureColors()
        withBridge { client ->
            suspend fun put(id: Int, body: String) = client.put("/api/u/lights/$id/state") { setBody(body) }.json().jsonArray
            suspend fun state(id: Int) = client.get("/api/u/lights/$id").json().jsonObject["state"]!!.jsonObject
            fun JsonArray.successValue(index: Int) = this[index].jsonObject["success"]!!.jsonObject.values.single()

            val xy = put(1, """{"xy":[0.6,0.3]}""")
            assertEquals(listOf(0.6, 0.3), xy.successValue(0).jsonArray.map { it.jsonPrimitive.double })
            assertEquals("light c1 on=null bri=null xy=0.6,0.3", backend.calls.last())
            assertEquals(listOf(0.6, 0.3), state(1)["xy"]!!.jsonArray.map { it.jsonPrimitive.double })
            assertEquals("xy", state(1)["colormode"]!!.jsonPrimitive.content)

            val hs = put(1, """{"hue":1000,"sat":200}""")
            assertEquals(listOf(1000, 200), listOf(hs.successValue(0).jsonPrimitive.int, hs.successValue(1).jsonPrimitive.int))
            val expected = AlexaColors.xyOf(HueSaturation(1000, 200))
            assertEquals("light c1 on=null bri=null xy=${expected.x},${expected.y}", backend.calls.last())
            assertEquals(1000, state(1)["hue"]!!.jsonPrimitive.int)
            assertEquals(200, state(1)["sat"]!!.jsonPrimitive.int)
            assertEquals("hs", state(1)["colormode"]!!.jsonPrimitive.content)

            val ct = put(1, """{"ct":100}""")
            assertEquals(153, ct.successValue(0).jsonPrimitive.int)
            assertEquals("light c1 on=null bri=null ct=153", backend.calls.last())
            assertEquals(153, state(1)["ct"]!!.jsonPrimitive.int)
            assertEquals("ct", state(1)["colormode"]!!.jsonPrimitive.content)
        }
    }

    @Test
    fun `color parameters are checked against the lamp`() {
        configureColors()
        withBridge { client ->
            suspend fun errorType(id: Int, body: String) = client.put("/api/u/lights/$id/state") { setBody(body) }
                .json().jsonArray[0].jsonObject["error"]!!.jsonObject["type"]!!.jsonPrimitive.int

            assertEquals(6, errorType(2, """{"ct":300}"""))
            assertEquals(6, errorType(3, """{"xy":[0.1,0.1]}"""))
            assertEquals(6, errorType(3, """{"hue":100}"""))
            assertEquals(6, errorType(2, """{"bri":100}"""))
            assertEquals(7, errorType(1, """{"xy":[2,0.1]}"""))
            assertEquals(7, errorType(1, """{"xy":[0.1]}"""))
            assertEquals(7, errorType(1, """{"xy":"x"}"""))
            assertEquals(7, errorType(1, """{"xy":["a","b"]}"""))
            assertEquals(7, errorType(1, """{"ct":0}"""))
            assertEquals(7, errorType(1, """{"hue":70000}"""))
            assertEquals(7, errorType(1, """{"sat":-1}"""))
            assertTrue(backend.calls.isEmpty())
        }
    }

    @Test
    fun `unsupported or invalid parameters are rejected without side effects`() {
        configure()
        withBridge { client ->
            fun JsonArray.errorType(index: Int) = this[index].jsonObject["error"]!!.jsonObject["type"]!!.jsonPrimitive.int

            val unsupported = client.put("/api/u/lights/1/state") { setBody("""{"hue":100,"ct":300}""") }.json().jsonArray
            assertEquals(listOf(6, 6), listOf(unsupported.errorType(0), unsupported.errorType(1)))

            val invalid = client.put("/api/u/lights/1/state") { setBody("""{"on":"x","bri":300}""") }.json().jsonArray
            assertEquals(listOf(7, 7), listOf(invalid.errorType(0), invalid.errorType(1)))

            val plug = client.put("/api/u/lights/2/state") { setBody("""{"bri":100}""") }.json().jsonArray
            assertEquals(6, plug.errorType(0))

            val garbage = client.put("/api/u/lights/1/state") { setBody("nonsense") }.json().jsonArray
            assertEquals(0, garbage.size)

            val unknown = client.put("/api/u/lights/9/state") { setBody("""{"on":true}""") }.json().jsonArray
            assertEquals(3, unknown.errorType(0))

            assertTrue(backend.calls.isEmpty())
        }
    }

    @Test
    fun `unused collections are empty and other resources are unavailable`() {
        configure()
        withBridge { client ->
            listOf("groups", "scenes", "sensors", "rules", "schedules", "resourcelinks").forEach {
                assertEquals(JsonObject(emptyMap()), client.get("/api/u/$it").json())
            }
            assertTrue(client.get("/api/u/capabilities").json().jsonArray[0].jsonObject.containsKey("error"))
            assertTrue(client.get("/api/u/groups/0").json().jsonArray[0].jsonObject.containsKey("error"))
        }
    }
}
