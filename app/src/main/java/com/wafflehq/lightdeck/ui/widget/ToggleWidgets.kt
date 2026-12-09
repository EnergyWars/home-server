package com.wafflehq.lightdeck.ui.widget

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.widget.WidgetPresence
import com.wafflehq.lightdeck.data.widget.WidgetRefresher
import com.wafflehq.lightdeck.di.BackgroundEntryPoint
import com.wafflehq.lightdeck.domain.group.GroupRole
import com.wafflehq.lightdeck.domain.widget.WidgetConnection
import com.wafflehq.lightdeck.domain.widget.WidgetDisplay
import com.wafflehq.lightdeck.domain.widget.WidgetState
import com.wafflehq.lightdeck.domain.widget.WidgetStatus
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.withTimeoutOrNull

private const val SYNC_TIMEOUT_MILLIS = 4_000L

private val RoleKey = ActionParameters.Key<String>("role")

private fun entryPoint(context: Context) =
    EntryPointAccessors.fromApplication(context.applicationContext, BackgroundEntryPoint::class.java)

abstract class ToggleWidget(
    private val role: GroupRole,
    @StringRes private val labelRes: Int,
) : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entry = entryPoint(context)
        val store = entry.widgetStateStore()
        entry.widgetRefreshScheduler().ensureRunning()
        if (store.current(role).connection == WidgetConnection.UNKNOWN) {
            withTimeoutOrNull(SYNC_TIMEOUT_MILLIS) { entry.historySync().refresh() }
        }
        provideContent {
            val state by store.observe(role).collectAsState(initial = WidgetState())
            GlanceTheme {
                ToggleWidgetContent(
                    role = role,
                    label = context.getString(labelRes),
                    display = WidgetDisplay.of(state, System.currentTimeMillis()),
                    context = context,
                )
            }
        }
    }
}

private class WidgetLook(
    val background: ColorProvider,
    val foreground: ColorProvider,
    @DrawableRes val icon: Int,
)

@Composable
private fun lookOf(status: WidgetStatus): WidgetLook {
    val colors = GlanceTheme.colors
    return when (status) {
        WidgetStatus.ON -> WidgetLook(colors.tertiary, colors.onTertiary, R.drawable.ic_widget_bulb)
        WidgetStatus.FAILED -> WidgetLook(colors.error, colors.onError, R.drawable.ic_widget_error)
        WidgetStatus.OFFLINE -> WidgetLook(colors.errorContainer, colors.onErrorContainer, R.drawable.ic_widget_offline)
        WidgetStatus.ERROR -> WidgetLook(colors.errorContainer, colors.onErrorContainer, R.drawable.ic_widget_error)
        WidgetStatus.OFF, WidgetStatus.UNKNOWN, WidgetStatus.NOT_CONFIGURED ->
            WidgetLook(colors.surfaceVariant, colors.onSurfaceVariant, R.drawable.ic_widget_bulb_off)
    }
}

private fun stateText(context: Context, display: WidgetDisplay): String = when (display.status) {
    WidgetStatus.ON -> context.getString(R.string.light_state_on)
    WidgetStatus.OFF -> context.getString(R.string.light_state_off)
    WidgetStatus.UNKNOWN -> context.getString(R.string.widget_state_unknown)
    WidgetStatus.OFFLINE -> context.getString(R.string.widget_state_offline)
    WidgetStatus.ERROR -> context.getString(R.string.widget_state_error)
    WidgetStatus.NOT_CONFIGURED -> context.getString(R.string.widget_state_not_configured)
    WidgetStatus.FAILED -> context.getString(R.string.widget_state_failed, display.cooldownSeconds)
}

@Composable
private fun ToggleWidgetContent(role: GroupRole, label: String, display: WidgetDisplay, context: Context) {
    val look = lookOf(display.status)
    val state = stateText(context, display)
    val active = display.active
    val border = if (active) GlanceTheme.colors.primary else look.background
    val borderWidth = if (active) 5.dp else 0.dp
    val iconSize = if (active) 56.dp else 44.dp
    val stateSize = when {
        active -> 34.sp
        display.status == WidgetStatus.OFF -> 28.sp
        else -> 20.sp
    }
    val tap = if (display.clickable) {
        GlanceModifier.clickable(actionRunCallback<ToggleWidgetAction>(actionParametersOf(RoleKey to role.name)))
    } else {
        GlanceModifier
    }
    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(28.dp)
            .background(border)
            .padding(borderWidth)
            .cornerRadius(24.dp)
            .background(look.background)
            .padding(12.dp)
            .semantics { contentDescription = "$label: $state" }
            .then(tap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            provider = ImageProvider(look.icon),
            contentDescription = null,
            colorFilter = ColorFilter.tint(look.foreground),
            modifier = GlanceModifier.size(iconSize),
        )
        Spacer(GlanceModifier.width(12.dp))
        Column {
            Text(
                text = label,
                maxLines = 1,
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = look.foreground),
            )
            Text(
                text = state,
                maxLines = 2,
                style = TextStyle(fontSize = stateSize, fontWeight = FontWeight.Bold, color = look.foreground),
            )
        }
    }
}

class CeilingWidget : ToggleWidget(GroupRole.CEILING, R.string.widget_ceiling_label)

class DeskWidget : ToggleWidget(GroupRole.DESK, R.string.widget_desk_label)

class CeilingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CeilingWidget()
}

class DeskWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DeskWidget()
}

class ToggleWidgetAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val role = parameters[RoleKey]?.let { name -> GroupRole.entries.firstOrNull { it.name == name } } ?: return
        entryPoint(context).widgetToggleController().onTap(role)
    }
}

class GlanceWidgets(private val context: Context) : WidgetRefresher, WidgetPresence {
    override suspend fun refresh() {
        CeilingWidget().updateAll(context)
        DeskWidget().updateAll(context)
    }

    override suspend fun anyPlaced(): Boolean {
        val manager = GlanceAppWidgetManager(context)
        return manager.getGlanceIds(DashboardWidget::class.java).isNotEmpty() ||
            manager.getGlanceIds(CeilingWidget::class.java).isNotEmpty() ||
            manager.getGlanceIds(DeskWidget::class.java).isNotEmpty()
    }
}
