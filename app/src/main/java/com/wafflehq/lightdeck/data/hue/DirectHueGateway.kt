package com.wafflehq.lightdeck.data.hue

import com.wafflehq.homeserver.core.hue.HueBridgeClient
import com.wafflehq.homeserver.core.hue.HueController
import com.wafflehq.homeserver.core.hue.HueEndpoint
import com.wafflehq.homeserver.core.hue.HueHttpClientFactory
import com.wafflehq.homeserver.core.hue.HueSnapshotMapper
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.lightdeck.domain.model.BridgeConnection
import kotlinx.serialization.json.JsonObject
import java.time.Instant
import com.wafflehq.homeserver.core.hue.HueBridgeApi as BridgeResources

class DirectHueGateway(
    private val bridge: BridgeResources,
    private val mapper: HueSnapshotMapper = HueSnapshotMapper(),
    private val clock: () -> Instant = Instant::now,
) : HueGateway {
    @Volatile
    private var lastResources: List<JsonObject> = emptyList()

    private val controller = HueController(bridge, { lastResources.ifEmpty { fetch() } }, mapper)

    override suspend fun snapshot(): HomeSnapshotDto = mapper.map(fetch(), clock().toString())

    override suspend fun setLight(id: String, command: LightCommandDto) = controller.setLight(id, command)

    override suspend fun setGroup(id: String, command: LightCommandDto) = controller.setGroup(id, command)

    override suspend fun recallScene(id: String, brightness: Double?) = controller.recallScene(id, brightness)

    override suspend fun updateMotionSensor(id: String, settings: MotionSensorSettingsDto) =
        controller.updateMotionSensor(id, settings)

    private suspend fun fetch(): List<JsonObject> = bridge.resources().also { lastResources = it }

    companion object {
        fun create(connection: BridgeConnection, clients: HueHttpClientFactory): DirectHueGateway {
            val endpoint = HueEndpoint(connection.host)
            return DirectHueGateway(
                HueBridgeClient(endpoint, connection.appKey, clients.create(endpoint, connection.certificatePin)),
            )
        }
    }
}
