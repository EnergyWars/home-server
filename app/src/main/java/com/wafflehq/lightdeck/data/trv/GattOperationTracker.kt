package com.wafflehq.lightdeck.data.trv

import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.core.valve.ValveError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

enum class GattStep { CONNECT, MTU, DISCOVERY, WRITE, READ }

class GattOperationTracker(private val timeoutMillis: Long) {

    private class Pending(val step: GattStep) {
        val result = CompletableDeferred<ByteArray>()
    }

    @Volatile
    private var pending: Pending? = null

    suspend fun await(step: GattStep, start: () -> Boolean): ByteArray {
        val operation = Pending(step)
        pending = operation
        try {
            if (!start()) throw ValveException(ValveError.UNREACHABLE, "$step not started")
            return withTimeoutOrNull(timeoutMillis) { operation.result.await() }
                ?: throw ValveException(ValveError.UNREACHABLE, "$step timeout")
        } finally {
            pending = null
        }
    }

    fun complete(step: GattStep, value: ByteArray = ByteArray(0)) {
        matching(step)?.result?.complete(value)
    }

    fun fail(step: GattStep, error: ValveException) {
        matching(step)?.result?.completeExceptionally(error)
    }

    fun failCurrent(error: ValveException) {
        pending?.result?.completeExceptionally(error)
    }

    private fun matching(step: GattStep): Pending? = pending?.takeIf { it.step == step }
}
