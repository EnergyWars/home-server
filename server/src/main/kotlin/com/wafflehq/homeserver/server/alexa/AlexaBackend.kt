package com.wafflehq.homeserver.server.alexa

import com.wafflehq.homeserver.server.hue.HueService
import com.wafflehq.homeserver.server.valve.ValveService
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.ValveStatusDto

interface AlexaBackend {
    suspend fun snapshot(): HomeSnapshotDto

    fun valveStatus(address: String): ValveStatusDto?

    suspend fun setLight(id: String, command: LightCommandDto)

    suspend fun setGroup(id: String, command: LightCommandDto)

    suspend fun recallScene(id: String)

    suspend fun setTarget(address: String, celsius: Double)

    suspend fun setMinOpening(address: String, percent: Int)
}

class HomeAlexaBackend(private val hue: HueService, private val valves: ValveService) : AlexaBackend {
    override suspend fun snapshot(): HomeSnapshotDto = hue.snapshot()

    override fun valveStatus(address: String): ValveStatusDto? = valves.status(address.uppercase())

    override suspend fun setLight(id: String, command: LightCommandDto) = hue.setLight(id, command)

    override suspend fun setGroup(id: String, command: LightCommandDto) = hue.setGroup(id, command)

    override suspend fun recallScene(id: String) = hue.recallScene(id)

    override suspend fun setTarget(address: String, celsius: Double) {
        valves.setTarget(address.uppercase(), celsius)
    }

    override suspend fun setMinOpening(address: String, percent: Int) {
        valves.setMinOpening(address.uppercase(), percent)
    }
}
