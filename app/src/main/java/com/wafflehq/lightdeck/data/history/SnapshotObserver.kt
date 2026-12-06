package com.wafflehq.lightdeck.data.history

import com.wafflehq.lightdeck.domain.history.ChangeOrigin
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.domain.model.HueError

fun interface SnapshotObserver {
    suspend fun onSnapshot(snapshot: HomeSnapshot, origin: ChangeOrigin)

    suspend fun onSnapshotFailed(error: HueError) {}

    suspend fun onNotConfigured() {}

    companion object {
        val None = SnapshotObserver { _, _ -> }
    }
}

class CompositeSnapshotObserver(private val observers: List<SnapshotObserver>) : SnapshotObserver {
    override suspend fun onSnapshot(snapshot: HomeSnapshot, origin: ChangeOrigin) {
        observers.forEach { it.onSnapshot(snapshot, origin) }
    }

    override suspend fun onSnapshotFailed(error: HueError) {
        observers.forEach { it.onSnapshotFailed(error) }
    }

    override suspend fun onNotConfigured() {
        observers.forEach { it.onNotConfigured() }
    }
}
