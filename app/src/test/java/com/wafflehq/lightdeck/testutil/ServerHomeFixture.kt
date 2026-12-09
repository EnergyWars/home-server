package com.wafflehq.lightdeck.testutil

import com.wafflehq.lightdeck.data.connection.ConnectionMode
import com.wafflehq.lightdeck.data.connection.HueRouting
import com.wafflehq.lightdeck.data.connection.RouteState
import com.wafflehq.lightdeck.data.connection.ServerConnection
import com.wafflehq.lightdeck.data.history.SnapshotObserver
import com.wafflehq.lightdeck.data.hue.ServerHueGateway
import com.wafflehq.lightdeck.data.repository.HomeDataRepository
import com.wafflehq.lightdeck.data.repository.HomeRepository
import com.wafflehq.lightdeck.data.sensor.SensorRegistry
import com.wafflehq.lightdeck.data.trv.ThermostatDirectory
import com.wafflehq.lightdeck.data.trv.TrvSettingsRepository
import com.wafflehq.lightdeck.domain.model.BridgeConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrl

val TestServerConnection = ServerConnection("http://pi:8080/".toHttpUrl(), "t".repeat(24))

class ServerHomeFixture(
    val api: FakeHomeServerApi = FakeHomeServerApi(),
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
    mode: ConnectionMode = ConnectionMode.SERVER,
    server: ServerConnection? = TestServerConnection,
    bridge: BridgeConnection? = null,
) {
    val modes = MutableStateFlow(mode)
    val servers = MutableStateFlow(server)
    val bridges = MutableStateFlow(bridge)
    val routeState = RouteState()
    val trv = TrvSettingsRepository(FakePreferencesDataStore())
    val routing = HueRouting(modes, servers, bridges, { ServerHueGateway(api) }, { error("direct gateway not available") }, routeState)
    val home = HomeRepository(routing, presetRepository(), scope, SnapshotObserver.None, { 0L }) { 0L }
    val directory = ThermostatDirectory(trv, api, modes, servers, scope)
    val sensors = SensorRegistry(FakePreferencesDataStore())
    val data = HomeDataRepository(home, directory, api, scope, sensors)
}
