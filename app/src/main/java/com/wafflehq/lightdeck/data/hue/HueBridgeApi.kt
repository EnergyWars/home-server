package com.wafflehq.lightdeck.data.hue

import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.MotionSensorSettingsDto
import com.wafflehq.lightdeck.domain.model.ControlTarget
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.domain.model.LightColor
import com.wafflehq.lightdeck.domain.model.LightCommand
import com.wafflehq.homeserver.shared.model.XyColor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

interface HueBridgeApi {
    suspend fun fetchSnapshot(): HomeSnapshot

    suspend fun control(target: ControlTarget, command: LightCommand)

    suspend fun recallScene(sceneId: String)

    suspend fun setMotionEnabled(motionId: String, enabled: Boolean)
}

interface HueBridgeApiSource {
    val apis: Flow<HueBridgeApi?>

    suspend fun current(): HueBridgeApi? = apis.first()
}

class GatewayHueBridgeApi(
    val gateway: HueGateway,
    private val mapper: DomainSnapshotMapper = DomainSnapshotMapper(),
) : HueBridgeApi {
    override suspend fun fetchSnapshot(): HomeSnapshot = mapper.map(gateway.snapshot())

    override suspend fun control(target: ControlTarget, command: LightCommand) = when (target) {
        is ControlTarget.Group -> gateway.setGroup(target.resourceId, command.toDto())
        is ControlTarget.SingleLight -> gateway.setLight(target.resourceId, command.toDto())
    }

    override suspend fun recallScene(sceneId: String) = gateway.recallScene(sceneId)

    override suspend fun setMotionEnabled(motionId: String, enabled: Boolean) =
        gateway.updateMotionSensor(motionId, MotionSensorSettingsDto(enabled = enabled))
}

fun LightCommand.toDto(): LightCommandDto {
    val color = color
    return LightCommandDto(
        on = on,
        brightness = brightness?.coerceIn(LightCommand.MIN_BRIGHTNESS, LightCommand.MAX_BRIGHTNESS)?.toDouble(),
        mirek = (color as? LightColor.Temperature)?.mirek,
        xy = (color as? LightColor.Xy)?.let { XyColor(it.x, it.y) },
        effect = effect?.apiValue,
    )
}
