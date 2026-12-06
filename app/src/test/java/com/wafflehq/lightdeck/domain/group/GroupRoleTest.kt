package com.wafflehq.lightdeck.domain.group

import com.wafflehq.lightdeck.testutil.group
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GroupRoleTest {

    @Test
    fun `german and english names resolve to roles`() {
        assertEquals(GroupRole.CEILING, GroupRole.of("Zimmerdecke"))
        assertEquals(GroupRole.CEILING, GroupRole.of("Ceiling"))
        assertEquals(GroupRole.DESK, GroupRole.of("Schreibtischlampe"))
        assertEquals(GroupRole.DESK, GroupRole.of("Desk lamp"))
        assertEquals(GroupRole.ALL, GroupRole.of("Alle Lampen"))
        assertNull(GroupRole.of("Küche"))
        assertNull(GroupRole.of("Bettdecke"))
    }

    @Test
    fun `groups are ordered ceiling desk all then the rest keeping their order`() {
        val groups = listOf(
            group("k", "Küche", emptyList()),
            group("a", "Alle Lampen", emptyList()),
            group("d", "Schreibtischlampe", emptyList()),
            group("b", "Bad", emptyList()),
            group("c", "Zimmerdecke", emptyList()),
        )

        assertEquals(listOf("c", "d", "a", "k", "b"), groups.orderedForDisplay().map { it.id })
        assertEquals("c", groups.firstWithRole(GroupRole.CEILING)?.id)
        assertNull(groups.take(2).firstWithRole(GroupRole.DESK))
    }
}
