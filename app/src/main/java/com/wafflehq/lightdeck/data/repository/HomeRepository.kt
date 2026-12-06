package com.wafflehq.lightdeck.data.repository

import com.wafflehq.lightdeck.data.hue.HueBridgeApi
import com.wafflehq.lightdeck.data.hue.HueBridgeApiSource
import com.wafflehq.lightdeck.data.hue.GatewayHueBridgeApi
import com.wafflehq.lightdeck.data.hue.HueGateway
import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.lightdeck.data.history.SnapshotObserver
import com.wafflehq.lightdeck.domain.history.ChangeOrigin
import com.wafflehq.lightdeck.domain.control.CommandThrottler
import com.wafflehq.lightdeck.domain.control.applying
import com.wafflehq.lightdeck.domain.control.withActiveScene
import com.wafflehq.lightdeck.domain.control.withMotionEnabled
import com.wafflehq.lightdeck.domain.model.ControlTarget
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.model.LightCommand
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class HomeRepository(
    source: HueBridgeApiSource,
    private val presets: PresetRepository,
    private val scope: CoroutineScope,
    private val observer: SnapshotObserver = SnapshotObserver.None,
    private val clock: () -> Long = System::currentTimeMillis,
    throttleInterval: (ControlTarget) -> Long = CommandThrottler::defaultInterval,
) {
    private val _state = MutableStateFlow<HomeState>(HomeState.Loading)
    val state: StateFlow<HomeState> = _state.asStateFlow()

    private val _errors = MutableSharedFlow<HueError>(extraBufferCapacity = ERROR_BUFFER)
    val errors: SharedFlow<HueError> = _errors.asSharedFlow()

    @Volatile
    private var api: HueBridgeApi? = null

    @Volatile
    private var lastCommandAt = Long.MIN_VALUE / 2

    private val refreshMutex = Mutex()

    private val switchRecordings = Channel<Pair<HomeSnapshot, Long>>(Channel.UNLIMITED)

    private val throttler = CommandThrottler(
        scope = scope,
        intervalMillis = throttleInterval,
        send = { target, command -> api?.control(target, command) },
        onError = ::report,
    )

    init {
        scope.launch {
            for ((snapshot, commandAt) in switchRecordings) notifyObserver(snapshot, commandAt)
        }
        scope.launch {
            source.apis.collect { next ->
                api = next
                if (next == null) {
                    _state.value = HomeState.NotConfigured
                    notifySafely { it.onNotConfigured() }
                } else {
                    _state.value = HomeState.Loading
                    refresh()
                }
            }
        }
    }

    suspend fun refresh(userInitiated: Boolean = true) {
        val client = api ?: return
        refreshMutex.withLock {
            if (userInitiated) markRefreshing(true)
            try {
                val snapshot = client.fetchSnapshot()
                notifyObserver(snapshot)
                if (!userInitiated && clock() - lastCommandAt < SETTLE_MILLIS) return
                _state.value = HomeState.Ready(snapshot)
                presets.ensureDefaults(snapshot.groups.map { it.id })
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                val current = _state.value
                val hueError = error.toHueError()
                notifySafely { it.onSnapshotFailed(hueError) }
                if (current is HomeState.Ready) {
                    _state.value = current.copy(offline = hueError == HueError.UNREACHABLE)
                    if (userInitiated || hueError != HueError.UNREACHABLE) report(error)
                } else {
                    _state.value = HomeState.Failed(hueError)
                }
            } finally {
                markRefreshing(false)
            }
        }
    }

    suspend fun autoRefresh(intervalSeconds: Flow<Int>) {
        while (true) {
            delay(intervalSeconds.first() * MILLIS_PER_SECOND)
            refresh(userInitiated = false)
        }
    }

    fun control(target: ControlTarget, command: LightCommand) {
        if (command.isEmpty) return
        lastCommandAt = clock()
        updateSnapshot { it.applying(target, command) }
        if (command.on != null) recordSwitch()
        throttler.submit(target, command)
    }

    fun recallScene(sceneId: String) {
        lastCommandAt = clock()
        updateSnapshot { it.withActiveScene(sceneId) }
        launchCommand(refreshAfter = true) { it.recallScene(sceneId) }
    }

    fun setMotionEnabled(motionId: String, enabled: Boolean) {
        updateSnapshot { it.withMotionEnabled(motionId, enabled) }
        launchCommand(refreshAfter = false) { it.setMotionEnabled(motionId, enabled) }
    }

    suspend fun setLight(id: String, command: LightCommandDto) = gatewayCall { it.setLight(id, command) }

    suspend fun setGroup(id: String, command: LightCommandDto) = gatewayCall { it.setGroup(id, command) }

    suspend fun recallScene(id: String, brightness: Double?) = gatewayCall { it.recallScene(id, brightness) }

    suspend fun updateMotionSensor(id: String, settings: MotionSensorSettingsDto) =
        gatewayCall { it.updateMotionSensor(id, settings) }

    private suspend fun gatewayCall(block: suspend (HueGateway) -> Unit) {
        val gateway = (api as? GatewayHueBridgeApi)?.gateway ?: throw HueException.NotConfigured()
        lastCommandAt = clock()
        block(gateway)
        refresh(userInitiated = true)
    }

    private fun launchCommand(refreshAfter: Boolean, block: suspend (HueBridgeApi) -> Unit) {
        val client = api ?: return
        scope.launch {
            try {
                block(client)
                if (refreshAfter) {
                    delay(SCENE_SETTLE_MILLIS)
                    refresh(userInitiated = true)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                report(error)
            }
        }
    }

    private fun recordSwitch() {
        val snapshot = (_state.value as? HomeState.Ready)?.snapshot ?: return
        switchRecordings.trySend(snapshot to lastCommandAt)
    }

    private suspend fun notifyObserver(snapshot: HomeSnapshot, commandAt: Long? = lastCommandAt.takeIf { it > Long.MIN_VALUE / 4 }) {
        notifySafely { it.onSnapshot(snapshot, ChangeOrigin(appCommandAt = commandAt)) }
    }

    private suspend fun notifySafely(block: suspend (SnapshotObserver) -> Unit) {
        try {
            block(observer)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (ignored: Exception) {
            return
        }
    }

    private fun updateSnapshot(transform: (HomeSnapshot) -> HomeSnapshot) {
        _state.update { current -> if (current is HomeState.Ready) current.copy(snapshot = transform(current.snapshot)) else current }
    }

    private fun markRefreshing(refreshing: Boolean) {
        _state.update { current -> if (current is HomeState.Ready) current.copy(refreshing = refreshing) else current }
    }

    private fun report(error: Throwable) {
        _errors.tryEmit(error.toHueError())
    }

    companion object {
        const val SETTLE_MILLIS = 1_500L
        const val SCENE_SETTLE_MILLIS = 600L
        private const val ERROR_BUFFER = 8
        private const val MILLIS_PER_SECOND = 1_000L
    }
}
