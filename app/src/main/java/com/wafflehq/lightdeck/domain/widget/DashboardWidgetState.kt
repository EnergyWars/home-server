package com.wafflehq.lightdeck.domain.widget

import kotlinx.serialization.Serializable

@Serializable
data class WidgetRoom(val id: String, val name: String, val on: Boolean)

@Serializable
data class WidgetClimate(val key: String, val name: String, val temperature: Double?, val humidity: Int?)

data class DashboardWidgetState(
    val rooms: List<WidgetRoom> = emptyList(),
    val lightsOn: Boolean? = null,
    val climates: List<WidgetClimate> = emptyList(),
    val valvePercent: Int? = null,
    val updatedAt: Long = 0L,
)
