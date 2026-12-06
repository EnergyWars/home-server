package com.wafflehq.lightdeck.domain.model

data class BridgeConnection(
    val host: String,
    val appKey: String,
    val certificatePin: String?,
    val bridgeId: String?,
    val bridgeName: String?,
)

data class BridgeInfo(
    val host: String,
    val bridgeId: String,
    val name: String,
    val certificatePin: String?,
)

data class DiscoveredBridge(
    val id: String,
    val host: String,
)
