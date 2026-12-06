package com.wafflehq.lightdeck.data.hue

import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.lightdeck.data.api.HomeServerApi

class ServerHueGateway(private val api: HomeServerApi) : HueGateway {
    override suspend fun snapshot(): HomeSnapshotDto = api.snapshot()

    override suspend fun setLight(id: String, command: LightCommandDto) = api.setLight(id, command)

    override suspend fun setGroup(id: String, command: LightCommandDto) = api.setGroup(id, command)

    override suspend fun recallScene(id: String, brightness: Double?) = api.recallScene(id, brightness)

    override suspend fun updateMotionSensor(id: String, settings: MotionSensorSettingsDto) =
        api.updateMotionSensor(id, settings)
}
