package com.wafflehq.lightdeck.ui.widget

import android.content.Context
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
import androidx.glance.action.actionStartActivity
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
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.wafflehq.lightdeck.MainActivity
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.widget.DashboardWidgetHost
import com.wafflehq.lightdeck.di.BackgroundEntryPoint
import com.wafflehq.lightdeck.domain.climate.TemperatureScale
import kotlinx.coroutines.flow.first
import com.wafflehq.lightdeck.domain.dashboard.DashboardCard
import com.wafflehq.lightdeck.domain.dashboard.DashboardItem
import com.wafflehq.lightdeck.domain.dashboard.DashboardLayout
import com.wafflehq.lightdeck.domain.widget.DashboardWidgetState
import com.wafflehq.lightdeck.ui.home.toneLabel
import com.wafflehq.lightdeck.ui.theme.temperatureColorsFor
import dagger.hilt.android.EntryPointAccessors

private const val ROOMS_SHOWN = 3
private val GroupKey = ActionParameters.Key<String>("group")

private fun dashboardEntryPoint(context: Context) =
    EntryPointAccessors.fromApplication(context.applicationContext, BackgroundEntryPoint::class.java)

class DashboardWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entry = dashboardEntryPoint(context)
        val store = entry.dashboardWidgetStore()
        val layouts = entry.settingsRepository().dashboardLayout
        val initial = store.current()
        val initialLayout = layouts.first()
        if (initial.updatedAt == 0L) {
            entry.widgetRefreshScheduler().refreshIn(0L)
        } else {
            entry.widgetRefreshScheduler().ensureRunning()
        }
        provideContent {
            val state by store.state.collectAsState(initial = initial)
            val layout by layouts.collectAsState(initial = initialLayout)
            GlanceTheme { DashboardContent(state, layout, context) }
        }
    }
}

@Composable
private fun DashboardContent(state: DashboardWidgetState, layout: DashboardLayout, context: Context) {
    val colors = GlanceTheme.colors
    Column(
        modifier = GlanceModifier.fillMaxSize().cornerRadius(28.dp).background(colors.surface).padding(12.dp),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight().clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val climate = state.climates.firstOrNull { layout.isShown(it.key) }.takeIf { layout.isShown(DashboardCard.CLIMATE) }
            val temperature = climate?.temperature
            val tint = temperature?.let {
                ColorProvider(day = temperatureColorsFor(false).of(it), night = temperatureColorsFor(true).of(it))
            } ?: colors.outline
            Image(
                provider = ImageProvider(R.drawable.ic_widget_thermostat),
                contentDescription = null,
                colorFilter = ColorFilter.tint(tint),
                modifier = GlanceModifier.size(40.dp),
            )
            Spacer(GlanceModifier.width(8.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = temperature?.let { context.getString(R.string.chart_celsius, it) }
                        ?: context.getString(R.string.dashboard_unknown),
                    maxLines = 1,
                    style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, color = colors.onSurface),
                )
                temperature?.let {
                    Text(
                        text = context.getString(toneLabel(TemperatureScale.tone(it))),
                        maxLines = 1,
                        style = TextStyle(fontSize = 12.sp, color = colors.onSurfaceVariant),
                    )
                }
            }
            Reading(
                value = climate?.humidity?.let { context.getString(R.string.chart_percent, it) },
                label = context.getString(R.string.dashboard_humidity),
                context = context,
            )
            Spacer(GlanceModifier.width(16.dp))
            Reading(
                value = state.valvePercent?.takeIf { layout.isShown(DashboardCard.VALVE) }?.let { context.getString(R.string.chart_percent, it) },
                label = context.getString(R.string.dashboard_valve),
                context = context,
            )
        }
        Spacer(GlanceModifier.height(8.dp))
        val anyOn = state.lightsOn
        val showAll = layout.isShown(DashboardItem.ALL_LIGHTS)
        val rooms = state.rooms.filter { layout.isShown(DashboardItem.room(it.id)) }.take(ROOMS_SHOWN)
        val showLights = layout.isShown(DashboardCard.LIGHTS) && (showAll || rooms.isNotEmpty())
        if (showLights && anyOn == null) {
            Text(
                text = context.getString(R.string.dashboard_lights_unknown),
                maxLines = 1,
                style = TextStyle(fontSize = 12.sp, color = colors.onSurfaceVariant),
            )
        } else if (showLights && anyOn != null) {
            Row(modifier = GlanceModifier.fillMaxWidth().height(48.dp)) {
                if (showAll) {
                    LightButton(
                        context.getString(R.string.dashboard_all_lights),
                        anyOn,
                        actionRunCallback<DashboardLightAction>(),
                        context,
                        GlanceModifier.defaultWeight(),
                    )
                }
                rooms.forEachIndexed { index, room ->
                    if (showAll || index > 0) Spacer(GlanceModifier.width(8.dp))
                    LightButton(
                        room.name,
                        room.on,
                        actionRunCallback<DashboardLightAction>(actionParametersOf(GroupKey to room.id)),
                        context,
                        GlanceModifier.defaultWeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun Reading(value: String?, label: String, context: Context) {
    val colors = GlanceTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value ?: context.getString(R.string.dashboard_unknown),
            maxLines = 1,
            style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = colors.onSurface),
        )
        Text(text = label, maxLines = 1, style = TextStyle(fontSize = 12.sp, color = colors.onSurfaceVariant))
    }
}

@Composable
private fun LightButton(
    name: String,
    on: Boolean,
    action: androidx.glance.action.Action,
    context: Context,
    modifier: GlanceModifier,
) {
    val colors = GlanceTheme.colors
    val background = if (on) colors.primaryContainer else colors.surfaceVariant
    val foreground = if (on) colors.onPrimaryContainer else colors.onSurfaceVariant
    val description = context.getString(
        R.string.chart_readout,
        name,
        context.getString(if (on) R.string.dashboard_light_on else R.string.dashboard_light_off),
    )
    Box(
        modifier = modifier
            .height(48.dp)
            .cornerRadius(20.dp)
            .background(background)
            .semantics { contentDescription = description }
            .clickable(action),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.padding(horizontal = 4.dp)) {
            Image(
                provider = ImageProvider(if (on) R.drawable.ic_widget_bulb else R.drawable.ic_widget_bulb_off),
                contentDescription = null,
                colorFilter = ColorFilter.tint(foreground),
                modifier = GlanceModifier.size(18.dp),
            )
            Spacer(GlanceModifier.width(4.dp))
            Text(text = name, maxLines = 1, style = TextStyle(fontSize = 12.sp, color = foreground))
        }
    }
}

class DashboardWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DashboardWidget()
}

class DashboardLightAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        dashboardEntryPoint(context).widgetToggleService().toggleGroup(parameters[GroupKey])
    }
}

class DashboardGlanceWidgets(private val context: Context) : DashboardWidgetHost {
    override suspend fun refresh() {
        DashboardWidget().updateAll(context)
    }

    override suspend fun anyPlaced(): Boolean =
        GlanceAppWidgetManager(context).getGlanceIds(DashboardWidget::class.java).isNotEmpty()
}
