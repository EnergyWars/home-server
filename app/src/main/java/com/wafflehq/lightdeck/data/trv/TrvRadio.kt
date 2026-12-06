package com.wafflehq.lightdeck.data.trv

import com.wafflehq.lightdeck.domain.trv.TrvAdvertisement
import kotlinx.coroutines.flow.Flow
import com.wafflehq.homeserver.core.valve.GattConnector

enum class TrvScanMode { DISCOVERY, MONITORING }

interface TrvRadio : GattConnector {
    fun scan(mode: TrvScanMode): Flow<TrvAdvertisement>

    suspend fun bond(address: String)
}
