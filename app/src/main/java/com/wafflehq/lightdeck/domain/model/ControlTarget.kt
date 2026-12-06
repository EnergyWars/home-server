package com.wafflehq.lightdeck.domain.model

sealed interface ControlTarget {
    val resourceId: String

    data class Group(override val resourceId: String) : ControlTarget

    data class SingleLight(override val resourceId: String) : ControlTarget
}

data class LightCommand(
    val on: Boolean? = null,
    val brightness: Float? = null,
    val color: LightColor? = null,
    val effect: LightEffect? = null,
) {
    val isEmpty: Boolean get() = on == null && brightness == null && color == null && effect == null

    fun mergedWith(newer: LightCommand): LightCommand = LightCommand(
        on = newer.on ?: on,
        brightness = newer.brightness ?: brightness,
        color = newer.color ?: color,
        effect = newer.effect ?: effect,
    )

    companion object {
        const val MIN_BRIGHTNESS = 1f
        const val MAX_BRIGHTNESS = 100f
    }
}
