package com.wafflehq.homeserver.shared.util

import java.time.LocalTime

object TimeOfDay {
    private val PATTERN = Regex("^([01]\\d|2[0-3]):([0-5]\\d)$")

    fun parse(text: String): LocalTime? {
        val match = PATTERN.matchEntire(text.trim()) ?: return null
        return LocalTime.of(match.groupValues[1].toInt(), match.groupValues[2].toInt())
    }

    fun format(time: LocalTime): String = "%02d:%02d".format(time.hour, time.minute)

    fun isWithin(time: LocalTime, from: LocalTime, to: LocalTime): Boolean = when {
        from == to -> true
        from < to -> time >= from && time < to
        else -> time >= from || time < to
    }
}
