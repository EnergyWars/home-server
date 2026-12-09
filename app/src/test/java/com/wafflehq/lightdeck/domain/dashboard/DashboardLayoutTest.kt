package com.wafflehq.lightdeck.domain.dashboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class DashboardLayoutTest {

    @Test
    fun `default layout shows all cards`() {
        assertEquals(
            listOf(DashboardCard.CLIMATE, DashboardCard.WINDOWS, DashboardCard.LIGHTS, DashboardCard.VALVE),
            DashboardLayout().visibleCards,
        )
    }

    @Test
    fun `cards move up and down`() {
        val layout = DashboardLayout()

        assertEquals(DashboardCard.LIGHTS, layout.moveUp(DashboardCard.LIGHTS).entries[1].card)
        assertEquals(DashboardCard.WINDOWS, layout.moveUp(DashboardCard.LIGHTS).entries[2].card)
        assertEquals(DashboardCard.CLIMATE, layout.moveDown(DashboardCard.CLIMATE).entries[1].card)
    }

    @Test
    fun `moving beyond the ends changes nothing`() {
        val layout = DashboardLayout()

        assertSame(layout, layout.moveUp(DashboardCard.CLIMATE))
        assertSame(layout, layout.moveDown(DashboardCard.VALVE))
    }

    @Test
    fun `hidden cards are not visible`() {
        val layout = DashboardLayout().withVisibility(DashboardCard.LIGHTS, false)

        assertEquals(listOf(DashboardCard.CLIMATE, DashboardCard.WINDOWS, DashboardCard.VALVE), layout.visibleCards)
        assertEquals(DashboardLayout(), layout.withVisibility(DashboardCard.LIGHTS, true))
    }

    @Test
    fun `encoding round trips order and visibility`() {
        val layout = DashboardLayout().moveDown(DashboardCard.CLIMATE).withVisibility(DashboardCard.VALVE, false)

        assertEquals(layout, DashboardLayout.decode(layout.encode()))
    }

    @Test
    fun `decoding repairs missing broken and duplicate entries`() {
        val decoded = DashboardLayout.decode("VALVE:hidden,UNKNOWN,LIGHTS,LIGHTS:hidden,")

        assertEquals(
            listOf(
                DashboardEntry(DashboardCard.VALVE, false),
                DashboardEntry(DashboardCard.LIGHTS, true),
                DashboardEntry(DashboardCard.CLIMATE, true),
                DashboardEntry(DashboardCard.WINDOWS, true),
            ),
            decoded.entries,
        )
    }

    @Test
    fun `missing value decodes to the default`() {
        assertEquals(DashboardLayout(), DashboardLayout.decode(null))
    }

    @Test
    fun `single items can be hidden and shown again`() {
        val key = DashboardItem.room("desk")
        val hidden = DashboardLayout().withItem(key, false)

        assertEquals(false, hidden.isShown(key))
        assertEquals(true, hidden.isShown(DashboardItem.room("ceiling")))
        assertEquals(DashboardLayout(), hidden.withItem(key, true))
    }

    @Test
    fun `hidden items survive encoding together with the card order`() {
        val layout = DashboardLayout().moveDown(DashboardCard.CLIMATE)
            .withItem(DashboardItem.window("C0:00:00:00:00:03"), false)
            .withItem(DashboardItem.ALL_LIGHTS, false)

        assertEquals(layout, DashboardLayout.decode(layout.encode()))
    }

    @Test
    fun `layouts without items still decode`() {
        assertEquals(emptySet<String>(), DashboardLayout.decode("LIGHTS,CLIMATE").hiddenItems)
        assertEquals(true, DashboardLayout().isShown(DashboardCard.LIGHTS))
    }
}
