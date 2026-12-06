package com.wafflehq.lightdeck.ui.events

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle
import java.util.Locale

object EventTime {
    private const val MISSING = "–"

    fun format(iso: String?, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        if (iso == null) return MISSING
        return try {
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT, FormatStyle.MEDIUM)
                .withLocale(locale)
                .format(Instant.parse(iso).atZone(zone))
        } catch (_: DateTimeParseException) {
            iso
        }
    }
}
