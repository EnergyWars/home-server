package com.wafflehq.lightdeck.domain.trv

import com.wafflehq.lightdeck.testutil.trvAdvertisement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrvCandidatesTest {

    @Test
    fun `unrelated devices are ignored`() {
        val result = TrvCandidates.merge(emptyList(), trvAdvertisement(name = "Headphones", shelly = false))

        assertTrue(result.isEmpty())
        assertTrue(TrvCandidates.merge(emptyList(), trvAdvertisement(name = null, shelly = false)).isEmpty())
    }

    @Test
    fun `thermostats are listed before other shelly devices`() {
        val button = TrvCandidates.merge(emptyList(), trvAdvertisement(address = "1", name = "SBBT-002C"))
        val result = TrvCandidates.merge(button, trvAdvertisement(address = "2", name = "Shelly BLU TRV", shelly = false))

        assertEquals(listOf("2", "1"), result.map { it.address })
        assertEquals(listOf(true, false), result.map { it.isThermostat })
    }

    @Test
    fun `repeated advertisements update the entry and keep a known name`() {
        val first = TrvCandidates.merge(emptyList(), trvAdvertisement(rssi = -80))
        val result = TrvCandidates.merge(first, trvAdvertisement(name = null, shelly = false, rssi = -40))

        assertEquals(listOf(TrvCandidate(result.single().address, "SBTR-001AEU", -40, true)), result)
    }
}
