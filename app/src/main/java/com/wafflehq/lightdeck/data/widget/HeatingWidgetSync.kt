package com.wafflehq.lightdeck.data.widget

import com.wafflehq.lightdeck.domain.widget.HeatingWidgetStatus
import com.wafflehq.homeserver.shared.model.HeatingStage
import com.wafflehq.lightdeck.data.trv.HeatingLocks
import com.wafflehq.lightdeck.data.trv.TrvSettingsRepository
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.lightdeck.data.trv.ThermostatClient
import com.wafflehq.lightdeck.data.trv.ThermostatDirectory
import com.wafflehq.lightdeck.data.trv.TrvStatusListener
import com.wafflehq.lightdeck.domain.trv.TrvTemperature
import com.wafflehq.lightdeck.domain.widget.HeatingWidgetDisplay
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface HeatingWidgetHost {
    suspend fun refresh()

    suspend fun anyPlaced(): Boolean
}

interface HeatingWorkScheduler {
    fun send()

    fun refresh()

    fun schedulePeriodic()
}

class HeatingWidgetListener(
    private val store: HeatingWidgetStore,
    private val host: HeatingWidgetHost,
    private val clock: () -> Long = System::currentTimeMillis,
) : TrvStatusListener {
    override suspend fun onStatus(status: ValveStatusDto) {
        store.recordStatus(status, clock())
        host.refresh()
    }

    override suspend fun onRoomTemperature(celsius: Double?) {
        if (store.current().roomCelsius == celsius) return
        store.recordRoomTemperature(celsius)
        host.refresh()
    }

    override suspend fun onFailure(error: ValveError) {
        store.recordFailure(error)
        host.refresh()
    }

    override suspend fun onBattery(percent: Int) {
        store.recordBattery(percent)
        host.refresh()
    }

    override suspend fun onDeviceChanged() = host.refresh()

    override suspend fun onRemoved() {
        store.clear()
        host.refresh()
    }
}

class HeatingWidgetController(
    private val directory: ThermostatDirectory,
    private val store: HeatingWidgetStore,
    private val host: HeatingWidgetHost,
    private val scheduler: HeatingWorkScheduler,
    private val memory: TrvSettingsRepository,
) {
    private val mutex = Mutex()

    suspend fun onColder() = changeTarget(HeatingWidgetDisplay::canColder, TrvTemperature::colder) { TrvTemperature.MIN_CELSIUS }

    suspend fun onWarmer() = changeTarget(HeatingWidgetDisplay::canWarmer, TrvTemperature::warmer) { comfortTarget() }

    suspend fun onBoost() {
        val accepted = mutex.withLock {
            val display = display()
            if (display.showsValues) store.requestBoost(!display.boostActive)
            display.showsValues
        }
        if (!accepted) return
        host.refresh()
        scheduler.send()
    }

    fun onRefresh() = scheduler.refresh()

    suspend fun onStage(stage: HeatingStage) {
        val accepted = mutex.withLock {
            val display = display()
            val allowed = display.showsValues && !(display.status == HeatingWidgetStatus.LOCKED && stage.level > 0)
            if (allowed) store.requestStage(stage.level)
            allowed
        }
        if (!accepted) return
        host.refresh()
        scheduler.send()
    }

    private suspend fun changeTarget(
        allowed: (HeatingWidgetDisplay) -> Boolean,
        change: (Double) -> Double,
        leaveModeTo: suspend () -> Double,
    ) {
        val revision = mutex.withLock {
            val display = display()
            val target = if (display.leavesMode) leaveModeTo() else display.targetCelsius?.let(change)
            if (target == null || !allowed(display)) null else store.requestTarget(target)
        } ?: return
        host.refresh()
        delay(DEBOUNCE_MILLIS)
        if (store.current().revision == revision) scheduler.send()
    }

    private suspend fun comfortTarget(): Double =
        directory.selectedNow()?.device?.address?.let { memory.comfortTarget(it) } ?: TrvTemperature.DEFAULT_CELSIUS

    private suspend fun display(): HeatingWidgetDisplay =
        HeatingWidgetDisplay.of(directory.selectedNow() != null, store.current())

    companion object {
        const val DEBOUNCE_MILLIS = 1_500L
    }
}

class HeatingWidgetTask(
    private val directory: ThermostatDirectory,
    private val client: ThermostatClient,
    private val store: HeatingWidgetStore,
    private val host: HeatingWidgetHost,
    private val locks: HeatingLocks = HeatingLocks.None,
) {
    suspend fun send() {
        val address = address() ?: return
        val state = store.current()
        if (!state.hasPendingCommand) return
        attempt {
            state.pendingStage?.let(HeatingStage::ofLevel)?.let { client.setStage(address, it) }
            state.pendingTarget?.let { client.setTarget(address, it) }
            state.pendingBoost?.let { boost ->
                if (boost) client.startBoost(address, BOOST_SECONDS) else client.stopBoost(address)
            }
        }
        store.completeCommand(state.revision)
        recordLock(address)
        recordBattery(address)
        host.refresh()
    }

    suspend fun refresh() {
        if (store.current().hasPendingCommand) {
            send()
            return
        }
        val address = address() ?: return
        attempt { client.readStatus(address) }
        recordLock(address)
        recordBattery(address)
    }

    suspend fun periodic() {
        if (host.anyPlaced()) refresh()
    }

    private suspend fun recordLock(address: String) {
        if (locks.active(address).isEmpty()) return
        store.recordFailure(ValveError.LOCKED)
        host.refresh()
    }

    private suspend fun recordBattery(address: String) {
        val battery = directory.selectedNow()?.serverValve?.batteryPercent ?: client.lastBattery(address) ?: return
        client.reportBattery(address, battery)
        store.recordBattery(battery)
    }

    private suspend fun address(): String? {
        val device = directory.selectedNow()?.device
        if (device == null) {
            store.clear()
            host.refresh()
        }
        return device?.address
    }

    private suspend fun attempt(operation: suspend () -> Unit) {
        try {
            operation()
        } catch (error: ValveException) {
            store.recordFailure(error.error)
        }
    }

    companion object {
        const val BOOST_SECONDS = 1_800
    }
}
