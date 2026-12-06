package com.wafflehq.lightdeck.domain.history

import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.domain.model.Light
import kotlin.math.roundToInt

data class LightEvent(
    val lightId: String,
    val lightName: String,
    val timestamp: Long,
    val level: Int,
    val source: ChangeSource = ChangeSource.UNKNOWN,
) {
    val isOn: Boolean get() = level > 0

    companion object {
        const val OFF = 0
        const val MAX_LEVEL = 100
    }
}

fun Light.level(): Int =
    if (isOn) brightness.roundToInt().coerceIn(1, LightEvent.MAX_LEVEL) else LightEvent.OFF

object LightEventDetector {
    fun changes(
        previous: Map<String, LightEvent>,
        snapshot: HomeSnapshot,
        now: Long,
        lastObservedAt: Long? = null,
        origin: ChangeOrigin = ChangeOrigin(),
    ): List<LightEvent> {
        val source = ChangeSourceClassifier.classify(snapshot, now, lastObservedAt, origin)
        return snapshot.lights.mapNotNull { light ->
            val level = light.level()
            val last = previous[light.id]
            when {
                last == null -> LightEvent(light.id, light.name, now, level, ChangeSource.UNKNOWN)
                last.level != level -> LightEvent(light.id, light.name, now, level, source)
                else -> null
            }
        }
    }
}
