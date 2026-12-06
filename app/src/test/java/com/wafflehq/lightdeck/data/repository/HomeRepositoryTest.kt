package com.wafflehq.lightdeck.data.repository

import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.lightdeck.domain.model.BridgeConnection
import com.wafflehq.lightdeck.domain.model.ControlTarget
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.model.LightCommand
import com.wafflehq.lightdeck.testutil.FakeApiFactory
import com.wafflehq.lightdeck.testutil.collectAll
import com.wafflehq.lightdeck.testutil.workScope
import com.wafflehq.lightdeck.testutil.FakeHueApi
import com.wafflehq.lightdeck.testutil.FakePresetDao
import com.wafflehq.lightdeck.testutil.RecordingSnapshotObserver
import com.wafflehq.lightdeck.testutil.SampleConnection
import com.wafflehq.lightdeck.testutil.homeRepository
import com.wafflehq.lightdeck.testutil.presetRepository
import com.wafflehq.lightdeck.testutil.sampleSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRepositoryTest {

    private val api = FakeHueApi()
    private val factory = FakeApiFactory(api)
    private val connection = MutableStateFlow<BridgeConnection?>(SampleConnection)
    private val dao = FakePresetDao()
    private var now = 10_000L

    private fun TestScope.repository() = homeRepository(
        scope = workScope(),
        connection = connection,
        factory = factory,
        presets = presetRepository(dao),
        clock = { now },
    )

    private fun TestScope.collectErrors(repository: HomeRepository): List<HueError> = collectAll(repository.errors)

    @Test
    fun `configured bridge loads the snapshot and seeds presets`() = runTest {
        val repository = repository()
        assertEquals(HomeState.Loading, repository.state.value)

        runCurrent()

        assertEquals(HomeState.Ready(sampleSnapshot()), repository.state.value)
        assertEquals(listOf(SampleConnection), factory.created)
        assertEquals(8, dao.all.size)
    }

    @Test
    fun `missing connection means not configured and refresh does nothing`() = runTest {
        connection.value = null
        val repository = repository()
        runCurrent()

        assertEquals(HomeState.NotConfigured, repository.state.value)
        repository.refresh()
        assertEquals(0, api.fetchCount)
    }

    @Test
    fun `switching the connection reloads`() = runTest {
        val repository = repository()
        runCurrent()

        connection.value = null
        runCurrent()
        assertEquals(HomeState.NotConfigured, repository.state.value)

        connection.value = SampleConnection.copy(host = "10.0.0.9")
        runCurrent()
        assertTrue(repository.state.value is HomeState.Ready)
        assertEquals("10.0.0.9", factory.created.last().host)
    }

    @Test
    fun `initial failure is exposed as failed state`() = runTest {
        api.fetchError = HueException.Unauthorized()
        val repository = repository()
        runCurrent()

        assertEquals(HomeState.Failed(HueError.UNAUTHORIZED), repository.state.value)
    }

    @Test
    fun `failures after loading keep the snapshot and report errors`() = runTest {
        val repository = repository()
        val errors = collectErrors(repository)
        runCurrent()

        api.fetchError = HueException.Unreachable()
        repository.refresh(userInitiated = false)
        val offline = repository.state.value as HomeState.Ready
        assertTrue(offline.offline)
        assertFalse(offline.refreshing)
        runCurrent()
        assertTrue(errors.isEmpty())

        repository.refresh(userInitiated = true)
        runCurrent()
        assertEquals(listOf(HueError.UNREACHABLE), errors)

        api.fetchError = HueException.Api("bad")
        repository.refresh(userInitiated = false)
        runCurrent()
        assertEquals(HueError.API, errors.last())
        assertFalse((repository.state.value as HomeState.Ready).offline)

        api.fetchError = null
        repository.refresh()
        assertFalse((repository.state.value as HomeState.Ready).offline)
    }

    @Test
    fun `control applies optimistically and sends throttled commands`() = runTest {
        val repository = repository()
        runCurrent()

        repository.control(ControlTarget.Group("gl-desk"), LightCommand(on = true, brightness = 20f))
        repository.control(ControlTarget.Group("gl-desk"), LightCommand(brightness = 30f))
        repository.control(ControlTarget.Group("gl-desk"), LightCommand())

        val desk = (repository.state.value as HomeState.Ready).snapshot.group("desk")!!
        assertTrue(desk.isOn)
        assertEquals(30f, desk.brightness)

        advanceUntilIdle()
        assertEquals(
            listOf(
                ControlTarget.Group("gl-desk") to LightCommand(on = true, brightness = 20f),
                ControlTarget.Group("gl-desk") to LightCommand(brightness = 30f),
            ),
            api.commands,
        )
    }

    @Test
    fun `automatic refresh right after a command is skipped`() = runTest {
        val repository = repository()
        runCurrent()
        repository.control(ControlTarget.Group("gl-desk"), LightCommand(on = true))
        api.snapshot = sampleSnapshot().copy(groups = emptyList())

        repository.refresh(userInitiated = false)
        assertEquals(2, (repository.state.value as HomeState.Ready).snapshot.groups.size)

        now += HomeRepository.SETTLE_MILLIS
        repository.refresh(userInitiated = false)
        assertEquals(0, (repository.state.value as HomeState.Ready).snapshot.groups.size)
    }

    @Test
    fun `command failures are reported`() = runTest {
        val repository = repository()
        val errors = collectErrors(repository)
        runCurrent()
        api.commandError = HueException.Unreachable()

        repository.control(ControlTarget.SingleLight("l1"), LightCommand(on = false))
        repository.setMotionEnabled("m1", false)
        repository.recallScene("s1")
        advanceUntilIdle()

        assertEquals(listOf(HueError.UNREACHABLE, HueError.UNREACHABLE, HueError.UNREACHABLE), errors)
    }

    @Test
    fun `scene recall marks the scene active and refreshes afterwards`() = runTest {
        val repository = repository()
        runCurrent()
        val fetches = api.fetchCount

        repository.recallScene("s1")
        val ready = repository.state.value as HomeState.Ready
        assertTrue(ready.snapshot.scenes.first { it.id == "s1" }.isActive)
        runCurrent()
        assertEquals(listOf("s1"), api.recalledScenes)

        advanceTimeBy(HomeRepository.SCENE_SETTLE_MILLIS + 1)
        assertEquals(fetches + 1, api.fetchCount)
    }

    @Test
    fun `motion sensors are toggled optimistically`() = runTest {
        val repository = repository()
        runCurrent()

        repository.setMotionEnabled("m1", false)
        assertFalse((repository.state.value as HomeState.Ready).snapshot.motionSensors.single().enabled)
        runCurrent()

        assertEquals(listOf("m1" to false), api.motionChanges)
    }

    @Test
    fun `commands without a connection are ignored`() = runTest {
        connection.value = null
        val repository = repository()
        runCurrent()

        repository.recallScene("s1")
        repository.setMotionEnabled("m1", true)
        repository.control(ControlTarget.Group("g"), LightCommand(on = true))
        advanceUntilIdle()

        assertTrue(api.recalledScenes.isEmpty() && api.motionChanges.isEmpty() && api.commands.isEmpty())
        assertEquals(HomeState.NotConfigured, repository.state.value)
    }

    @Test
    fun `auto refresh polls with the configured interval`() = runTest {
        val repository = repository()
        runCurrent()
        val start = api.fetchCount
        val job = backgroundScope.launch { repository.autoRefresh(flowOf(2)) }

        advanceTimeBy(2_001)
        assertEquals(start + 1, api.fetchCount)
        advanceTimeBy(2_000)
        assertEquals(start + 2, api.fetchCount)
        job.cancel()
    }

    @Test
    fun `fetched snapshots are forwarded to the observer with the last own command`() = runTest {
        val seen = mutableListOf<com.wafflehq.lightdeck.domain.history.ChangeOrigin>()
        val repository = homeRepository(
            scope = workScope(),
            connection = connection,
            factory = factory,
            presets = presetRepository(dao),
            observer = { _, origin -> seen += origin },
            clock = { now },
        )
        advanceUntilIdle()
        repository.control(com.wafflehq.lightdeck.domain.model.ControlTarget.Group("gl-ceiling"), com.wafflehq.lightdeck.domain.model.LightCommand(on = true))
        advanceUntilIdle()
        repository.refresh()

        assertEquals(listOf(null, now, now), seen.map { it.appCommandAt })
    }

    @Test
    fun `every own on off command is recorded immediately in order`() = runTest {
        val states = mutableListOf<Boolean>()
        val repository = homeRepository(
            scope = workScope(),
            connection = connection,
            factory = factory,
            presets = presetRepository(dao),
            observer = { snapshot, _ -> states += snapshot.groups.first { it.groupedLightId == "gl-ceiling" }.isOn },
            clock = { now },
        )
        advanceUntilIdle()
        states.clear()
        val target = com.wafflehq.lightdeck.domain.model.ControlTarget.Group("gl-ceiling")
        repository.control(target, com.wafflehq.lightdeck.domain.model.LightCommand(on = true))
        repository.control(target, com.wafflehq.lightdeck.domain.model.LightCommand(on = false))
        repository.control(target, com.wafflehq.lightdeck.domain.model.LightCommand(brightness = 40f))
        advanceUntilIdle()

        assertEquals(listOf(true, false), states)
    }

    @Test
    fun `a failing observer does not break refreshing`() = runTest {
        val repository = homeRepository(
            scope = workScope(),
            connection = connection,
            factory = factory,
            presets = presetRepository(dao),
            observer = { _, _ -> throw IllegalStateException("disk full") },
            clock = { now },
        )
        advanceUntilIdle()

        assertTrue(repository.state.value is HomeState.Ready)
    }

    @Test
    fun `every failed refresh and a removed bridge are forwarded to the observer`() = runTest {
        val observer = RecordingSnapshotObserver()
        val repository = homeRepository(
            scope = workScope(),
            connection = connection,
            factory = factory,
            presets = presetRepository(dao),
            observer = observer,
            clock = { now },
        )
        runCurrent()

        api.fetchError = HueException.Unreachable()
        repository.refresh(userInitiated = false)
        api.fetchError = HueException.Unauthorized()
        repository.refresh(userInitiated = false)
        assertEquals(listOf(HueError.UNREACHABLE, HueError.UNAUTHORIZED), observer.failures)

        connection.value = null
        runCurrent()
        assertEquals(1, observer.notConfigured)
    }

    @Test
    fun `a failing observer does not break error handling`() = runTest {
        val throwing = object : com.wafflehq.lightdeck.data.history.SnapshotObserver {
            override suspend fun onSnapshot(snapshot: com.wafflehq.lightdeck.domain.model.HomeSnapshot, origin: com.wafflehq.lightdeck.domain.history.ChangeOrigin) = Unit
            override suspend fun onSnapshotFailed(error: HueError) {
                throw IllegalStateException("disk full")
            }
            override suspend fun onNotConfigured() {
                throw IllegalStateException("disk full")
            }
        }
        val repository = homeRepository(scope = workScope(), connection = connection, factory = factory, presets = presetRepository(dao), observer = throwing)
        runCurrent()

        api.fetchError = HueException.Unreachable()
        repository.refresh(userInitiated = false)
        assertTrue((repository.state.value as HomeState.Ready).offline)

        connection.value = null
        runCurrent()
        assertEquals(HomeState.NotConfigured, repository.state.value)
    }
}
