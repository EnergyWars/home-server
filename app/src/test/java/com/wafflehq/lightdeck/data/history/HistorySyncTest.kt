package com.wafflehq.lightdeck.data.history

import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.lightdeck.domain.history.ChangeOrigin
import com.wafflehq.lightdeck.domain.model.BridgeConnection
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.testutil.FakeApiFactory
import com.wafflehq.lightdeck.testutil.FakeHueApi
import com.wafflehq.lightdeck.testutil.FakeLightEventDao
import com.wafflehq.lightdeck.testutil.RecordingSnapshotObserver
import com.wafflehq.lightdeck.testutil.SampleConnection
import com.wafflehq.lightdeck.testutil.sampleSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistorySyncTest {

    private val api = FakeHueApi()
    private val observer = RecordingSnapshotObserver()

    private fun sync(connection: BridgeConnection? = SampleConnection) =
        HistorySync(FakeApiFactory(api).source(MutableStateFlow(connection)), observer, LightHistoryRepository(FakeLightEventDao()))

    @Test
    fun `refresh forwards the fetched snapshot`() = runTest {
        assertTrue(sync().refresh())
        assertEquals(listOf(sampleSnapshot()), observer.snapshots.map { it.first })
    }

    @Test
    fun `every failure is reported with its error`() = runTest {
        api.fetchError = HueException.Unreachable()
        assertFalse(sync().refresh())
        api.fetchError = HueException.CertificateMismatch()
        assertFalse(sync().sync())

        assertEquals(listOf(HueError.UNREACHABLE, HueError.CERTIFICATE_CHANGED), observer.failures)
    }

    @Test
    fun `observer errors are not reported as connection failures`() = runTest {
        val failing = object : SnapshotObserver {
            override suspend fun onSnapshot(snapshot: HomeSnapshot, origin: ChangeOrigin) = error("observer broke")
            override suspend fun onSnapshotFailed(error: HueError) = observer.onSnapshotFailed(error)
        }
        val sync = HistorySync(FakeApiFactory(api).source(MutableStateFlow(SampleConnection)), failing, LightHistoryRepository(FakeLightEventDao()))

        val thrown = runCatching { sync.refresh() }.exceptionOrNull()

        assertTrue(thrown is IllegalStateException)
        assertEquals(emptyList<HueError>(), observer.failures)
    }

    @Test
    fun `missing configuration is reported`() = runTest {
        assertTrue(sync(connection = null).refresh())
        assertEquals(1, observer.notConfigured)
        assertEquals(0, api.fetchCount)
    }

    @Test
    fun `composite forwards failures and missing configuration to all observers`() = runTest {
        val first = RecordingSnapshotObserver()
        val second = RecordingSnapshotObserver()
        val composite = CompositeSnapshotObserver(listOf(first, second))

        composite.onSnapshot(HomeSnapshot.Empty, ChangeOrigin())
        composite.onSnapshotFailed(HueError.API)
        composite.onNotConfigured()
        SnapshotObserver.None.onSnapshotFailed(HueError.API)
        SnapshotObserver.None.onNotConfigured()

        listOf(first, second).forEach {
            assertEquals(1, it.snapshots.size)
            assertEquals(listOf(HueError.API), it.failures)
            assertEquals(1, it.notConfigured)
        }
    }
}
