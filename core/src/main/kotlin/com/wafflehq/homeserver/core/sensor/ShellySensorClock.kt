package com.wafflehq.homeserver.core.sensor

import com.wafflehq.homeserver.core.valve.ClockTime
import com.wafflehq.homeserver.core.valve.GattConnector
import com.wafflehq.homeserver.core.valve.GattLink
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveException
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.abs

class ShellySensorClock(
    private val radio: GattConnector,
    private val timeoutMs: Long = TIMEOUT_MS,
) {
    suspend fun set(address: String, time: ClockTime) {
        withTimeoutOrNull(timeoutMs) {
            val link = radio.connect(address)
            try {
                link.write(time)
            } finally {
                link.close()
            }
        } ?: throw ValveException(ValveError.UNREACHABLE, "session timeout")
    }

    private suspend fun GattLink.write(time: ClockTime) {
        write(UNIX_TIME, littleEndian(Int.SIZE_BYTES) { putInt(time.unixSeconds.toInt()) })
        write(UTC_OFFSET, littleEndian(Short.SIZE_BYTES) { putShort((time.offsetSeconds / SECONDS_PER_MINUTE).toShort()) })
        val stored = read(UNIX_TIME)
        if (stored.size != Int.SIZE_BYTES || abs(unsigned(stored) - time.unixSeconds) > TOLERANCE_SECONDS) {
            throw ValveException(ValveError.PROTOCOL, "clock was not accepted")
        }
    }

    private fun littleEndian(size: Int, fill: ByteBuffer.() -> Unit): ByteArray =
        ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(fill).array()

    private fun unsigned(bytes: ByteArray): Long =
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and UNSIGNED_INT_MASK

    companion object {
        val UNIX_TIME: UUID = UUID.fromString("d56a3410-115e-41d1-945b-3a7f189966a1")
        val UTC_OFFSET: UUID = UUID.fromString("08b83239-6f5e-4412-892d-81e59224716e")
        private const val TIMEOUT_MS = 45_000L
        private const val SECONDS_PER_MINUTE = 60
        private const val TOLERANCE_SECONDS = 60L
        private const val UNSIGNED_INT_MASK = 0xFFFFFFFFL
    }
}
