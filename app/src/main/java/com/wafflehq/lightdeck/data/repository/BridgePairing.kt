package com.wafflehq.lightdeck.data.repository

import com.wafflehq.homeserver.core.hue.HueDiscoveryClient
import com.wafflehq.homeserver.core.hue.HuePairingClient

import com.wafflehq.lightdeck.data.settings.BridgeSettingsRepository
import com.wafflehq.lightdeck.domain.model.BridgeConnection
import com.wafflehq.lightdeck.domain.model.BridgeInfo
import com.wafflehq.lightdeck.domain.model.DiscoveredBridge

interface BridgePairing {
    suspend fun discover(): List<DiscoveredBridge>

    suspend fun inspect(host: String): BridgeInfo

    suspend fun pair(info: BridgeInfo): BridgeConnection

    suspend fun connectWithKey(info: BridgeInfo, appKey: String): BridgeConnection

    suspend fun disconnect()
}

class BridgePairingService(
    private val pairingClient: HuePairingClient,
    private val discoveryClient: HueDiscoveryClient,
    private val settings: BridgeSettingsRepository,
    private val deviceType: String = DEFAULT_DEVICE_TYPE,
) : BridgePairing {

    override suspend fun discover(): List<DiscoveredBridge> =
        discoveryClient.discover().map { DiscoveredBridge(it.id, it.host) }

    override suspend fun inspect(host: String): BridgeInfo {
        val info = pairingClient.fetchInfo(host, pin = null)
        return BridgeInfo(info.host, info.bridgeId, info.name, info.pin)
    }

    override suspend fun pair(info: BridgeInfo): BridgeConnection {
        val credentials = pairingClient.createAppKey(info.host, info.certificatePin, deviceType)
        return store(info, credentials.appKey)
    }

    override suspend fun connectWithKey(info: BridgeInfo, appKey: String): BridgeConnection {
        val key = appKey.trim()
        pairingClient.verifyAppKey(info.host, info.certificatePin, key)
        return store(info, key)
    }

    override suspend fun disconnect() = settings.clear()

    private suspend fun store(info: BridgeInfo, appKey: String): BridgeConnection {
        val connection = BridgeConnection(
            host = info.host,
            appKey = appKey,
            certificatePin = info.certificatePin,
            bridgeId = info.bridgeId,
            bridgeName = info.name,
        )
        settings.save(connection)
        return connection
    }

    companion object {
        const val DEFAULT_DEVICE_TYPE = "lightdeck#android"
    }
}
