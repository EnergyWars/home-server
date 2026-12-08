package com.wafflehq.homeserver.server.hue

import com.wafflehq.homeserver.core.hue.HostValidator
import com.wafflehq.homeserver.core.hue.HueBridgeApi
import com.wafflehq.homeserver.core.hue.HueController
import com.wafflehq.homeserver.core.hue.HueDiscoveryClient
import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.homeserver.core.hue.HuePairingClient
import com.wafflehq.homeserver.core.hue.HueSnapshotMapper
import com.wafflehq.homeserver.core.hue.HueStreamEvent
import com.wafflehq.homeserver.core.hue.JsonMerge
import com.wafflehq.homeserver.core.hue.id
import com.wafflehq.homeserver.server.TimeSource
import com.wafflehq.homeserver.server.events.EventBus
import com.wafflehq.homeserver.server.events.HomeEvent
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.server.persistence.StoredBridge
import com.wafflehq.homeserver.shared.model.BridgeStatusDto
import com.wafflehq.homeserver.shared.model.DiscoveredBridgeDto
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import org.slf4j.LoggerFactory

fun interface HueApiFactory {
    fun create(bridge: StoredBridge, onPinObserved: (String) -> Unit): HueBridgeApi
}

data class HueTiming(
    val reconnectInitialMs: Long = 2_000,
    val reconnectMaxMs: Long = 60_000,
    val fullRefreshMs: Long = 300_000,
)

class HueService(
    private val settings: SettingsRepository,
    private val apiFactory: HueApiFactory,
    private val pairing: HuePairingClient,
    private val discovery: HueDiscoveryClient,
    private val bus: EventBus,
    private val time: TimeSource,
    private val timing: HueTiming = HueTiming(),
    private val deviceType: String = DEFAULT_DEVICE_TYPE,
) {
    private val log = LoggerFactory.getLogger(HueService::class.java)
    private val mapper = HueSnapshotMapper()
    private val lock = Mutex()
    private val resources = LinkedHashMap<String, JsonObject>()
    private var version = 0L
    private var cachedVersion = -1L
    private var cachedSnapshot = HomeSnapshotDto()
    private var fetchedAt: String? = null
    private val changeSignal = MutableStateFlow(0L)

    val snapshots: Flow<HomeSnapshotDto> = changeSignal.map { snapshot() }

    @Volatile private var api: HueBridgeApi? = null
    @Volatile private var bridge: StoredBridge? = null
    @Volatile private var connected = false
    @Volatile private var streamConnected = false
    @Volatile private var lastError: String? = null

    private var scope: CoroutineScope? = null
    private var loop: Job? = null

    suspend fun start(scope: CoroutineScope) {
        this.scope = scope
        restart()
    }

    suspend fun stop() {
        loop?.cancel()
        loop = null
        streamConnected = false
        connected = false
    }

    private suspend fun restart() {
        loop?.cancel()
        loop?.join()
        val configured = settings.bridge()
        bridge = configured
        api = configured?.let { stored -> apiFactory.create(stored, ::rememberPin) }
        connected = false
        streamConnected = false
        lock.withLock {
            resources.clear()
            version++
        }
        changeSignal.update { it + 1 }
        val active = api ?: return
        loop = scope?.launch { connectionLoop(active) }
    }

    private suspend fun connectionLoop(active: HueBridgeApi) {
        var backoff = timing.reconnectInitialMs
        while (scopeActive()) {
            try {
                reload(active)
                backoff = timing.reconnectInitialMs
                streamEvents(active)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                markDisconnected(error)
            }
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(timing.reconnectMaxMs)
        }
    }

    private fun scopeActive(): Boolean = scope?.isActive == true

    private suspend fun streamEvents(active: HueBridgeApi) {
        val refresher = scope?.launch {
            while (isActive) {
                delay(timing.fullRefreshMs)
                runCatching { reload(active) }.onFailure { log.warn("Hue refresh failed: {}", it.message) }
            }
        }
        try {
            active.events().collect { event ->
                when (event) {
                    HueStreamEvent.Connected -> {
                        streamConnected = true
                        log.info("Hue event stream connected")
                    }
                    is HueStreamEvent.Changes -> applyChanges(event)
                }
            }
        } finally {
            refresher?.cancel()
            streamConnected = false
        }
        throw HueException.Unreachable()
    }

    private suspend fun reload(active: HueBridgeApi) {
        val fresh = active.resources()
        lock.withLock {
            resources.clear()
            fresh.forEach { resource -> resource.id?.let { resources[it] = resource } }
            fetchedAt = time.now().toString()
            version++
        }
        changeSignal.update { it + 1 }
        if (!connected) {
            connected = true
            lastError = null
            bus.publish(HomeEvent.BridgeConnectionChanged(true, null, time.now()))
        }
    }

    private suspend fun markDisconnected(error: Exception) {
        lastError = error.message ?: error::class.simpleName
        log.warn("Hue bridge connection problem: {}", lastError)
        if (connected) {
            connected = false
            bus.publish(HomeEvent.BridgeConnectionChanged(false, lastError, time.now()))
        }
    }

    internal suspend fun applyChanges(changes: HueStreamEvent.Changes) {
        val updates = lock.withLock {
            changes.resources.forEach { change ->
                val id = change.id ?: return@forEach
                when (changes.kind) {
                    "delete" -> resources.remove(id)
                    "add" -> resources[id] = change
                    else -> resources[id] = resources[id]?.let { JsonMerge.merge(it, change) } ?: change
                }
            }
            version++
            if (changes.kind == "update") changes.resources else emptyList()
        }
        changeSignal.update { it + 1 }
        if (updates.isEmpty()) return
        val current = snapshot()
        val now = time.now()
        updates.mapNotNull { HueEventTranslator.translate(it, current, now) }.forEach { bus.publish(it) }
    }

    suspend fun snapshot(): HomeSnapshotDto = lock.withLock {
        if (cachedVersion != version) {
            cachedSnapshot = mapper.map(resources.values, fetchedAt)
            cachedVersion = version
        }
        cachedSnapshot
    }

    fun status(): BridgeStatusDto {
        val current = bridge
        return BridgeStatusDto(
            configured = current != null,
            host = current?.host,
            bridgeId = current?.bridgeId,
            name = current?.name,
            connected = connected,
            eventStreamConnected = streamConnected,
            lastError = lastError,
        )
    }

    suspend fun refresh(): HomeSnapshotDto {
        reload(requireApi())
        return snapshot()
    }

    suspend fun setLight(id: String, command: LightCommandDto) = controller().setLight(id, command)

    suspend fun setGroup(id: String, command: LightCommandDto) = controller().setGroup(id, command)

    suspend fun recallScene(id: String, brightness: Double? = null, transitionMs: Long? = null) =
        controller().recallScene(id, brightness, transitionMs)

    suspend fun updateMotionSensor(id: String, update: MotionSensorSettingsDto) = controller().updateMotionSensor(id, update)

    suspend fun discover(): List<DiscoveredBridgeDto> = discovery.discover()

    suspend fun pair(host: String): BridgeStatusDto {
        val normalized = HostValidator.normalize(host) ?: throw IllegalArgumentException("invalid host")
        val info = pairing.fetchInfo(normalized, null)
        val credentials = pairing.createAppKey(normalized, info.pin, deviceType)
        save(StoredBridge(normalized, credentials.appKey, credentials.clientKey, info.pin, info.bridgeId, info.name))
        return status()
    }

    suspend fun useAppKey(host: String, appKey: String): BridgeStatusDto {
        val normalized = HostValidator.normalize(host) ?: throw IllegalArgumentException("invalid host")
        if (appKey.isBlank() || appKey.length > MAX_APP_KEY_LENGTH) throw IllegalArgumentException("invalid app key")
        val info = pairing.fetchInfo(normalized, null)
        pairing.verifyAppKey(normalized, info.pin, appKey.trim())
        save(StoredBridge(normalized, appKey.trim(), null, info.pin, info.bridgeId, info.name))
        return status()
    }

    suspend fun forget() {
        settings.saveBridge(null)
        restart()
    }

    private suspend fun save(stored: StoredBridge) {
        settings.saveBridge(stored)
        lastError = null
        restart()
    }

    private fun rememberPin(pin: String) {
        val current = bridge ?: return
        if (current.pin != null) return
        val updated = current.copy(pin = pin)
        bridge = updated
        scope?.launch { settings.saveBridge(updated) }
    }

    private fun requireApi(): HueBridgeApi = api ?: throw HueException.NotConfigured()

    private fun controller(): HueController =
        HueController(requireApi(), { lock.withLock { resources.values.toList() } }, mapper)

    companion object {
        const val DEFAULT_DEVICE_TYPE = "home_server#raspberry"
        private const val MAX_APP_KEY_LENGTH = 128
    }
}
