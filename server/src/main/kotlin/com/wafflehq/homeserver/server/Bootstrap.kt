package com.wafflehq.homeserver.server

import com.wafflehq.homeserver.server.events.EventBus
import com.wafflehq.homeserver.server.events.EventRecorder
import com.wafflehq.homeserver.server.hue.HueApiFactory
import com.wafflehq.homeserver.core.hue.HueBridgeClient
import com.wafflehq.homeserver.core.hue.HueDiscoveryClient
import com.wafflehq.homeserver.core.hue.HueEndpoint
import com.wafflehq.homeserver.core.hue.HueHttpClientFactory
import com.wafflehq.homeserver.core.hue.HuePairingClient
import com.wafflehq.homeserver.server.hue.HueService
import com.wafflehq.homeserver.server.persistence.Database
import com.wafflehq.homeserver.server.persistence.EventRepository
import com.wafflehq.homeserver.server.persistence.RoutineRepository
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.server.persistence.ValveRepository
import com.wafflehq.homeserver.server.routine.ConditionEvaluator
import com.wafflehq.homeserver.server.routine.HomeActionExecutor
import com.wafflehq.homeserver.server.routine.LiveHomeState
import com.wafflehq.homeserver.server.routine.RoutineEngine
import com.wafflehq.homeserver.server.routine.SunSchedule
import com.wafflehq.homeserver.core.valve.BleRadio
import com.wafflehq.homeserver.core.valve.ShellyValveClient
import com.wafflehq.homeserver.server.valve.ValveService
import kotlinx.coroutines.CoroutineScope
import java.time.Instant

fun buildComponents(database: Database, radio: BleRadio, apiToken: String, time: TimeSource = SystemTimeSource()): ServerComponents {
    val settings = SettingsRepository(database)
    val routines = RoutineRepository(database, time)
    val events = EventRepository(database)
    val bus = EventBus()
    val httpFactory = HueHttpClientFactory()
    val hue = HueService(
        settings = settings,
        apiFactory = HueApiFactory { bridge, onPin ->
            val endpoint = HueEndpoint(bridge.host)
            HueBridgeClient(endpoint, bridge.appKey, httpFactory.create(endpoint, bridge.pin, onPin))
        },
        pairing = HuePairingClient(httpFactory),
        discovery = HueDiscoveryClient(HueHttpClientFactory.defaultClient()),
        bus = bus,
        time = time,
    )
    val valves = ValveService(radio, ShellyValveClient(radio), ValveRepository(database, time), settings, bus, time)
    val sun = SunSchedule(settings)
    val engine = RoutineEngine(
        repository = routines,
        executor = HomeActionExecutor(hue, valves),
        conditions = ConditionEvaluator(LiveHomeState(hue, valves), sun, time),
        sun = sun,
        bus = bus,
        time = time,
    )
    return ServerComponents(
        apiToken = apiToken,
        version = HomeServerInfo.VERSION,
        startedAt = Instant.now(),
        time = time,
        settings = settings,
        routines = routines,
        events = events,
        bus = bus,
        recorder = EventRecorder(bus, events, settings, time),
        hue = hue,
        valves = valves,
        engine = engine,
        sun = sun,
    )
}

suspend fun startServices(components: ServerComponents, scope: CoroutineScope) {
    components.recorder.start(scope)
    components.engine.start(scope)
    components.hue.start(scope)
    components.valves.start(scope)
}

object HomeServerInfo {
    const val VERSION = "1.0.0"
}
