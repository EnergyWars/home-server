package com.wafflehq.homeserver.server

import com.wafflehq.homeserver.server.alexa.AlexaService
import com.wafflehq.homeserver.server.events.EventBus
import com.wafflehq.homeserver.server.heating.HeatingLockService
import com.wafflehq.homeserver.server.sensor.ExternalTemperatureFeeder
import com.wafflehq.homeserver.server.sensor.SensorService
import com.wafflehq.homeserver.server.events.EventRecorder
import com.wafflehq.homeserver.server.history.HistoryService
import com.wafflehq.homeserver.server.hue.HueService
import com.wafflehq.homeserver.server.persistence.EventRepository
import com.wafflehq.homeserver.server.persistence.RoutineRepository
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.server.routine.RoutineEngine
import com.wafflehq.homeserver.server.routine.SunSchedule
import com.wafflehq.homeserver.server.valve.ValveService
import com.wafflehq.homeserver.server.variables.VariableService
import java.time.Instant

class ServerComponents(
    val apiToken: String,
    val version: String,
    val startedAt: Instant,
    val time: TimeSource,
    val settings: SettingsRepository,
    val routines: RoutineRepository,
    val events: EventRepository,
    val bus: EventBus,
    val recorder: EventRecorder,
    val hue: HueService,
    val valves: ValveService,
    val engine: RoutineEngine,
    val sun: SunSchedule,
    val history: HistoryService,
    val sensors: SensorService,
    val heatingLocks: HeatingLockService,
    val temperatureFeeder: ExternalTemperatureFeeder,
    val alexa: AlexaService,
    val variables: VariableService,
)
