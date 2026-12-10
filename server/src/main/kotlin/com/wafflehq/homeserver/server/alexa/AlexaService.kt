package com.wafflehq.homeserver.server.alexa

import com.wafflehq.homeserver.server.persistence.AlexaRepository
import com.wafflehq.homeserver.server.persistence.StoredAlexa
import com.wafflehq.homeserver.shared.alexa.AlexaActionDto
import com.wafflehq.homeserver.shared.alexa.AlexaActionType
import com.wafflehq.homeserver.shared.alexa.AlexaColors
import com.wafflehq.homeserver.shared.alexa.AlexaCommand
import com.wafflehq.homeserver.shared.alexa.AlexaConfigDto
import com.wafflehq.homeserver.shared.alexa.AlexaDeviceDto
import com.wafflehq.homeserver.shared.alexa.AlexaLimits
import com.wafflehq.homeserver.shared.alexa.AlexaStateDto
import com.wafflehq.homeserver.shared.alexa.HueSaturation
import com.wafflehq.homeserver.shared.heating.HeatingRules
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.LightDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap


data class BridgeIdentity(val mac: String) {
    val bridgeId: String
        get() {
            val hex = mac.replace(":", "").uppercase()
            return hex.take(HALF) + "FFFE" + hex.drop(HALF)
        }

    val udn: String get() = "uuid:2f402f80-da50-11e1-9b23-${mac.replace(":", "")}"

    private companion object {
        const val HALF = 6
    }
}

class AlexaService(
    private val repository: AlexaRepository,
    private val backend: AlexaBackend,
    val port: Int,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val log = LoggerFactory.getLogger(AlexaService::class.java)
    private val commands = Mutex()
    private val saveLock = Mutex()
    private val requested = ConcurrentHashMap<Int, RequestedState>()

    @Volatile private var stored = StoredAlexa(AlexaConfigDto(), 1, DEFAULT_MAC)

    @Volatile var listening: Boolean = false

    suspend fun load() {
        stored = repository.load()
    }

    val config: AlexaConfigDto get() = stored.config

    val enabled: Boolean get() = stored.config.enabled

    val identity: BridgeIdentity get() = BridgeIdentity(stored.mac)

    fun device(id: Int): AlexaDeviceDto? = stored.config.devices.firstOrNull { it.id == id }

    fun state(): AlexaStateDto = AlexaStateDto(stored.config, listening, port, identity.bridgeId)

    suspend fun save(config: AlexaConfigDto): AlexaStateDto = saveLock.withLock {
        val current = stored
        var next = current.nextDeviceId
        val devices = config.devices.map { device ->
            val name = device.name.trim()
            if (device.id in 1 until current.nextDeviceId) device.copy(name = name) else device.copy(id = next++, name = name)
        }
        val updated = current.copy(
            config = config.copy(bridgeName = config.bridgeName.trim(), devices = devices),
            nextDeviceId = next,
        )
        repository.save(updated)
        stored = updated
        state()
    }

    suspend fun remember(id: Int, request: AlexaStateRequest) {
        val device = device(id) ?: return
        if (request.isEmpty) return
        val previous = requested[id]?.takeIf { it.until > clock() }
        val switchingOff = request.on == false
        val color = if (switchingOff) null else colorSetting(device, request)
        requested[id] = RequestedState(
            on = request.on ?: previous?.on,
            brightness = request.brightness?.takeIf { !switchingOff } ?: previous?.brightness,
            color = color ?: previous?.color,
            until = clock() + REQUESTED_STATE_MILLIS,
        )
    }

    suspend fun lampState(device: AlexaDeviceDto): AlexaLampState {
        val reading = actualState(device)
        val pending = requested[device.id] ?: return reading
        if (pending.until <= clock()) {
            requested.remove(device.id, pending)
            return reading
        }
        val color = pending.color
        return AlexaLampState(
            on = pending.on ?: reading.on,
            brightness = pending.brightness ?: reading.brightness,
            xy = if (color == null || color.mode == AlexaColorMode.CT) reading.xy else color.xy,
            hueSaturation = if (color == null || color.mode == AlexaColorMode.CT) reading.hueSaturation else color.hueSaturation,
            mirek = color?.mirek ?: reading.mirek,
            colorMode = color?.mode ?: reading.colorMode,
        )
    }

    private suspend fun actualState(device: AlexaDeviceDto): AlexaLampState {
        val action = device.allActions.firstOrNull { it.type.hasState() }
        return action?.let { read(it) } ?: AlexaLampState(on = false, brightness = AlexaLimits.MIN_BRIGHTNESS)
    }

    private suspend fun colorSetting(device: AlexaDeviceDto, request: AlexaStateRequest): ColorSetting? {
        val xy = request.xy
        return when {
            xy != null -> ColorSetting(xy, null, null, AlexaColorMode.XY)
            request.hasHueSaturation -> {
                val hueSaturation = hueSaturation(device, request)
                ColorSetting(AlexaColors.xyOf(hueSaturation), hueSaturation, null, AlexaColorMode.HS)
            }
            request.mirek != null -> ColorSetting(null, null, request.mirek, AlexaColorMode.CT)
            else -> null
        }
    }

    private suspend fun hueSaturation(device: AlexaDeviceDto, request: AlexaStateRequest): HueSaturation {
        val current = lampState(device).reportedHueSaturation
        return HueSaturation(request.hue ?: current.hue, request.saturation ?: current.saturation)
    }

    suspend fun execute(id: Int, request: AlexaStateRequest): Boolean {
        val device = device(id) ?: return false
        return commands.withLock {
            log.info("Alexa command for {}: {}", device.name, request)
            val on = request.on
            var ok = true
            if (on != null) {
                val skip = on && request.hasSettings && actualState(device).on
                if (!skip) ok = runAll(device.actions(if (on) AlexaCommand.ON else AlexaCommand.OFF), ActionInput()) && ok
            }
            if (on != false) {
                request.brightness?.let {
                    ok = runAll(device.brightnessActions, ActionInput(percent = AlexaLimits.percentOf(it))) && ok
                }
                val xy = request.xy ?: if (request.hasHueSaturation) AlexaColors.xyOf(hueSaturation(device, request)) else null
                xy?.let { ok = runAll(device.colorActions, ActionInput(xy = it)) && ok }
                request.mirek?.let { ok = runAll(device.colorTemperatureActions, ActionInput(mirek = it)) && ok }
            }
            if (!ok) requested.remove(id)
            ok
        }
    }

    private suspend fun runAll(actions: List<AlexaActionDto>, input: ActionInput): Boolean {
        var ok = true
        actions.forEach { action ->
            try {
                log.info("Alexa action {} on {} (value={}, input={})", action.type, action.targetId, action.value, input)
                run(action, input)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                ok = false
                log.warn("Alexa action {} on {} failed: {}", action.type, action.targetId, error.message)
            }
        }
        return ok
    }

    private suspend fun run(action: AlexaActionDto, input: ActionInput) {
        val id = action.targetId
        when (action.type) {
            AlexaActionType.LIGHT_ON -> backend.setLight(id, LightCommandDto(on = true))
            AlexaActionType.LIGHT_OFF -> backend.setLight(id, LightCommandDto(on = false))
            AlexaActionType.LIGHT_BRIGHTNESS -> input.percent?.let { backend.setLight(id, LightCommandDto(brightness = it)) }
            AlexaActionType.LIGHT_COLOR -> input.xy?.let { backend.setLight(id, LightCommandDto(xy = it)) }
            AlexaActionType.LIGHT_COLOR_TEMPERATURE ->
                input.mirek?.let { backend.setLight(id, LightCommandDto(mirek = lightMirek(id, it))) }
            AlexaActionType.GROUP_ON -> backend.setGroup(id, LightCommandDto(on = true))
            AlexaActionType.GROUP_OFF -> backend.setGroup(id, LightCommandDto(on = false))
            AlexaActionType.GROUP_BRIGHTNESS -> input.percent?.let { backend.setGroup(id, LightCommandDto(brightness = it)) }
            AlexaActionType.GROUP_COLOR -> input.xy?.let { backend.setGroup(id, LightCommandDto(xy = it)) }
            AlexaActionType.GROUP_COLOR_TEMPERATURE -> input.mirek?.let {
                backend.setGroup(id, LightCommandDto(mirek = it.coerceIn(AlexaLimits.MIN_MIREK, AlexaLimits.MAX_MIREK)))
            }
            AlexaActionType.SCENE_RECALL -> backend.recallScene(id)
            AlexaActionType.VALVE_TARGET -> action.value?.let { backend.setTarget(id, it) }
            AlexaActionType.VALVE_MIN_OPENING ->
                (action.value ?: input.percent)?.let { backend.setMinOpening(id, Math.round(it).toInt()) }
        }
    }

    private suspend fun lightMirek(id: String, mirek: Int): Int {
        val capabilities = backend.snapshot().lights.firstOrNull { it.id == id }?.capabilities
        return mirek.coerceIn(capabilities?.mirekMin ?: AlexaLimits.MIN_MIREK, capabilities?.mirekMax ?: AlexaLimits.MAX_MIREK)
    }

    private suspend fun read(action: AlexaActionDto): AlexaLampState? = when (action.type) {
        AlexaActionType.LIGHT_ON, AlexaActionType.LIGHT_OFF, AlexaActionType.LIGHT_BRIGHTNESS,
        AlexaActionType.LIGHT_COLOR, AlexaActionType.LIGHT_COLOR_TEMPERATURE,
        -> backend.snapshot().lights.firstOrNull { it.id == action.targetId }?.let(::lightState)
        AlexaActionType.GROUP_ON, AlexaActionType.GROUP_OFF, AlexaActionType.GROUP_BRIGHTNESS,
        AlexaActionType.GROUP_COLOR, AlexaActionType.GROUP_COLOR_TEMPERATURE,
        -> backend.snapshot().groups.firstOrNull { it.id == action.targetId }
            ?.let { AlexaLampState(it.on, AlexaLimits.brightnessOf(it.brightness ?: FULL_PERCENT)) }
        AlexaActionType.VALVE_TARGET, AlexaActionType.VALVE_MIN_OPENING ->
            backend.valveStatus(action.targetId)
                ?.let { AlexaLampState(HeatingRules.isHeating(it), AlexaLimits.brightnessOf((it.minValvePercent ?: 0).toDouble())) }
        AlexaActionType.SCENE_RECALL -> null
    }

    private fun lightState(light: LightDto): AlexaLampState = AlexaLampState(
        on = light.on,
        brightness = AlexaLimits.brightnessOf(light.brightness ?: FULL_PERCENT),
        xy = light.xy,
        mirek = light.mirek,
        colorMode = when {
            light.mirek != null -> AlexaColorMode.CT
            light.xy != null -> AlexaColorMode.XY
            else -> null
        },
    )

    private fun AlexaActionType.hasState(): Boolean = this != AlexaActionType.SCENE_RECALL

    private companion object {
        const val DEFAULT_MAC = "02:00:00:00:00:01"
        const val FULL_PERCENT = 100.0
        const val REQUESTED_STATE_MILLIS = 30_000L
    }
}
