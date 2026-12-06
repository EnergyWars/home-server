package com.wafflehq.lightdeck.domain.control

import com.wafflehq.lightdeck.domain.model.ControlTarget
import com.wafflehq.lightdeck.domain.model.LightCommand
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class CommandThrottler(
    private val scope: CoroutineScope,
    private val intervalMillis: (ControlTarget) -> Long,
    private val send: suspend (ControlTarget, LightCommand) -> Unit,
    private val onError: (Throwable) -> Unit,
) {
    private val pending = HashMap<ControlTarget, LightCommand>()
    private val running = HashMap<ControlTarget, Job>()

    fun submit(target: ControlTarget, command: LightCommand) {
        if (command.isEmpty) return
        synchronized(this) {
            if (running[target]?.isActive == true) {
                pending[target] = pending[target]?.mergedWith(command) ?: command
                return
            }
            running[target] = scope.launch { drain(target, command) }
        }
    }

    private suspend fun drain(target: ControlTarget, first: LightCommand) {
        var next: LightCommand? = first
        while (next != null) {
            deliver(target, next)
            delay(intervalMillis(target))
            next = synchronized(this) {
                val queued = pending.remove(target)
                if (queued == null) running.remove(target)
                queued
            }
        }
    }

    private suspend fun deliver(target: ControlTarget, command: LightCommand) {
        try {
            send(target, command)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            onError(error)
        }
    }

    companion object {
        const val GROUP_INTERVAL_MILLIS = 400L
        const val LIGHT_INTERVAL_MILLIS = 150L

        fun defaultInterval(target: ControlTarget): Long = when (target) {
            is ControlTarget.Group -> GROUP_INTERVAL_MILLIS
            is ControlTarget.SingleLight -> LIGHT_INTERVAL_MILLIS
        }
    }
}
