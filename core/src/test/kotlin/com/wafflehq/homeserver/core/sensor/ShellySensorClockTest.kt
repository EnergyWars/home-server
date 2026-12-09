package com.wafflehq.homeserver.core.sensor

import com.wafflehq.homeserver.core.valve.ClockTime
import com.wafflehq.homeserver.core.valve.GattLink
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private const val ADDRESS = "AA:BB:CC:DD:EE:FF"

private class ClockLink(private val ignoresWrites: Boolean = false, private val hangs: Boolean = false) : GattLink {
    val values = mutableMapOf<UUID, ByteArray>()
    var closed = false
    override val maxChunkSize = 20

    override suspend fun write(characteristic: UUID, value: ByteArray) {
        if (hangs) awaitCancellation()
        if (!ignoresWrites) values[characteristic] = value
    }

    override suspend fun read(characteristic: UUID): ByteArray = values[characteristic] ?: ByteArray(4)

    override fun close() {
        closed = true
    }
}

class ShellySensorClockTest {
    private val winter = ClockTime.of(Instant.ofEpochSecond(0x01020304), ZoneId.of("+01:00"))

    @Test
    fun `clock time carries the zone offset including daylight saving`() {
        val berlin = ZoneId.of("Europe/Berlin")

        assertEquals(3_600, ClockTime.of(Instant.parse("2026-12-08T10:00:00Z"), berlin).offsetSeconds)
        assertEquals(7_200, ClockTime.of(Instant.parse("2026-07-01T10:00:00Z"), berlin).offsetSeconds)
    }

    @Test
    fun `writes little endian time and offset in minutes`() = runTest {
        val link = ClockLink()

        ShellySensorClock({ link }).set(ADDRESS, winter)

        assertContentEquals(byteArrayOf(4, 3, 2, 1), link.values[ShellySensorClock.UNIX_TIME])
        assertContentEquals(byteArrayOf(60, 0), link.values[ShellySensorClock.UTC_OFFSET])
        assertTrue(link.closed)
    }

    @Test
    fun `reports a clock that was not accepted`() = runTest {
        val link = ClockLink(ignoresWrites = true)

        val error = assertFailsWith<ValveException> { ShellySensorClock({ link }).set(ADDRESS, winter) }

        assertEquals(ValveError.PROTOCOL, error.error)
        assertTrue(link.closed)
    }

    @Test
    fun `gives up when the sensor does not answer`() = runTest {
        val link = ClockLink(hangs = true)

        val error = assertFailsWith<ValveException> { ShellySensorClock({ link }, 10).set(ADDRESS, winter) }

        assertEquals(ValveError.UNREACHABLE, error.error)
        assertTrue(link.closed)
    }
}
