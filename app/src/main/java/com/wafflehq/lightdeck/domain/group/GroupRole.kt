package com.wafflehq.lightdeck.domain.group

import com.wafflehq.lightdeck.domain.model.LightGroup

enum class GroupRole(private val keywords: List<String>) {
    CEILING(listOf("zimmerdecke", "ceiling", "deckenlampe", "deckenlicht")),
    DESK(listOf("schreibtisch", "desk")),
    ALL(listOf("alle lampen", "all lights"));

    fun matches(name: String): Boolean {
        val normalized = name.lowercase()
        return keywords.any { normalized.contains(it) }
    }

    companion object {
        fun of(name: String): GroupRole? = entries.firstOrNull { it.matches(name) }
    }
}

val LightGroup.role: GroupRole? get() = GroupRole.of(name)

fun List<LightGroup>.firstWithRole(role: GroupRole): LightGroup? = firstOrNull { it.role == role }

fun List<LightGroup>.orderedForDisplay(): List<LightGroup> =
    sortedBy { it.role?.ordinal ?: GroupRole.entries.size }
