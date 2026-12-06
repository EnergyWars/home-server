package com.wafflehq.lightdeck.ui.events

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.util.Locale

class EventTimeTest {
    @Test
    fun `formats iso timestamps`() {
        val text = EventTime.format("2026-12-05T10:15:30Z", ZoneOffset.UTC, Locale.GERMANY)

        assertTrue(text, text.contains("10:15:30") && text.contains("05.12.26"))
    }

    @Test
    fun `missing and invalid timestamps`() {
        assertEquals("–", EventTime.format(null))
        assertEquals("yesterday", EventTime.format("yesterday"))
    }
}
