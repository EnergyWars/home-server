package com.wafflehq.homeserver.core.sensor

import com.wafflehq.homeserver.core.testutil.FakeBleRadio
import com.wafflehq.homeserver.core.testutil.FakeValveDevice
import com.wafflehq.homeserver.core.testutil.SensorAdverts
import com.wafflehq.homeserver.core.valve.BleAdvertisement
import com.wafflehq.homeserver.core.valve.BleIds
import com.wafflehq.homeserver.core.valve.ShellyValveClient
import com.wafflehq.homeserver.core.valve.ValveClientTiming
import com.wafflehq.homeserver.shared.model.Brightness
import com.wafflehq.homeserver.shared.model.SensorKind
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SensorParserTest {

    private fun bthome(vararg bytes: Int, name: String? = null) = BleAdvertisement(
        "C0:00:00:00:00:09",
        name,
        -40,
        emptySet(),
        mapOf(BleIds.BTHOME_SERVICE_UUID to ByteArray(bytes.size) { bytes[it].toByte() }),
    )

    @Test
    fun `contact sensor is read from manufacturer data`() {
        val frame = SwitchBotContactParser.parse(SensorAdverts.contact(open = true, motion = true, bright = true, button = 3))!!
        assertEquals(SensorKind.CONTACT, frame.kind)
        assertEquals(true, frame.reading.contactOpen)
        assertEquals(true, frame.reading.motion)
        assertEquals(Brightness.BRIGHT, frame.reading.brightness)
        assertEquals(90, frame.reading.batteryPercent)
        assertEquals(3, frame.buttonCounter)
    }

    @Test
    fun `contact sensor falls back to service data`() {
        val frame = SwitchBotContactParser.parse(
            SensorAdverts.contact(open = true, motion = true, button = 5, withManufacturer = false),
        )!!
        assertEquals(true, frame.reading.contactOpen)
        assertEquals(true, frame.reading.motion)
        assertEquals(Brightness.DARK, frame.reading.brightness)
        assertEquals(5, frame.buttonCounter)
        val closed = SwitchBotContactParser.parse(SensorAdverts.contact(open = false, withManufacturer = false))!!
        assertEquals(false, closed.reading.contactOpen)
    }

    @Test
    fun `a door left open counts as open`() {
        val advert = SensorAdverts.contact(open = false)
        advert.manufacturerData.getValue(SwitchBotContactParser.MANUFACTURER_ID)[7] = 0x20
        assertEquals(true, SwitchBotContactParser.parse(advert)!!.reading.contactOpen)
    }

    @Test
    fun `short contact data only yields the battery and other devices are ignored`() {
        fun service(vararg bytes: Int) = BleAdvertisement(
            "C0:00:00:00:00:09", null, null, emptySet(),
            mapOf(SwitchBotContactParser.LEGACY_SERVICE_UUID to ByteArray(bytes.size) { bytes[it].toByte() }),
        )
        val short = SwitchBotContactParser.parse(service('d'.code, 0, 55))!!
        assertEquals(55, short.reading.batteryPercent)
        assertNull(short.reading.contactOpen)
        assertNull(SwitchBotContactParser.parse(service('H'.code, 0, 55)))
        assertNull(SwitchBotContactParser.parse(service()))
        assertNull(SwitchBotContactParser.parse(bthome(0x40, 0x01, 50)))
    }

    @Test
    fun `climate sensor reports temperature humidity light and battery`() {
        val frame = BthomeClimateParser.parse(SensorAdverts.climate(-3.5, 61, battery = 70, light = 2, packetId = 7))!!
        assertEquals(-3.5, frame.reading.temperature)
        assertEquals(61, frame.reading.humidity)
        assertEquals(70, frame.reading.batteryPercent)
        assertEquals(false, frame.reading.batteryLow)
        assertEquals(Brightness.BRIGHT, frame.reading.brightness)
        assertEquals(7, frame.packetId)
        assertFalse(frame.buttonPressed)
        assertTrue(BthomeClimateParser.parse(SensorAdverts.climate(20.0, 40, button = true))!!.buttonPressed)
    }

    @Test
    fun `precise temperature humidity and illuminance objects are understood`() {
        val reading = BthomeClimateParser.parse(bthome(0x40, 0x02, 0xCA, 0x09, 0x03, 0xBF, 0x13, 0x05, 0x13, 0x8A, 0x14))!!.reading
        assertEquals(25.06, reading.temperature)
        assertEquals(51, reading.humidity)
        assertEquals(13460.67, reading.lux)
    }

    @Test
    fun `invalid bthome data is ignored`() {
        assertNull(BthomeClimateParser.parse(bthome(0x41, 0x01, 50)))
        assertNull(BthomeClimateParser.parse(bthome()))
        assertEquals(listOf(0x01), Bthome.decode(byteArrayOf(0x40, 0x01, 5, 0x77, 1)).map { it.id })
        assertEquals(listOf(0x54), Bthome.decode(byteArrayOf(0x40, 0x54, 1, 9)).map { it.id })
        assertTrue(Bthome.decode(byteArrayOf(0x40, 0x54)).isEmpty())
        assertTrue(Bthome.decode(byteArrayOf(0x40, 0x45, 1)).isEmpty())
    }

    @Test
    fun `identification distinguishes sensors from thermostats`() {
        assertEquals(SensorKind.CONTACT, SensorParsers.identify(SensorAdverts.contact(open = false))?.kind)
        assertEquals(SensorKind.CLIMATE, SensorParsers.identify(SensorAdverts.climate(20.0, 40, name = null))?.kind)
        assertNull(SensorParsers.identify(bthome(0x40, 0x45, 0xCD, 0x00, name = "SBTR-001AEU")))
        assertEquals(SensorKind.CLIMATE, SensorParsers.identify(bthome(0x40, 0x01, 50, name = "SBHT-103C"))?.kind)
        assertEquals(SensorKind.CONTACT, SensorParsers.parse(SensorKind.CONTACT, SensorAdverts.contact(open = true))?.kind)
        assertNull(SensorParsers.parse(SensorKind.CLIMATE, SensorAdverts.contact(open = true)))
    }

    @Test
    fun `external temperature is sent to the thermostat and can be cleared`() = runTest {
        val device = FakeValveDevice()
        val client = ShellyValveClient(FakeBleRadio(device), ValveClientTiming(pollIntervalMs = 1))
        client.setExternalTemperature("AA:BB:CC:DD:EE:FF", 19.5)
        assertEquals(19.5, device.externalTemperature)
        client.setExternalTemperature("AA:BB:CC:DD:EE:FF", null)
        assertNull(device.externalTemperature)
    }
}
