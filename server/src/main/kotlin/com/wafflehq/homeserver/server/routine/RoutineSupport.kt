package com.wafflehq.homeserver.server.routine

import com.wafflehq.homeserver.server.TimeSource
import com.wafflehq.homeserver.server.hue.HueService
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.server.valve.ValveService
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.shared.routine.ActionDto
import com.wafflehq.homeserver.shared.routine.Comparison
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.DayPhase
import com.wafflehq.homeserver.shared.routine.DayPhaseCondition
import com.wafflehq.homeserver.shared.routine.DelayAction
import com.wafflehq.homeserver.shared.routine.LightAction
import com.wafflehq.homeserver.shared.routine.LightLevelCondition
import com.wafflehq.homeserver.shared.routine.LightStateCondition
import com.wafflehq.homeserver.shared.routine.MotionSensorAction
import com.wafflehq.homeserver.shared.routine.MotionStateCondition
import com.wafflehq.homeserver.shared.routine.SceneAction
import com.wafflehq.homeserver.shared.routine.TargetType
import com.wafflehq.homeserver.shared.routine.TemperatureCondition
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import com.wafflehq.homeserver.shared.routine.TimeWindowCondition
import com.wafflehq.homeserver.shared.routine.ValveBoostAction
import com.wafflehq.homeserver.shared.routine.ValveBoostStopAction
import com.wafflehq.homeserver.shared.routine.ValveLockAction
import com.wafflehq.homeserver.shared.routine.ValvePositionAction
import com.wafflehq.homeserver.shared.routine.ValveTargetAction
import com.wafflehq.homeserver.shared.routine.ValveThermostatAction
import com.wafflehq.homeserver.shared.routine.Weekday
import com.wafflehq.homeserver.shared.routine.WeekdayCondition
import com.wafflehq.homeserver.shared.util.TimeOfDay
import com.wafflehq.lib.astronomy.SunCalculator
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

interface ActionExecutor {
    suspend fun execute(action: ActionDto)
}

interface HomeStateView {
    suspend fun snapshot(): HomeSnapshotDto

    fun valveStatus(address: String): ValveStatusDto?
}

class LiveHomeState(private val hue: HueService, private val valves: ValveService) : HomeStateView {
    override suspend fun snapshot(): HomeSnapshotDto = hue.snapshot()

    override fun valveStatus(address: String): ValveStatusDto? = valves.status(address.uppercase())
}

class HomeActionExecutor(private val hue: HueService, private val valves: ValveService) : ActionExecutor {
    override suspend fun execute(action: ActionDto) {
        when (action) {
            is LightAction -> when (action.targetType) {
                TargetType.LIGHT -> hue.setLight(action.targetId, action.command)
                TargetType.GROUP -> hue.setGroup(action.targetId, action.command)
            }
            is SceneAction -> hue.recallScene(action.sceneId, action.brightness, action.transitionMs)
            is ValveTargetAction -> valves.setTarget(action.address, action.celsius)
            is ValveBoostAction -> valves.startBoost(action.address, action.durationSeconds)
            is ValveBoostStopAction -> valves.stopBoost(action.address)
            is ValvePositionAction -> valves.setPosition(action.address, action.percent)
            is ValveThermostatAction -> valves.resumeThermostat(action.address)
            is ValveLockAction -> valves.setChildLock(action.address, action.locked)
            is MotionSensorAction -> hue.updateMotionSensor(action.sensorId, MotionSensorSettingsDto(enabled = action.enabled))
            is DelayAction -> Unit
        }
    }
}

data class SunTimesLocal(val sunrise: LocalTime, val sunset: LocalTime)

class SunSchedule(private val settings: SettingsRepository) {
    suspend fun times(date: LocalDate, zone: ZoneId): SunTimesLocal? {
        val server = settings.serverSettings()
        val latitude = server.latitude ?: return null
        val longitude = server.longitude ?: return null
        val times = SunCalculator.calculate(date, latitude, longitude, zone)
        val sunrise = times.sunrise ?: return null
        val sunset = times.sunset ?: return null
        return SunTimesLocal(sunrise.truncatedTo(ChronoUnit.MINUTES), sunset.truncatedTo(ChronoUnit.MINUTES))
    }
}

class ConditionEvaluator(
    private val state: HomeStateView,
    private val sun: SunSchedule,
    private val time: TimeSource,
) {
    suspend fun allMet(conditions: List<ConditionDto>): Boolean = conditions.all { isMet(it) }

    suspend fun isMet(condition: ConditionDto): Boolean {
        val now = time.localNow()
        return when (condition) {
            is TimeWindowCondition -> {
                val from = TimeOfDay.parse(condition.from) ?: return false
                val to = TimeOfDay.parse(condition.to) ?: return false
                TimeOfDay.isWithin(now.toLocalTime(), from, to)
            }
            is WeekdayCondition -> now.weekday() in condition.days
            is DayPhaseCondition -> {
                val times = sun.times(now.toLocalDate(), now.zone) ?: return false
                val time = now.toLocalTime()
                val daylight = time >= times.sunrise && time < times.sunset
                if (condition.phase == DayPhase.DAYLIGHT) daylight else !daylight
            }
            is LightLevelCondition -> {
                val lux = state.snapshot().motionSensors.firstOrNull { it.lightLevelId == condition.sensorId || it.id == condition.sensorId }
                    ?.lightLevelLux ?: return false
                compare(lux, condition.comparison, condition.lux)
            }
            is LightStateCondition -> {
                val snapshot = state.snapshot()
                val on = when (condition.targetType) {
                    TargetType.LIGHT -> snapshot.lights.firstOrNull { it.id == condition.targetId }?.on
                    TargetType.GROUP -> snapshot.groups.firstOrNull { it.id == condition.targetId }?.on
                } ?: return false
                on == condition.on
            }
            is MotionStateCondition -> {
                val motion = state.snapshot().motionSensors.firstOrNull { it.id == condition.sensorId }?.motion ?: return false
                motion == condition.motion
            }
            is TemperatureCondition -> {
                val celsius = temperature(condition.source, condition.sourceId) ?: return false
                compare(celsius, condition.comparison, condition.celsius)
            }
        }
    }

    private suspend fun temperature(source: TemperatureSource, id: String): Double? = when (source) {
        TemperatureSource.HUE_SENSOR -> state.snapshot().motionSensors
            .firstOrNull { it.temperatureId == id || it.id == id }?.temperatureCelsius
        TemperatureSource.VALVE -> state.valveStatus(id)?.currentCelsius
    }

    companion object {
        fun compare(value: Double, comparison: Comparison, threshold: Double): Boolean = when (comparison) {
            Comparison.BELOW -> value < threshold
            Comparison.ABOVE -> value > threshold
        }
    }
}

fun ZonedDateTime.weekday(): Weekday = Weekday.fromIsoNumber(dayOfWeek.value)

