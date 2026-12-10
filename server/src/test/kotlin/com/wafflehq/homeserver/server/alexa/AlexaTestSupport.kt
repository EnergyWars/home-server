package com.wafflehq.homeserver.server.alexa

import com.wafflehq.homeserver.server.persistence.AlexaRepository
import com.wafflehq.homeserver.server.persistence.SettingsRepository
import com.wafflehq.homeserver.server.testutil.migratedDatabase
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.ValveStatusDto

class FakeAlexaBackend : AlexaBackend {
    var snapshotValue = HomeSnapshotDto()
    val valveStatuses = mutableMapOf<String, ValveStatusDto>()
    val calls = mutableListOf<String>()
    var failOn: String? = null

    private fun record(call: String) {
        calls += call
        if (failOn != null && call.startsWith(failOn!!)) throw IllegalStateException("failed")
    }

    override suspend fun snapshot(): HomeSnapshotDto = snapshotValue

    override fun valveStatus(address: String): ValveStatusDto? = valveStatuses[address]

    override suspend fun setLight(id: String, command: LightCommandDto) = record("light $id ${describe(command)}")

    override suspend fun setGroup(id: String, command: LightCommandDto) = record("group $id ${describe(command)}")

    private fun describe(command: LightCommandDto): String =
        "on=${command.on} bri=${command.brightness}" +
            (command.xy?.let { " xy=${it.x},${it.y}" } ?: "") +
            (command.mirek?.let { " ct=$it" } ?: "")

    override suspend fun recallScene(id: String) = record("scene $id")

    override suspend fun setTarget(address: String, celsius: Double) = record("target $address $celsius")

    override suspend fun setMinOpening(address: String, percent: Int) = record("opening $address $percent")
}

fun newAlexaService(backend: AlexaBackend, port: Int = 80, clock: () -> Long = System::currentTimeMillis): AlexaService =
    AlexaService(AlexaRepository(SettingsRepository(migratedDatabase())), backend, port, clock)
