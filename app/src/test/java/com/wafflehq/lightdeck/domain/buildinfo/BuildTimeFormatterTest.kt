package com.wafflehq.lightdeck.domain.buildinfo

import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class BuildTimeFormatterTest {

    private val utc = ZoneId.of("UTC")
    private val epochMillis = 1_796_390_400_000L

    @Test
    fun formatsGermanLocale() {
        val result = BuildTimeFormatter.format(epochMillis, Locale.GERMANY, utc)
        assert(result.contains("04.12.2026")) { result }
        assert(result.contains("13:20")) { result }
    }

    @Test
    fun formatsEnglishLocale() {
        val result = BuildTimeFormatter.format(epochMillis, Locale.US, utc)
        assert(result.contains("Dec 4, 2026")) { result }
    }

    @Test
    fun respectsTimeZone() {
        val utcResult = BuildTimeFormatter.format(epochMillis, Locale.GERMANY, utc)
        val tokyoResult = BuildTimeFormatter.format(epochMillis, Locale.GERMANY, ZoneId.of("Asia/Tokyo"))
        assertNotEquals(utcResult, tokyoResult)
    }

    @Test
    fun epochZeroIsFormatted() {
        assertEquals(
            BuildTimeFormatter.format(0L, Locale.GERMANY, utc),
            BuildTimeFormatter.format(0L, Locale.GERMANY, utc)
        )
        assert(BuildTimeFormatter.format(0L, Locale.GERMANY, utc).contains("1970"))
    }
}
