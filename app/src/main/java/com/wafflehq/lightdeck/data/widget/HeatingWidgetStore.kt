package com.wafflehq.lightdeck.data.widget

import androidx.datastore.preferences.core.intPreferencesKey
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.core.valve.ValveError
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wafflehq.lightdeck.domain.widget.HeatingWidgetState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.heatingWidgetDataStore by preferencesDataStore(name = "heating_widget")

class HeatingWidgetStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.heatingWidgetDataStore)

    val state: Flow<HeatingWidgetState> = dataStore.data.map { it.toState() }.distinctUntilChanged()

    suspend fun current(): HeatingWidgetState = state.first()

    suspend fun recordStatus(status: ValveStatusDto, now: Long) {
        dataStore.edit { prefs ->
            prefs.setOrRemove(CurrentKey, status.currentCelsius)
            prefs.setOrRemove(TargetKey, status.targetCelsius)
            prefs[BoostKey] = status.boostActive
            val minimum = status.minValvePercent
            if (minimum == null) prefs.remove(MinValveKey) else prefs[MinValveKey] = minimum
            prefs[ThermostatEnabledKey] = status.thermostatEnabled
            val valve = status.valvePercent
            if (valve == null) prefs.remove(ValvePercentKey) else prefs[ValvePercentKey] = valve
            prefs[UpdatedAtKey] = now
            prefs.remove(FailureKey)
        }
    }

    suspend fun recordRoomTemperature(celsius: Double?) {
        dataStore.edit { it.setOrRemove(RoomKey, celsius) }
    }

    suspend fun recordFailure(error: ValveError) {
        dataStore.edit { it[FailureKey] = error.name }
    }

    suspend fun recordBattery(percent: Int) {
        dataStore.edit { it[BatteryKey] = percent }
    }

    suspend fun requestTarget(celsius: Double): Long = request {
        it.remove(PendingStageKey)
        it[PendingTargetKey] = celsius
    }

    suspend fun requestStage(level: Int): Long = request {
        it.remove(PendingTargetKey)
        it.remove(PendingBoostKey)
        it[PendingStageKey] = level
    }

    suspend fun requestBoost(active: Boolean): Long = request { it[PendingBoostKey] = active }

    suspend fun completeCommand(revision: Long) {
        dataStore.edit { prefs ->
            if ((prefs[RevisionKey] ?: 0L) == revision) {
                prefs.remove(PendingTargetKey)
                prefs.remove(PendingBoostKey)
                prefs.remove(PendingStageKey)
            }
        }
    }

    suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private suspend fun request(change: (MutablePreferences) -> Unit): Long {
        var revision = 0L
        dataStore.edit { prefs ->
            revision = (prefs[RevisionKey] ?: 0L) + 1
            prefs[RevisionKey] = revision
            change(prefs)
        }
        return revision
    }

    private fun Preferences.toState() = HeatingWidgetState(
        currentCelsius = this[CurrentKey],
        targetCelsius = this[TargetKey],
        boostActive = this[BoostKey] ?: false,
        failure = this[FailureKey]?.let { name -> ValveError.entries.firstOrNull { it.name == name } },
        updatedAt = this[UpdatedAtKey] ?: 0L,
        pendingTarget = this[PendingTargetKey],
        pendingBoost = this[PendingBoostKey],
        revision = this[RevisionKey] ?: 0L,
        minValvePercent = this[MinValveKey],
        thermostatEnabled = this[ThermostatEnabledKey] ?: true,
        batteryPercent = this[BatteryKey],
        roomCelsius = this[RoomKey],
        pendingStage = this[PendingStageKey],
        valvePercent = this[ValvePercentKey],
    )

    private fun MutablePreferences.setOrRemove(key: Preferences.Key<Double>, value: Double?) {
        if (value == null) remove(key) else this[key] = value
    }

    private companion object {
        val CurrentKey = doublePreferencesKey("current")
        val TargetKey = doublePreferencesKey("target")
        val BoostKey = booleanPreferencesKey("boost")
        val FailureKey = stringPreferencesKey("failure")
        val UpdatedAtKey = longPreferencesKey("updated_at")
        val PendingTargetKey = doublePreferencesKey("pending_target")
        val PendingBoostKey = booleanPreferencesKey("pending_boost")
        val RevisionKey = longPreferencesKey("revision")
        val MinValveKey = intPreferencesKey("min_valve")
        val ThermostatEnabledKey = booleanPreferencesKey("thermostat_enabled")
        val BatteryKey = intPreferencesKey("battery")
        val RoomKey = doublePreferencesKey("room")
        val PendingStageKey = intPreferencesKey("pending_stage")
        val ValvePercentKey = intPreferencesKey("valve_percent")
    }
}
