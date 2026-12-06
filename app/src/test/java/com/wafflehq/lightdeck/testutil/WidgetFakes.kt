package com.wafflehq.lightdeck.testutil

import com.wafflehq.lightdeck.data.history.SnapshotObserver
import com.wafflehq.lightdeck.data.hue.HueBridgeApi
import com.wafflehq.lightdeck.data.widget.WidgetRefreshScheduler
import com.wafflehq.lightdeck.domain.history.ChangeOrigin
import com.wafflehq.lightdeck.domain.model.ControlTarget
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.model.LightCommand
import kotlinx.coroutines.CompletableDeferred

class RecordingSnapshotObserver : SnapshotObserver {
    val snapshots = mutableListOf<Pair<HomeSnapshot, ChangeOrigin>>()
    val failures = mutableListOf<HueError>()
    var notConfigured = 0

    override suspend fun onSnapshot(snapshot: HomeSnapshot, origin: ChangeOrigin) {
        snapshots += snapshot to origin
    }

    override suspend fun onSnapshotFailed(error: HueError) {
        failures += error
    }

    override suspend fun onNotConfigured() {
        notConfigured++
    }
}

class FakeWidgetRefreshScheduler : WidgetRefreshScheduler {
    var ensured = 0
    var scheduledNext = 0
    val refreshes = mutableListOf<Long>()

    override fun ensureRunning() {
        ensured++
    }

    override fun refreshIn(delayMillis: Long) {
        refreshes += delayMillis
    }

    override fun scheduleNext() {
        scheduledNext++
    }
}

class GatedHueApi(private val delegate: FakeHueApi) : HueBridgeApi {
    val gate = CompletableDeferred<Unit>()
    var fetches = 0

    override suspend fun fetchSnapshot(): HomeSnapshot {
        fetches++
        gate.await()
        return delegate.fetchSnapshot()
    }

    override suspend fun control(target: ControlTarget, command: LightCommand) = delegate.control(target, command)

    override suspend fun recallScene(sceneId: String) = delegate.recallScene(sceneId)

    override suspend fun setMotionEnabled(motionId: String, enabled: Boolean) = delegate.setMotionEnabled(motionId, enabled)
}
