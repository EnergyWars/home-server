package com.wafflehq.lightdeck.data.connection

import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.lightdeck.data.hue.HueGateway

class RoutedHueGateway(
    private val routes: Map<ControlRoute, HueGateway>,
    private val state: RouteState,
) : HueGateway {
    override suspend fun snapshot(): HomeSnapshotDto = state.call(routes) { it.snapshot() }

    override suspend fun setLight(id: String, command: LightCommandDto) = state.call(routes) { it.setLight(id, command) }

    override suspend fun setGroup(id: String, command: LightCommandDto) = state.call(routes) { it.setGroup(id, command) }

    override suspend fun recallScene(id: String, brightness: Double?) = state.call(routes) { it.recallScene(id, brightness) }

    override suspend fun updateMotionSensor(id: String, settings: MotionSensorSettingsDto) =
        state.call(routes) { it.updateMotionSensor(id, settings) }
}
