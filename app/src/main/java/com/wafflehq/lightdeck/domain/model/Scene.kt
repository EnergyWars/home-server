package com.wafflehq.lightdeck.domain.model

data class Scene(
    val id: String,
    val name: String,
    val groupId: String,
    val isActive: Boolean,
    val previewColor: LightColor?,
    val previewBrightness: Float?,
)
