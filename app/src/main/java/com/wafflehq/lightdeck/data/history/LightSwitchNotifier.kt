package com.wafflehq.lightdeck.data.history

import com.wafflehq.lightdeck.domain.history.LightEvent

fun interface LightSwitchNotifier {
    fun notify(switches: List<LightEvent>)

    companion object {
        val None = LightSwitchNotifier { }
    }
}
