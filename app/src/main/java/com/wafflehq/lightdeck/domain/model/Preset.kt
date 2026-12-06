package com.wafflehq.lightdeck.domain.model

data class Preset(
    val id: Long,
    val name: String,
    val groupId: String,
    val brightness: Int,
    val color: LightColor?,
    val sortOrder: Int,
) {
    fun toCommand(): LightCommand = LightCommand(on = true, brightness = brightness.toFloat(), color = color)

    companion object {
        const val NEW_ID = 0L
    }
}
