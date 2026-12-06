package com.wafflehq.lightdeck.data.trv

import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.core.valve.ValveError
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GattOperationTrackerTest {

    private val tracker = GattOperationTracker(timeoutMillis = 1_000)

    private suspend fun failure(block: suspend () -> Unit): ValveException = try {
        block()
        throw AssertionError("expected a failure")
    } catch (error: ValveException) {
        error
    }

    @Test
    fun `a repeated connect callback does not finish the mtu request`() = runTest {
        val result = async { tracker.await(GattStep.MTU) { true } }
        runCurrent()

        tracker.complete(GattStep.CONNECT)
        runCurrent()
        assertFalse(result.isCompleted)

        tracker.complete(GattStep.MTU)
        assertArrayEquals(ByteArray(0), result.await())
    }

    @Test
    fun `a late mtu callback does not finish the service discovery`() = runTest {
        val result = async { tracker.await(GattStep.DISCOVERY) { true } }
        runCurrent()

        tracker.complete(GattStep.MTU)
        tracker.fail(GattStep.MTU, ValveException(ValveError.PROTOCOL))
        runCurrent()
        assertFalse(result.isCompleted)

        tracker.complete(GattStep.DISCOVERY)
        result.await()
    }

    @Test
    fun `read values are returned`() = runTest {
        val value = tracker.await(GattStep.READ) {
            tracker.complete(GattStep.READ, byteArrayOf(1, 2))
            true
        }

        assertArrayEquals(byteArrayOf(1, 2), value)
    }

    @Test
    fun `matching and general failures end the operation`() = runTest {
        val matching = failure {
            tracker.await(GattStep.WRITE) {
                tracker.fail(GattStep.WRITE, ValveException(ValveError.NOT_PAIRED))
                true
            }
        }
        val general = failure {
            tracker.await(GattStep.READ) {
                tracker.failCurrent(ValveException(ValveError.UNREACHABLE, "gone"))
                true
            }
        }

        assertEquals(ValveError.NOT_PAIRED, matching.error)
        assertEquals("gone", general.detail)
    }

    @Test
    fun `operations that do not start or answer are unreachable`() = runTest {
        assertEquals("CONNECT not started", failure { tracker.await(GattStep.CONNECT) { false } }.detail)
        assertEquals("CONNECT timeout", failure { tracker.await(GattStep.CONNECT) { true } }.detail)
    }

    @Test
    fun `callbacks without an operation are ignored`() = runTest {
        tracker.complete(GattStep.READ)
        tracker.failCurrent(ValveException(ValveError.UNREACHABLE))

        tracker.await(GattStep.READ) {
            tracker.complete(GattStep.READ)
            true
        }
    }
}
