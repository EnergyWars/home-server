package com.wafflehq.lightdeck.domain.model

enum class GroupKind { ROOM, ZONE }

data class LightGroup(
    val id: String,
    val groupedLightId: String,
    val name: String,
    val kind: GroupKind,
    val lightIds: List<String>,
    val isOn: Boolean,
    val brightness: Float,
    val color: LightColor?,
)
