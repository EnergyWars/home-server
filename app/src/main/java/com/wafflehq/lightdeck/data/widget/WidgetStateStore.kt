package com.wafflehq.lightdeck.data.widget

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wafflehq.lightdeck.data.history.SnapshotObserver
import com.wafflehq.lightdeck.domain.group.GroupRole
import com.wafflehq.lightdeck.domain.group.firstWithRole
import com.wafflehq.lightdeck.domain.history.ChangeOrigin
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.widget.WidgetConnection
import com.wafflehq.lightdeck.domain.widget.WidgetState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.widgetDataStore by preferencesDataStore(name = "widgets")

fun interface WidgetRefresher {
    suspend fun refresh()
}

class WidgetStateStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.widgetDataStore)

    val toggleRoles = listOf(GroupRole.CEILING, GroupRole.DESK)

    fun observe(role: GroupRole): Flow<WidgetState> =
        dataStore.data.map { prefs ->
            WidgetState(
                on = prefs[onKey(role)],
                connection = prefs[ConnectionKey]
                    ?.let { name -> WidgetConnection.entries.firstOrNull { it.name == name } }
                    ?: WidgetConnection.UNKNOWN,
                cooldownUntil = prefs[cooldownUntilKey(role)] ?: 0L,
                cooldownSeconds = prefs[cooldownSecondsKey(role)] ?: 0,
            )
        }.distinctUntilChanged()

    suspend fun current(role: GroupRole): WidgetState = observe(role).first()

    suspend fun update(snapshot: HomeSnapshot): Boolean = editChanged { prefs ->
        var changed = prefs.setConnection(WidgetConnection.CONNECTED)
        toggleRoles.forEach { role ->
            changed = prefs.setOrRemove(onKey(role), snapshot.groups.firstWithRole(role)?.isOn) || changed
        }
        changed
    }

    suspend fun markFailed(error: HueError): Boolean = editChanged { prefs ->
        prefs.setConnection(if (error == HueError.UNREACHABLE) WidgetConnection.OFFLINE else WidgetConnection.ERROR)
    }

    suspend fun markNotConfigured(): Boolean = editChanged { prefs ->
        var changed = prefs.setConnection(WidgetConnection.NOT_CONFIGURED)
        toggleRoles.forEach { role -> changed = prefs.setOrRemove(onKey(role), null) || changed }
        changed
    }

    suspend fun setCooldown(role: GroupRole, until: Long, seconds: Int) {
        dataStore.edit { prefs ->
            prefs[cooldownUntilKey(role)] = until
            prefs[cooldownSecondsKey(role)] = seconds
        }
    }

    suspend fun clearCooldown(role: GroupRole) {
        dataStore.edit { prefs ->
            prefs.remove(cooldownUntilKey(role))
            prefs.remove(cooldownSecondsKey(role))
        }
    }

    suspend fun clearExpiredCooldowns(now: Long): Boolean = editChanged { prefs ->
        var changed = false
        toggleRoles.forEach { role ->
            val until = prefs[cooldownUntilKey(role)]
            if (until != null && until <= now) {
                prefs.remove(cooldownUntilKey(role))
                prefs.remove(cooldownSecondsKey(role))
                changed = true
            }
        }
        changed
    }

    private suspend fun editChanged(block: (MutablePreferences) -> Boolean): Boolean {
        var changed = false
        dataStore.edit { prefs -> changed = block(prefs) }
        return changed
    }

    private fun MutablePreferences.setConnection(connection: WidgetConnection): Boolean {
        if (this[ConnectionKey] == connection.name) return false
        this[ConnectionKey] = connection.name
        return true
    }

    private fun <T> MutablePreferences.setOrRemove(key: Preferences.Key<T>, value: T?): Boolean {
        if (this[key] == value) return false
        if (value == null) remove(key) else this[key] = value
        return true
    }

    private fun onKey(role: GroupRole) = booleanPreferencesKey("on_" + role.name)

    private fun cooldownUntilKey(role: GroupRole) = longPreferencesKey("cooldown_until_" + role.name)

    private fun cooldownSecondsKey(role: GroupRole) = intPreferencesKey("cooldown_seconds_" + role.name)

    private companion object {
        val ConnectionKey = stringPreferencesKey("connection")
    }
}

class WidgetSnapshotObserver(
    private val store: WidgetStateStore,
    private val refresher: WidgetRefresher,
) : SnapshotObserver {
    override suspend fun onSnapshot(snapshot: HomeSnapshot, origin: ChangeOrigin) {
        if (store.update(snapshot)) refresher.refresh()
    }

    override suspend fun onSnapshotFailed(error: HueError) {
        if (store.markFailed(error)) refresher.refresh()
    }

    override suspend fun onNotConfigured() {
        if (store.markNotConfigured()) refresher.refresh()
    }
}
