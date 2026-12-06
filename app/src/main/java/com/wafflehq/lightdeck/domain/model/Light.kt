package com.wafflehq.lightdeck.domain.model

data class Light(
    val id: String,
    val name: String,
    val isOn: Boolean,
    val brightness: Float,
    val color: LightColor?,
    val capabilities: LightCapabilities,
    val effect: LightEffect = LightEffect.NONE,
)

data class LightCapabilities(
    val dimmable: Boolean,
    val mirekRange: IntRange?,
    val supportsColor: Boolean,
    val effects: List<LightEffect>,
) {
    val supportsTemperature: Boolean get() = mirekRange != null

    companion object {
        val OnOffOnly = LightCapabilities(dimmable = false, mirekRange = null, supportsColor = false, effects = emptyList())
    }
}
