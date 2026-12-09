package com.wafflehq.lightdeck.ui.widget

import com.wafflehq.homeserver.shared.model.HeatingMode
import android.content.Context
import android.text.format.DateFormat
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
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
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
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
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
import androidx.glance.unit.ColorProvider
import com.wafflehq.lightdeck.MainActivity
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.widget.HeatingWidgetHost
import com.wafflehq.lightdeck.di.BackgroundEntryPoint
import com.wafflehq.lightdeck.domain.widget.HeatingWidgetDisplay
import com.wafflehq.lightdeck.domain.widget.HeatingWidgetState
import com.wafflehq.lightdeck.domain.widget.HeatingWidgetStatus
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.map
import java.util.Date

private fun heatingEntryPoint(context: Context) =
    EntryPointAccessors.fromApplication(context.applicationContext, BackgroundEntryPoint::class.java)

class HeatingWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entry = heatingEntryPoint(context)
        val store = entry.heatingWidgetStore()
        val directory = entry.thermostatDirectory()
        val configured = directory.selected.map { it != null }
        val initiallyConfigured = directory.selectedNow() != null
        val initialState = store.current()
        entry.heatingWorkScheduler().schedulePeriodic()
        if (initiallyConfigured && initialState.updatedAt == 0L && initialState.failure == null) {
            entry.heatingWorkScheduler().refresh()
        }
        provideContent {
            val isConfigured by configured.collectAsState(initial = initiallyConfigured)
            val state: HeatingWidgetState by store.state.collectAsState(initial = initialState)
            GlanceTheme {
                HeatingWidgetContent(HeatingWidgetDisplay.of(isConfigured, state), context)
            }
        }
    }
}

private class HeatingLook(val background: ColorProvider, val foreground: ColorProvider)

@Composable
private fun lookOf(display: HeatingWidgetDisplay): HeatingLook {
    val colors = GlanceTheme.colors
    return when {
        display.showsValues && display.boostActive -> HeatingLook(colors.tertiaryContainer, colors.onTertiaryContainer)
        display.status == HeatingWidgetStatus.UNREACHABLE ||
            display.status == HeatingWidgetStatus.BLUETOOTH_OFF ||
            display.status == HeatingWidgetStatus.ERROR -> HeatingLook(colors.errorContainer, colors.onErrorContainer)
        display.status == HeatingWidgetStatus.LOCKED -> HeatingLook(colors.secondaryContainer, colors.onSecondaryContainer)
        else -> HeatingLook(colors.surfaceVariant, colors.onSurfaceVariant)
    }
}

private fun temperature(context: Context, celsius: Double?): String =
    if (celsius == null) {
        context.getString(R.string.heating_unknown_value)
    } else {
        context.getString(R.string.heating_celsius, celsius)
    }

private fun message(context: Context, status: HeatingWidgetStatus): String = context.getString(
    when (status) {
        HeatingWidgetStatus.NOT_CONFIGURED -> R.string.widget_heating_not_configured
        HeatingWidgetStatus.UNKNOWN -> R.string.widget_heating_unknown
        HeatingWidgetStatus.UNREACHABLE -> R.string.widget_heating_unreachable
        HeatingWidgetStatus.BLUETOOTH_OFF -> R.string.widget_heating_bluetooth_off
        HeatingWidgetStatus.NEEDS_APP -> R.string.widget_heating_needs_app
        HeatingWidgetStatus.ERROR -> R.string.widget_heating_error
        HeatingWidgetStatus.SENDING -> R.string.widget_heating_sending
        HeatingWidgetStatus.READY -> R.string.widget_heating_label
        HeatingWidgetStatus.LOCKED -> R.string.widget_heating_locked
    },
)

private fun title(context: Context, display: HeatingWidgetDisplay): String {
    val label = context.getString(R.string.widget_heating_label)
    if (!display.showsValues) return label
    val mode = context.getString(
        when (display.mode) {
            HeatingMode.TEMPERATURE -> R.string.widget_heating_mode_temperature
            HeatingMode.STAGE -> R.string.widget_heating_mode_stage
            HeatingMode.MANUAL -> R.string.widget_heating_mode_manual
        },
    )
    return context.getString(R.string.summary_separator, label, mode)
}

private fun headline(context: Context, display: HeatingWidgetDisplay): String = when (display.mode) {
    HeatingMode.TEMPERATURE -> temperature(context, display.targetCelsius)
    HeatingMode.STAGE -> context.getString(R.string.widget_heating_stage, display.stage?.level ?: 0)
    HeatingMode.MANUAL -> context.getString(R.string.widget_heating_mode_manual)
}

private fun detail(context: Context, display: HeatingWidgetDisplay): String {
    val room = context.getString(R.string.widget_heating_room, temperature(context, display.currentCelsius))
    val freshness = if (display.status in setOf(HeatingWidgetStatus.SENDING, HeatingWidgetStatus.LOCKED)) {
        message(context, display.status)
    } else {
        context.getString(
            R.string.widget_heating_updated,
            DateFormat.getTimeFormat(context).format(Date(display.updatedAt)),
        )
    }
    return context.getString(R.string.summary_separator, room, freshness)
}

@Composable
private fun HeatingWidgetContent(display: HeatingWidgetDisplay, context: Context) {
    val look = lookOf(display)
    val tap: Action = if (display.opensApp) actionStartActivity<MainActivity>() else actionRunCallback<HeatingRefreshAction>()
    val title = title(context, display)
    val headline = if (display.showsValues) headline(context, display) else message(context, display.status)
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(28.dp)
            .background(look.background)
            .padding(12.dp),
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight()
                .semantics { contentDescription = "$title: $headline" }
                .clickable(tap),
        ) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_thermostat),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(look.foreground),
                    modifier = GlanceModifier.size(20.dp),
                )
                Spacer(GlanceModifier.width(8.dp))
                Text(
                    text = title,
                    maxLines = 1,
                    style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = look.foreground),
                    modifier = GlanceModifier.defaultWeight(),
                )
                display.batteryPercent?.let {
                    Text(
                        text = context.getString(R.string.widget_heating_battery, it),
                        maxLines = 1,
                        style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = look.foreground),
                    )
                }
            }
            Text(
                text = headline,
                maxLines = 2,
                style = TextStyle(
                    fontSize = if (display.showsValues) 30.sp else 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = look.foreground,
                ),
            )
            if (display.showsValues) {
                Text(
                    text = detail(context, display),
                    maxLines = 1,
                    style = TextStyle(fontSize = 12.sp, color = look.foreground),
                )
            }
        }
        if (display.showsValues) {
            Spacer(GlanceModifier.height(8.dp))
            Row(modifier = GlanceModifier.fillMaxWidth().height(48.dp)) {
                HeatingButton(
                    text = context.getString(R.string.widget_heating_colder_symbol),
                    description = context.getString(R.string.heating_colder),
                    action = actionRunCallback<HeatingColderAction>().takeIf { display.canColder },
                    modifier = GlanceModifier.defaultWeight(),
                )
                Spacer(GlanceModifier.width(8.dp))
                HeatingButton(
                    text = context.getString(
                        if (display.boostActive) R.string.widget_heating_boost_stop else R.string.widget_heating_boost,
                    ),
                    description = context.getString(
                        if (display.boostActive) R.string.heating_boost_stop else R.string.heating_boost_start,
                    ),
                    action = actionRunCallback<HeatingBoostAction>(),
                    modifier = GlanceModifier.defaultWeight(),
                )
                Spacer(GlanceModifier.width(8.dp))
                HeatingButton(
                    text = context.getString(R.string.widget_heating_warmer_symbol),
                    description = context.getString(R.string.heating_warmer),
                    action = actionRunCallback<HeatingWarmerAction>().takeIf { display.canWarmer },
                    modifier = GlanceModifier.defaultWeight(),
                )
            }
        }
    }
}

@Composable
private fun HeatingButton(text: String, description: String, action: Action?, modifier: GlanceModifier) {
    val colors = GlanceTheme.colors
    val background = if (action == null) colors.surface else colors.primaryContainer
    val foreground = if (action == null) colors.outline else colors.onPrimaryContainer
    val base = modifier
        .fillMaxHeight()
        .cornerRadius(20.dp)
        .background(background)
        .semantics { contentDescription = description }
    Box(
        modifier = if (action == null) base else base.clickable(action),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            maxLines = 1,
            style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = foreground),
        )
    }
}

class HeatingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HeatingWidget()
}

class HeatingColderAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        heatingEntryPoint(context).heatingWidgetController().onColder()
    }
}

class HeatingWarmerAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        heatingEntryPoint(context).heatingWidgetController().onWarmer()
    }
}

class HeatingBoostAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        heatingEntryPoint(context).heatingWidgetController().onBoost()
    }
}

class HeatingRefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        heatingEntryPoint(context).heatingWidgetController().onRefresh()
    }
}

class HeatingGlanceWidgets(private val context: Context) : HeatingWidgetHost {
    override suspend fun refresh() {
        HeatingWidget().updateAll(context)
        HeatingStageWidget().updateAll(context)
    }

    override suspend fun anyPlaced(): Boolean {
        val manager = GlanceAppWidgetManager(context)
        return manager.getGlanceIds(HeatingWidget::class.java).isNotEmpty() ||
            manager.getGlanceIds(HeatingStageWidget::class.java).isNotEmpty()
    }
}
