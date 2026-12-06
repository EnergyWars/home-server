package com.wafflehq.lightdeck.data.widget

import com.wafflehq.lightdeck.data.hue.HueBridgeApiSource
import com.wafflehq.lightdeck.data.history.SnapshotObserver
import com.wafflehq.lightdeck.data.repository.toHueError
import com.wafflehq.lightdeck.domain.control.applying
import com.wafflehq.lightdeck.domain.group.GroupRole
import com.wafflehq.lightdeck.domain.group.firstWithRole
import com.wafflehq.lightdeck.domain.history.ChangeOrigin
import com.wafflehq.lightdeck.domain.model.ControlTarget
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.model.LightCommand
import kotlinx.coroutines.CancellationException

sealed interface ToggleResult {
    data class Toggled(val on: Boolean) : ToggleResult

    data object NotConfigured : ToggleResult

    data object GroupMissing : ToggleResult

    data class Failed(val error: HueError) : ToggleResult
}

class WidgetToggleService(
    private val source: HueBridgeApiSource,
    private val observer: SnapshotObserver,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun toggle(role: GroupRole): ToggleResult {
        val api = source.current()
        if (api == null) {
            observer.onNotConfigured()
            return ToggleResult.NotConfigured
        }
        val snapshot: HomeSnapshot = try {
            api.fetchSnapshot()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            val hueError = error.toHueError()
            observer.onSnapshotFailed(hueError)
            return ToggleResult.Failed(hueError)
        }
        observer.onSnapshot(snapshot, ChangeOrigin())
        val group = snapshot.groups.firstWithRole(role) ?: return ToggleResult.GroupMissing
        val target = ControlTarget.Group(group.groupedLightId)
        val command = LightCommand(on = !group.isOn)
        try {
            api.control(target, command)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            val hueError = error.toHueError()
            if (hueError == HueError.UNREACHABLE) observer.onSnapshotFailed(hueError)
            return ToggleResult.Failed(hueError)
        }
        observer.onSnapshot(snapshot.applying(target, command), ChangeOrigin(widgetCommandAt = clock()))
        return ToggleResult.Toggled(!group.isOn)
    }
}
