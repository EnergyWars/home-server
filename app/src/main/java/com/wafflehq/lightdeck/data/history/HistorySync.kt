package com.wafflehq.lightdeck.data.history

import com.wafflehq.lightdeck.data.hue.HueBridgeApiSource
import com.wafflehq.lightdeck.data.repository.toHueError
import com.wafflehq.lightdeck.domain.history.ChangeOrigin
import kotlinx.coroutines.CancellationException

class HistorySync(
    private val source: HueBridgeApiSource,
    private val observer: SnapshotObserver,
    private val history: LightHistoryRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun sync(): Boolean {
        val refreshed = refresh()
        if (refreshed) history.purgeOlderThan(clock() - RETENTION_MILLIS)
        return refreshed
    }

    suspend fun refresh(): Boolean {
        val api = source.current()
        if (api == null) {
            observer.onNotConfigured()
            return true
        }
        val snapshot = try {
            api.fetchSnapshot()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            observer.onSnapshotFailed(error.toHueError())
            return false
        }
        observer.onSnapshot(snapshot, ChangeOrigin())
        return true
    }

    companion object {
        const val RETENTION_MILLIS = 400L * 24 * 60 * 60 * 1000
    }
}
