package com.wafflehq.homeserver.server

import com.wafflehq.homeserver.server.alexa.AlexaService
import com.wafflehq.homeserver.server.alexa.HomeAlexaBackend
import com.wafflehq.homeserver.server.events.EventBus
import com.wafflehq.homeserver.server.config.ServerConfig
import com.wafflehq.homeserver.server.events.EventRecorder
import com.wafflehq.homeserver.server.heating.HeatingLockService
import com.wafflehq.homeserver.server.persistence.HeatingLockRepository
import com.wafflehq.homeserver.server.persistence.SensorHistoryRepository
import com.wafflehq.homeserver.server.persistence.SensorRepository
import com.wafflehq.homeserver.server.sensor.ExternalTemperatureFeeder
import com.wafflehq.homeserver.server.sensor.SensorService
import com.wafflehq.homeserver.server.history.HistoryService
import com.wafflehq.homeserver.server.hue.HueApiFactory
import com.wafflehq.homeserver.core.hue.HueBridgeClient
import com.wafflehq.homeserver.core.hue.HueDiscoveryClient
import com.wafflehq.homeserver.core.hue.HueEndpoint
import com.wafflehq.homeserver.core.hue.HueHttpClientFactory
import com.wafflehq.homeserver.core.hue.HuePairingClient
import com.wafflehq.homeserver.server.hue.HueService
import com.wafflehq.homeserver.server.persistence.AlexaRepository
import com.wafflehq.homeserver.server.persistence.Database
import com.wafflehq.homeserver.server.persistence.EventRepository
import com.wafflehq.homeserver.server.persistence.LightHistoryRepository
import com.wafflehq.homeserver.server.persistence.ValveHistoryRepository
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
import com.wafflehq.homeserver.server.persistence.VariableRepository
import com.wafflehq.homeserver.server.variables.VariableService
import kotlinx.coroutines.CoroutineScope
import java.time.Instant

fun buildComponents(
    database: Database,
    radio: BleRadio,
    apiToken: String,
    time: TimeSource = SystemTimeSource(),
    alexaPort: Int = ServerConfig.DEFAULT_ALEXA_PORT,
): ServerComponents {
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
    val valveRepository = ValveRepository(database, time)
    val sensorRepository = SensorRepository(database, time)
    val history = HistoryService(
        LightHistoryRepository(database),
        ValveHistoryRepository(database),
        valveRepository,
        settings,
        time,
        SensorHistoryRepository(database),
        sensorRepository,
    )
    val valves = ValveService(radio, ShellyValveClient(radio), valveRepository, settings, bus, time, history)
    val sensors = SensorService(radio, sensorRepository, bus, time, history)
    val sun = SunSchedule(settings)
    val conditions = ConditionEvaluator(LiveHomeState(hue, valves, sensors), sun, time)
    val heatingLocks = HeatingLockService(
        HeatingLockRepository(database, time),
        settings,
        valves,
        bus,
        time,
        conditions::result,
    )
    val engine = RoutineEngine(
        repository = routines,
        executor = HomeActionExecutor(hue, valves),
        conditions = conditions,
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
        history = history,
        sensors = sensors,
        heatingLocks = heatingLocks,
        temperatureFeeder = ExternalTemperatureFeeder(valves, sensors, bus, time),
        alexa = AlexaService(AlexaRepository(settings), HomeAlexaBackend(hue, valves), alexaPort),
        variables = VariableService(VariableRepository(settings), routines, heatingLocks, engine),
    )
}

suspend fun startServices(components: ServerComponents, scope: CoroutineScope) {
    components.variables.load()
    components.recorder.start(scope)
    components.history.start(scope, components.hue.snapshots)
    components.engine.start(scope)
    components.sensors.load()
    components.heatingLocks.start(scope)
    components.alexa.load()
    components.hue.start(scope)
    components.valves.start(scope)
    components.sensors.start(scope)
    components.temperatureFeeder.start(scope)
}

object HomeServerInfo {
    const val VERSION = "1.0.0"
}
