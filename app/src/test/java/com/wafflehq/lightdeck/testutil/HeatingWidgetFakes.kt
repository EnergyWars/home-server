package com.wafflehq.lightdeck.testutil

import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.lightdeck.data.trv.TrvStatusListener
import com.wafflehq.lightdeck.data.widget.HeatingWidgetHost
import com.wafflehq.lightdeck.data.widget.HeatingWorkScheduler

class FakeHeatingHost : HeatingWidgetHost {
    var refreshes = 0
    var placed = true
    var onRefresh: suspend () -> Unit = {}

    override suspend fun refresh() {
        refreshes++
        onRefresh()
    }

    override suspend fun anyPlaced(): Boolean = placed
}

class FakeHeatingScheduler : HeatingWorkScheduler {
    val calls = mutableListOf<String>()

    override fun send() {
        calls += "send"
    }

    override fun refresh() {
        calls += "refresh"
    }

    override fun schedulePeriodic() {
        calls += "periodic"
    }
}

class RecordingTrvListener : TrvStatusListener {
    val events = mutableListOf<String>()

    override suspend fun onStatus(status: ValveStatusDto) {
        events += "status:${status.targetCelsius}"
    }

    override suspend fun onFailure(error: ValveError) {
        events += "failure:$error"
    }

    override suspend fun onBattery(percent: Int) {
        events += "battery:$percent"
    }

    override suspend fun onDeviceChanged() {
        events += "changed"
    }

    override suspend fun onRemoved() {
        events += "removed"
    }
}
