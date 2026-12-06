package com.wafflehq.lightdeck.data.hue

import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto

interface HueGateway {
    suspend fun snapshot(): HomeSnapshotDto

    suspend fun setLight(id: String, command: LightCommandDto)

    suspend fun setGroup(id: String, command: LightCommandDto)

    suspend fun recallScene(id: String, brightness: Double? = null)

    suspend fun updateMotionSensor(id: String, settings: MotionSensorSettingsDto)
}
