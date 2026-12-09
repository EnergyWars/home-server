package com.wafflehq.lightdeck.data.trv

import com.wafflehq.homeserver.shared.model.ValveDto
import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.data.connection.ConnectionMode
import com.wafflehq.lightdeck.data.connection.ControlRoute
import com.wafflehq.lightdeck.data.connection.ServerConnection
import com.wafflehq.lightdeck.domain.trv.TrvDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Thermostat(
    val device: TrvDevice,
    val onServer: Boolean,
    val onPhone: Boolean,
    val serverValve: ValveDto? = null,
) {
    val routes: Set<ControlRoute>
        get() = buildSet {
            if (onServer) add(ControlRoute.SERVER)
            if (onPhone) add(ControlRoute.DIRECT)
        }
}

data class ThermostatSources(val server: Boolean, val phone: Boolean)

class ThermostatDirectory(
    private val local: TrvSettingsRepository,
    private val api: HomeServerApi,
    modes: Flow<ConnectionMode>,
    servers: Flow<ServerConnection?>,
    scope: CoroutineScope,
) {
    private val serverValves = MutableStateFlow<List<ValveDto>?>(null)

    val sources: Flow<ThermostatSources> = combine(modes, servers) { mode, server ->
        ThermostatSources(server = mode != ConnectionMode.DIRECT && server != null, phone = mode != ConnectionMode.SERVER)
    }.distinctUntilChanged()

    val thermostats: StateFlow<List<Thermostat>> = combine(local.device, serverValves, sources) { device, valves, sources ->
        merge(device.takeIf { sources.phone }, if (sources.server) valves.orEmpty() else emptyList())
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    init {
        scope.launch {
            sources.map { it.server }.distinctUntilChanged().collect { server ->
                serverValves.value = null
                if (server) refresh()
            }
        }
    }

    val selected: StateFlow<Thermostat?> = combine(thermostats, local.selected) { list, address -> pick(list, address) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    suspend fun routesFor(address: String): Set<ControlRoute> =
        current().firstOrNull { it.device.address.equals(address, ignoreCase = true) }?.routes.orEmpty()

    suspend fun current(): List<Thermostat> {
        val sources = sources.first()
        if (sources.server && serverValves.value == null) refresh()
        return merge(local.device.first().takeIf { sources.phone }, if (sources.server) serverValves.value.orEmpty() else emptyList())
    }

    suspend fun selectedNow(): Thermostat? = pick(current(), local.selected.first())

    suspend fun select(address: String) = local.select(address)

    suspend fun refresh(): Boolean {
        if (!sources.first().server) return true
        return try {
            serverValves.value = api.valves()
            true
        } catch (error: ServerException) {
            false
        }
    }

    suspend fun roomTemperature(address: String): Double? {
        val linked = current().any { it.device.address.equals(address, ignoreCase = true) && it.serverValve?.externalSensor != null }
        if (!linked || !refresh()) return null
        return serverValves.value?.firstOrNull { it.address.equals(address, ignoreCase = true) }?.externalCelsius
    }

    fun update(valve: ValveDto) {
        serverValves.update { list ->
            val current = list.orEmpty()
            if (current.any { it.address.equals(valve.address, ignoreCase = true) }) {
                current.map { if (it.address.equals(valve.address, ignoreCase = true)) valve else it }
            } else {
                current + valve
            }
        }
    }

    fun drop(address: String) {
        serverValves.update { list -> list?.filterNot { it.address.equals(address, ignoreCase = true) } }
    }

    private fun pick(list: List<Thermostat>, address: String?): Thermostat? =
        list.firstOrNull { it.device.address.equals(address, ignoreCase = true) } ?: list.firstOrNull()

    private fun merge(phone: TrvDevice?, valves: List<ValveDto>): List<Thermostat> {
        val remote = valves.map { valve ->
            Thermostat(
                device = TrvDevice(valve.address, valve.name),
                onServer = true,
                onPhone = phone?.address.equals(valve.address, ignoreCase = true),
                serverValve = valve,
            )
        }
        val local = phone?.takeIf { device -> remote.none { it.device.address.equals(device.address, ignoreCase = true) } }
        return if (local == null) remote else listOf(Thermostat(local, onServer = false, onPhone = true)) + remote
    }
}
