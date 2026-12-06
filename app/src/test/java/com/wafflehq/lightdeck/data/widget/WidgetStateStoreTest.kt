package com.wafflehq.lightdeck.data.widget

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.wafflehq.lightdeck.domain.group.GroupRole
import com.wafflehq.lightdeck.domain.history.ChangeOrigin
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.widget.WidgetConnection
import com.wafflehq.lightdeck.domain.widget.WidgetState
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.sampleSnapshot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetStateStoreTest {

    private val dataStore = FakePreferencesDataStore()
    private val store = WidgetStateStore(dataStore)

    @Test
    fun `fresh store knows nothing`() = runTest {
        assertEquals(WidgetState(), store.current(GroupRole.CEILING))
        assertEquals(listOf(GroupRole.CEILING, GroupRole.DESK), store.toggleRoles)
    }

    @Test
    fun `snapshots confirm the ceiling and desk groups and report changes`() = runTest {
        assertTrue(store.update(sampleSnapshot()))
        assertEquals(WidgetState(on = true, connection = WidgetConnection.CONNECTED), store.current(GroupRole.CEILING))
        assertEquals(WidgetState(on = false, connection = WidgetConnection.CONNECTED), store.current(GroupRole.DESK))
        assertFalse(store.update(sampleSnapshot()))

        assertTrue(store.update(HomeSnapshot.Empty))
        assertNull(store.current(GroupRole.CEILING).on)
        assertNull(store.current(GroupRole.DESK).on)
    }

    @Test
    fun `failures mark the connection offline or broken until the next snapshot`() = runTest {
        store.update(sampleSnapshot())

        assertTrue(store.markFailed(HueError.UNREACHABLE))
        assertFalse(store.markFailed(HueError.UNREACHABLE))
        assertEquals(WidgetConnection.OFFLINE, store.current(GroupRole.CEILING).connection)
        assertEquals(true, store.current(GroupRole.CEILING).on)

        assertTrue(store.markFailed(HueError.UNAUTHORIZED))
        assertEquals(WidgetConnection.ERROR, store.current(GroupRole.DESK).connection)

        assertTrue(store.update(sampleSnapshot()))
        assertEquals(WidgetConnection.CONNECTED, store.current(GroupRole.DESK).connection)
    }

    @Test
    fun `missing configuration forgets the light states`() = runTest {
        store.update(sampleSnapshot())

        assertTrue(store.markNotConfigured())
        assertFalse(store.markNotConfigured())
        assertEquals(WidgetState(connection = WidgetConnection.NOT_CONFIGURED), store.current(GroupRole.CEILING))
        assertEquals(WidgetState(connection = WidgetConnection.NOT_CONFIGURED), store.current(GroupRole.DESK))
    }

    @Test
    fun `unknown stored connection falls back to unknown`() = runTest {
        dataStore.edit { it[stringPreferencesKey("connection")] = "LEGACY" }
        assertEquals(WidgetConnection.UNKNOWN, store.current(GroupRole.CEILING).connection)
    }

    @Test
    fun `cooldowns are stored per role and cleared`() = runTest {
        store.setCooldown(GroupRole.CEILING, until = 5_000L, seconds = 3)

        assertEquals(WidgetState(cooldownUntil = 5_000L, cooldownSeconds = 3), store.current(GroupRole.CEILING))
        assertEquals(WidgetState(), store.current(GroupRole.DESK))

        store.clearCooldown(GroupRole.CEILING)
        assertEquals(WidgetState(), store.current(GroupRole.CEILING))
    }

    @Test
    fun `only expired cooldowns are cleaned up`() = runTest {
        store.setCooldown(GroupRole.CEILING, until = 1_000L, seconds = 1)
        store.setCooldown(GroupRole.DESK, until = 9_000L, seconds = 4)

        assertFalse(store.clearExpiredCooldowns(now = 999L))
        assertTrue(store.clearExpiredCooldowns(now = 1_000L))
        assertFalse(store.clearExpiredCooldowns(now = 1_000L))

        assertEquals(WidgetState(), store.current(GroupRole.CEILING))
        assertEquals(4, store.current(GroupRole.DESK).cooldownSeconds)
    }

    @Test
    fun `snapshot observer refreshes widgets only when something changed`() = runTest {
        var refreshes = 0
        val observer = WidgetSnapshotObserver(store) { refreshes++ }

        observer.onSnapshot(sampleSnapshot(), ChangeOrigin())
        observer.onSnapshot(sampleSnapshot(), ChangeOrigin())
        assertEquals(1, refreshes)

        observer.onSnapshotFailed(HueError.UNREACHABLE)
        observer.onSnapshotFailed(HueError.UNREACHABLE)
        assertEquals(2, refreshes)

        observer.onNotConfigured()
        observer.onNotConfigured()
        assertEquals(3, refreshes)
    }
}
