package com.wafflehq.homeserver.shared

import com.wafflehq.homeserver.shared.model.HistoryResolution
import com.wafflehq.homeserver.shared.model.LightHistoryDto
import com.wafflehq.homeserver.shared.model.LightHistoryReportDto
import com.wafflehq.homeserver.shared.model.ValveHistoryDto
import com.wafflehq.homeserver.shared.model.ValveHistoryReportDto
import com.wafflehq.homeserver.shared.util.ApiJson
import kotlin.test.Test
import kotlin.test.assertEquals

class HistoryModelsTest {

    private val lights = LightHistoryReportDto(
        from = 0,
        to = 7_200_000,
        resolution = HistoryResolution.HOUR,
        bucketStarts = listOf(0, 3_600_000),
        lights = listOf(
            LightHistoryDto("a", "Desk", 4_000_000, 2, listOf(3_600_000, 400_000)),
            LightHistoryDto("b", "Hall", 1_000, 1, listOf(1_000)),
        ),
    )

    @Test
    fun `light report sums totals and buckets`() {
        assertEquals(4_001_000, lights.totalOnMillis)
        assertEquals(listOf(3_601_000L, 400_000L), lights.bucketTotals())
    }

    @Test
    fun `history reports round trip`() {
        assertEquals(lights, ApiJson.decodeFromString(LightHistoryReportDto.serializer(), ApiJson.encodeToString(LightHistoryReportDto.serializer(), lights)))
        val valves = ValveHistoryReportDto(
            from = 0,
            to = 86_400_000,
            resolution = HistoryResolution.DAY,
            bucketStarts = listOf(0),
            valves = listOf(ValveHistoryDto("AA:BB:CC:DD:EE:FF", "Bad", 42.5, 80, 12, listOf(42.5)), ValveHistoryDto("11:22:33:44:55:66", "Flur", null, null, 0, listOf(null))),
        )
        assertEquals(valves, ApiJson.decodeFromString(ValveHistoryReportDto.serializer(), ApiJson.encodeToString(ValveHistoryReportDto.serializer(), valves)))
    }
}
