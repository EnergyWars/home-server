package com.wafflehq.lightdeck.data.trv

import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.core.valve.ValveError


interface TrvStatusListener {
    suspend fun onStatus(status: ValveStatusDto)

    suspend fun onRoomTemperature(celsius: Double?) {}

    suspend fun onFailure(error: ValveError)

    suspend fun onBattery(percent: Int)

    suspend fun onDeviceChanged()

    suspend fun onRemoved()

    object None : TrvStatusListener {
        override suspend fun onStatus(status: ValveStatusDto) = Unit

        override suspend fun onFailure(error: ValveError) = Unit

        override suspend fun onBattery(percent: Int) = Unit

        override suspend fun onDeviceChanged() = Unit

        override suspend fun onRemoved() = Unit
    }
}
