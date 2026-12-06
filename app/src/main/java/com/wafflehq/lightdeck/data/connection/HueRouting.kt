package com.wafflehq.lightdeck.data.connection

import com.wafflehq.lightdeck.data.hue.DomainSnapshotMapper
import com.wafflehq.lightdeck.data.hue.GatewayHueBridgeApi
import com.wafflehq.lightdeck.data.hue.HueBridgeApi
import com.wafflehq.lightdeck.data.hue.HueBridgeApiSource
import com.wafflehq.lightdeck.data.hue.HueGateway
import com.wafflehq.lightdeck.domain.model.BridgeConnection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

class HueRouting(
    modes: Flow<ConnectionMode>,
    servers: Flow<ServerConnection?>,
    bridges: Flow<BridgeConnection?>,
    private val serverGateway: () -> HueGateway,
    private val directGateway: (BridgeConnection) -> HueGateway,
    val state: RouteState,
    private val mapper: DomainSnapshotMapper = DomainSnapshotMapper(),
) : HueBridgeApiSource {

    override val apis: Flow<HueBridgeApi?> = combine(
        modes.distinctUntilChanged(),
        servers.distinctUntilChanged(),
        bridges.distinctUntilChanged(),
    ) { mode, server, bridge ->
        val routes = buildMap {
            if (mode != ConnectionMode.DIRECT && server != null) put(ControlRoute.SERVER, serverGateway())
            if (mode != ConnectionMode.SERVER && bridge != null) put(ControlRoute.DIRECT, directGateway(bridge))
        }
        if (routes.isEmpty()) null else GatewayHueBridgeApi(RoutedHueGateway(routes, state), mapper)
    }
}
