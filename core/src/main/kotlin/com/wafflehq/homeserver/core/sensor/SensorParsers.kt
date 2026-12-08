package com.wafflehq.homeserver.core.sensor

import com.wafflehq.homeserver.core.valve.BleAdvertisement
import com.wafflehq.homeserver.core.valve.BleIds
import com.wafflehq.homeserver.shared.model.Brightness
import com.wafflehq.homeserver.shared.model.SensorKind
import com.wafflehq.homeserver.shared.model.SensorReadingDto

data class SensorFrame(
    val kind: SensorKind,
    val reading: SensorReadingDto,
    val buttonCounter: Int? = null,
    val buttonPressed: Boolean = false,
    val packetId: Int? = null,
)

object SwitchBotContactParser {
    const val SERVICE_UUID = "0000fd3d-0000-1000-8000-00805f9b34fb"
    const val LEGACY_SERVICE_UUID = "00000d00-0000-1000-8000-00805f9b34fb"
    const val MANUFACTURER_ID = 0x0969

    private const val TYPE_MASK = 0x7F
    private const val BATTERY_MASK = 0x7F
    private const val MANUFACTURER_LENGTH = 13
    private const val SERVICE_LENGTH = 9
    private const val BUTTON_MASK = 0x0F

    fun parse(advertisement: BleAdvertisement): SensorFrame? {
        val service = advertisement.service(SERVICE_UUID) ?: advertisement.service(LEGACY_SERVICE_UUID) ?: return null
        if (service.isEmpty() || (service[0].toInt() and TYPE_MASK).toChar().lowercaseChar() != 'd') return null
        val battery = service.getOrNull(2)?.let { it.toInt() and BATTERY_MASK }?.takeIf { it <= 100 }
        val manufacturer = advertisement.manufacturerData[MANUFACTURER_ID]?.takeIf { it.size >= MANUFACTURER_LENGTH }
        return when {
            manufacturer != null -> {
                val flags = manufacturer.unsigned(7)
                frame(
                    open = flags and 0x30 != 0,
                    motion = flags and 0x80 != 0,
                    bright = flags and 0x40 != 0,
                    battery = battery,
                    button = manufacturer.unsigned(12) and BUTTON_MASK,
                )
            }
            service.size >= SERVICE_LENGTH -> frame(
                open = service.unsigned(3) and 0x06 != 0,
                motion = service.unsigned(1) and 0x40 != 0,
                bright = service.unsigned(3) and 0x01 != 0,
                battery = battery,
                button = service.unsigned(8) and BUTTON_MASK,
            )
            else -> SensorFrame(SensorKind.CONTACT, SensorReadingDto(batteryPercent = battery))
        }
    }

    private fun frame(open: Boolean, motion: Boolean, bright: Boolean, battery: Int?, button: Int) = SensorFrame(
        kind = SensorKind.CONTACT,
        reading = SensorReadingDto(
            contactOpen = open,
            motion = motion,
            brightness = if (bright) Brightness.BRIGHT else Brightness.DARK,
            batteryPercent = battery,
        ),
        buttonCounter = button,
    )
}

object BthomeClimateParser {
    private const val PACKET_ID = 0x00
    private const val BATTERY = 0x01
    private const val TEMPERATURE_COARSE = 0x45
    private const val TEMPERATURE = 0x02
    private const val HUMIDITY = 0x2E
    private const val HUMIDITY_FINE = 0x03
    private const val ILLUMINANCE = 0x05
    private const val BATTERY_LOW = 0x15
    private const val BUTTON = 0x3A
    private const val LIGHT_LEVEL = 0x64
    private const val NAME_PREFIX = "SBHT"

    fun parse(advertisement: BleAdvertisement): SensorFrame? {
        val data = advertisement.service(BleIds.BTHOME_SERVICE_UUID) ?: return null
        val objects = Bthome.decode(data).associateBy { it.id }
        if (objects.isEmpty()) return null
        val reading = SensorReadingDto(
            temperature = objects[TEMPERATURE_COARSE]?.let { it.signed / 10.0 }
                ?: objects[TEMPERATURE]?.let { it.signed / 100.0 },
            humidity = objects[HUMIDITY]?.unsigned?.toInt()
                ?: objects[HUMIDITY_FINE]?.let { Math.round(it.unsigned / 100.0).toInt() },
            lux = objects[ILLUMINANCE]?.let { it.unsigned / 100.0 },
            brightness = objects[LIGHT_LEVEL]?.unsigned?.toInt()?.let { Brightness.entries.getOrNull(it) },
            batteryPercent = objects[BATTERY]?.unsigned?.toInt()?.takeIf { it <= 100 },
            batteryLow = objects[BATTERY_LOW]?.let { it.unsigned != 0L },
        )
        return SensorFrame(
            kind = SensorKind.CLIMATE,
            reading = reading,
            buttonPressed = (objects[BUTTON]?.unsigned ?: 0L) != 0L,
            packetId = objects[PACKET_ID]?.unsigned?.toInt(),
        )
    }

    fun isClimateSensor(advertisement: BleAdvertisement): Boolean {
        val reading = parse(advertisement)?.reading ?: return false
        return advertisement.name?.startsWith(NAME_PREFIX, ignoreCase = true) == true ||
            (reading.temperature != null && reading.humidity != null)
    }
}

object SensorParsers {
    fun parse(kind: SensorKind, advertisement: BleAdvertisement): SensorFrame? = when (kind) {
        SensorKind.CONTACT -> SwitchBotContactParser.parse(advertisement)
        SensorKind.CLIMATE -> BthomeClimateParser.parse(advertisement)
    }

    fun identify(advertisement: BleAdvertisement): SensorFrame? =
        SwitchBotContactParser.parse(advertisement)
            ?: BthomeClimateParser.parse(advertisement)?.takeIf { BthomeClimateParser.isClimateSensor(advertisement) }
}

private fun BleAdvertisement.service(uuid: String): ByteArray? =
    serviceData.entries.firstOrNull { it.key.equals(uuid, ignoreCase = true) }?.value

private fun ByteArray.unsigned(index: Int): Int = this[index].toInt() and 0xFF
