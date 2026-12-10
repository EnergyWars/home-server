package com.wafflehq.lightdeck.data.trv

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wafflehq.homeserver.core.sensor.SensorParsers
import com.wafflehq.homeserver.core.valve.BleAdvertisement
import com.wafflehq.homeserver.core.valve.ValveCandidates
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.shared.heating.ConditionResult
import com.wafflehq.homeserver.shared.heating.HeatingLockEvaluator
import com.wafflehq.homeserver.shared.heating.HeatingRequest
import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.model.HeatingLockStatusDto
import com.wafflehq.homeserver.shared.model.SensorReadingDto
import com.wafflehq.homeserver.shared.routine.BrightnessCondition
import com.wafflehq.homeserver.shared.routine.Comparison
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.ConditionGroup
import com.wafflehq.homeserver.shared.routine.ConditionLogic
import com.wafflehq.homeserver.shared.routine.ContactCondition
import com.wafflehq.homeserver.shared.routine.HumidityCondition
import com.wafflehq.homeserver.shared.routine.LightLevelCondition
import com.wafflehq.homeserver.shared.routine.MotionStateCondition
import com.wafflehq.homeserver.shared.routine.TemperatureCondition
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import com.wafflehq.homeserver.shared.routine.TimeWindowCondition
import com.wafflehq.homeserver.shared.routine.Weekday
import com.wafflehq.homeserver.shared.routine.WeekdayCondition
import com.wafflehq.homeserver.shared.util.ApiJson
import com.wafflehq.homeserver.shared.util.TimeOfDay
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.domain.trv.TrvAdvertisement
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import java.time.LocalDateTime

private val Context.heatingLockDataStore: DataStore<Preferences> by preferencesDataStore(name = "heating_locks")

data class CachedHeatingLocks(val locks: List<HeatingLockDto> = emptyList(), val activeIds: Set<String> = emptySet()) {
    fun active(address: String): List<HeatingLockDto> =
        HeatingLockStatusDto(locks.filter { it.id in activeIds }).locksFor(address)
}

class HeatingLockCache(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.heatingLockDataStore)

    suspend fun load(): CachedHeatingLocks {
        val prefs = dataStore.data.first()
        val locks = prefs[LOCKS_KEY]
            ?.let { runCatching { ApiJson.decodeFromString(serializer, it) }.getOrNull() }
            .orEmpty()
        return CachedHeatingLocks(locks, prefs[ACTIVE_KEY].orEmpty())
    }

    suspend fun save(cached: CachedHeatingLocks) {
        if (load() == cached) return
        dataStore.edit {
            it[LOCKS_KEY] = ApiJson.encodeToString(serializer, cached.locks)
            it[ACTIVE_KEY] = cached.activeIds
        }
    }

    private companion object {
        val LOCKS_KEY = stringPreferencesKey("locks")
        val ACTIVE_KEY = stringSetPreferencesKey("active")
        val serializer = ListSerializer(HeatingLockDto.serializer())
    }
}

interface HeatingLocks {
    suspend fun active(address: String): List<String>

    suspend fun check(address: String, request: HeatingRequest)

    object None : HeatingLocks {
        override suspend fun active(address: String): List<String> = emptyList()

        override suspend fun check(address: String, request: HeatingRequest) = Unit
    }
}

internal fun TrvAdvertisement.toBle() =
    BleAdvertisement(address, name, rssi, manufacturerData.keys, serviceData, manufacturerData)

class SyncedHeatingLocks(
    private val api: HomeServerApi,
    private val cache: HeatingLockCache,
    private val radio: TrvRadio,
    private val now: () -> LocalDateTime = LocalDateTime::now,
    private val scanMillis: Long = SCAN_MILLIS,
) : HeatingLocks {

    override suspend fun active(address: String): List<String> = try {
        sync().active(address).map { it.name }
    } catch (error: ServerException) {
        if (error.code == ServerException.NOT_CONNECTED) emptyList() else cache.load().active(address).map { it.name }
    }

    override suspend fun check(address: String, request: HeatingRequest) {
        if (!request.heats) return
        val locked = try {
            sync().active(address)
        } catch (error: ServerException) {
            if (error.code == ServerException.NOT_CONNECTED) emptyList() else evaluateOffline(address)
        }
        if (locked.isNotEmpty()) throw ValveException(ValveError.LOCKED, locked.joinToString { it.name })
    }

    private suspend fun sync(): CachedHeatingLocks {
        val status = api.heatingLockStatus()
        return CachedHeatingLocks(api.heatingLocks(), status.active.map { it.id }.toSet()).also { cache.save(it) }
    }

    private suspend fun evaluateOffline(address: String): List<HeatingLockDto> {
        val cached = cache.load()
        val locks = cached.locks.filter { it.enabled && it.appliesTo(address) }
        if (locks.isEmpty()) return emptyList()
        val readings = listen(ConditionLogic.leaves(locks.flatMap { it.conditions }).mapNotNull(::sensorAddress).toSet())
        return locks.filter { lock ->
            val wasActive = lock.id in cached.activeIds
            HeatingLockEvaluator.isTriggered(lock) { condition ->
                val result = evaluate(condition, readings)
                if (result == ConditionResult.UNKNOWN && wasActive) ConditionResult.MET else result
            }
        }
    }

    private suspend fun listen(addresses: Set<String>): Map<String, SensorReadingDto> {
        val readings = HashMap<String, SensorReadingDto>()
        if (addresses.isEmpty()) return readings
        try {
            withTimeoutOrNull(scanMillis) {
                radio.scan(TrvScanMode.DISCOVERY)
                    .takeWhile { advertisement ->
                        val address = advertisement.address.uppercase()
                        if (address in addresses) {
                            SensorParsers.identify(advertisement.toBle())?.let { frame ->
                                readings[address] = (readings[address] ?: SensorReadingDto()).mergedWith(frame.reading)
                            }
                        }
                        !readings.keys.containsAll(addresses)
                    }
                    .collect {}
            }
        } catch (_: ValveException) {
            return readings
        }
        return readings
    }

    private fun sensorAddress(condition: ConditionDto): String? = when (condition) {
        is ContactCondition -> condition.sensorId
        is HumidityCondition -> condition.sensorId
        is BrightnessCondition -> condition.sensorId
        is MotionStateCondition -> condition.sensorId
        is LightLevelCondition -> condition.sensorId
        is TemperatureCondition -> condition.sourceId.takeIf { condition.source == TemperatureSource.BLE_SENSOR }
        else -> null
    }?.let(ValveCandidates::normalizeAddress)

    private fun evaluate(condition: ConditionDto, readings: Map<String, SensorReadingDto>): ConditionResult {
        if (condition is ConditionGroup) return ConditionLogic.evaluate(condition) { evaluate(it, readings) }
        val time = now()
        val reading = sensorAddress(condition)?.let { readings[it] }
        val met: Boolean? = when (condition) {
            is TimeWindowCondition -> {
                val from = TimeOfDay.parse(condition.from)
                val to = TimeOfDay.parse(condition.to)
                from != null && to != null && TimeOfDay.isWithin(time.toLocalTime(), from, to)
            }
            is WeekdayCondition -> Weekday.fromIsoNumber(time.dayOfWeek.value) in condition.days
            is ContactCondition -> reading?.contactOpen?.let { it == condition.open }
            is HumidityCondition -> reading?.humidity?.let { compare(it.toDouble(), condition.comparison, condition.percent.toDouble()) }
            is BrightnessCondition -> reading?.brightness?.let { it == condition.brightness }
            is MotionStateCondition -> reading?.motion?.let { it == condition.motion }
            is LightLevelCondition -> reading?.lux?.let { compare(it, condition.comparison, condition.lux) }
            is TemperatureCondition -> reading?.temperature?.let { compare(it, condition.comparison, condition.celsius) }
            else -> null
        }
        return when (met) {
            true -> ConditionResult.MET
            false -> ConditionResult.NOT_MET
            null -> ConditionResult.UNKNOWN
        }
    }

    private fun compare(value: Double, comparison: Comparison, threshold: Double): Boolean =
        if (comparison == Comparison.BELOW) value < threshold else value > threshold

    private companion object {
        const val SCAN_MILLIS = 4_000L
    }
}
