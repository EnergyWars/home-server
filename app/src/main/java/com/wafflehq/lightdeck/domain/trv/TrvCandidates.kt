package com.wafflehq.lightdeck.domain.trv

import com.wafflehq.homeserver.core.valve.ValveCandidates

data class TrvCandidate(val address: String, val name: String?, val rssi: Int?, val isThermostat: Boolean)

object TrvCandidates {
    fun merge(current: List<TrvCandidate>, advertisement: TrvAdvertisement): List<TrvCandidate> {
        val existing = current.firstOrNull { it.address == advertisement.address }
        val name = advertisement.name ?: existing?.name
        val thermostat = ValveCandidates.isValveName(name)
        if (existing == null && !thermostat && !advertisement.hasShellyManufacturerData) return current
        val candidate = TrvCandidate(advertisement.address, name, advertisement.rssi, thermostat)
        val updated = if (existing == null) {
            current + candidate
        } else {
            current.map { if (it.address == candidate.address) candidate else it }
        }
        return updated.sortedByDescending { it.isThermostat }
    }
}
