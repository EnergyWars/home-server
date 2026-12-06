package com.wafflehq.lightdeck.domain.history

import com.wafflehq.lightdeck.domain.model.HomeSnapshot

enum class ChangeSource { APP, WIDGET, SWITCH, MOTION, EXTERNAL, UNKNOWN }

data class ChangeOrigin(val appCommandAt: Long? = null, val widgetCommandAt: Long? = null)

object ChangeSourceClassifier {
    const val MAX_WINDOW_MILLIS = 20 * 60 * 1000L
    const val SLACK_MILLIS = 3_000L

    fun classify(snapshot: HomeSnapshot, now: Long, lastObservedAt: Long?, origin: ChangeOrigin): ChangeSource {
        val windowStart = maxOf(lastObservedAt ?: Long.MIN_VALUE, now - MAX_WINDOW_MILLIS) - SLACK_MILLIS
        fun recent(at: Long?) = at != null && at >= windowStart
        return when {
            recent(origin.widgetCommandAt) -> ChangeSource.WIDGET
            recent(origin.appCommandAt) -> ChangeSource.APP
            recent(snapshot.lastButtonPressAt) -> ChangeSource.SWITCH
            recent(snapshot.lastMotionAt) -> ChangeSource.MOTION
            else -> ChangeSource.EXTERNAL
        }
    }
}
