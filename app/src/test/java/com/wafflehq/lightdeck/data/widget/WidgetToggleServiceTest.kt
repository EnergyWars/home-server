package com.wafflehq.lightdeck.data.widget

import com.wafflehq.lightdeck.testutil.sampleSnapshot
import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.lightdeck.domain.group.GroupRole
import com.wafflehq.lightdeck.domain.model.ControlTarget
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.model.LightCommand
import com.wafflehq.lightdeck.testutil.Ceiling
import com.wafflehq.lightdeck.testutil.Desk
import com.wafflehq.lightdeck.testutil.FakeApiFactory
import com.wafflehq.lightdeck.testutil.FakeHueApi
import com.wafflehq.lightdeck.testutil.RecordingSnapshotObserver
import com.wafflehq.lightdeck.testutil.SampleConnection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetToggleServiceTest {

    private val observer = RecordingSnapshotObserver()

    private fun service(api: FakeHueApi = FakeHueApi()) =
        WidgetToggleService(FakeApiFactory(api).source(MutableStateFlow(SampleConnection)), observer) { 42L }

    @Test
    fun `toggling switches the group and records the widget as source`() = runTest {
        val api = FakeHueApi()
        val service = service(api)

        assertEquals(ToggleResult.Toggled(false), service.toggle(GroupRole.CEILING))
        assertEquals(ToggleResult.Toggled(true), service.toggle(GroupRole.DESK))

        assertEquals(
            listOf(
                ControlTarget.Group(Ceiling.groupedLightId) to LightCommand(on = false),
                ControlTarget.Group(Desk.groupedLightId) to LightCommand(on = true),
            ),
            api.commands,
        )
        assertEquals(listOf(null, 42L, null, 42L), observer.snapshots.map { it.second.widgetCommandAt })
        assertFalse(observer.snapshots[1].first.groups.first { it.id == Ceiling.id }.isOn)
        assertTrue(observer.failures.isEmpty())
    }

    @Test
    fun `a room or all lights can be toggled`() = runTest {
        val api = FakeHueApi()
        val service = service(api)

        assertEquals(ToggleResult.Toggled(false), service.toggleGroup(null))
        assertEquals(ToggleResult.Toggled(true), service.toggleGroup(Desk.id))
        assertEquals(ToggleResult.GroupMissing, service.toggleGroup("unknown"))

        assertEquals(
            listOf(
                ControlTarget.Group("home") to LightCommand(on = false),
                ControlTarget.Group(Desk.groupedLightId) to LightCommand(on = true),
            ),
            api.commands,
        )
    }

    @Test
    fun `all lights fall back to the rooms without a home group`() = runTest {
        val api = FakeHueApi(sampleSnapshot().copy(homeGroupedLightId = null))

        service(api).toggleGroup(null)

        assertEquals(
            listOf(Ceiling, Desk).map { ControlTarget.Group(it.groupedLightId) to LightCommand(on = false) },
            api.commands,
        )
    }

    @Test
    fun `missing configuration is reported to the observer`() = runTest {
        val service = WidgetToggleService(FakeApiFactory().source(MutableStateFlow(null)), observer)

        assertEquals(ToggleResult.NotConfigured, service.toggle(GroupRole.DESK))
        assertEquals(1, observer.notConfigured)
    }

    @Test
    fun `missing group is reported without sending a command`() = runTest {
        val api = FakeHueApi(HomeSnapshot.Empty)

        assertEquals(ToggleResult.GroupMissing, service(api).toggle(GroupRole.DESK))
        assertTrue(api.commands.isEmpty())
        assertEquals(1, observer.snapshots.size)
    }

    @Test
    fun `failed status fetch marks the state as unconfirmed with its error`() = runTest {
        val api = FakeHueApi().apply { fetchError = HueException.Unauthorized() }

        assertEquals(ToggleResult.Failed(HueError.UNAUTHORIZED), service(api).toggle(GroupRole.CEILING))
        assertEquals(listOf(HueError.UNAUTHORIZED), observer.failures)
        assertTrue(observer.snapshots.isEmpty())
    }

    @Test
    fun `unreachable bridge during the command marks widgets offline`() = runTest {
        val api = FakeHueApi().apply { commandError = HueException.Unreachable(RuntimeException()) }

        assertEquals(ToggleResult.Failed(HueError.UNREACHABLE), service(api).toggle(GroupRole.CEILING))
        assertEquals(listOf(HueError.UNREACHABLE), observer.failures)
        assertEquals(1, observer.snapshots.size)
    }

    @Test
    fun `rejected command keeps the freshly confirmed state`() = runTest {
        val api = FakeHueApi().apply { commandError = HueException.Api("rejected") }

        assertEquals(ToggleResult.Failed(HueError.API), service(api).toggle(GroupRole.CEILING))
        assertTrue(observer.failures.isEmpty())
        assertEquals(1, observer.snapshots.size)
    }
}
