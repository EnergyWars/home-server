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
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.wafflehq.lightdeck.MainActivity
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.di.BackgroundEntryPoint
import com.wafflehq.lightdeck.domain.widget.HeatingIcon
import com.wafflehq.lightdeck.domain.widget.HeatingIconKind
import com.wafflehq.lightdeck.domain.widget.HeatingWidgetDisplay
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.map

class HeatingStageWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entry = EntryPointAccessors.fromApplication(context.applicationContext, BackgroundEntryPoint::class.java)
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
            val state by store.state.collectAsState(initial = initialState)
            GlanceTheme {
                StageContent(HeatingWidgetDisplay.of(isConfigured, state), context)
            }
        }
    }
}

@Composable
private fun StageContent(display: HeatingWidgetDisplay, context: Context) {
    val icon = HeatingIcon.of(display)
    val colors = GlanceTheme.colors
    val (background: ColorProvider, foreground: ColorProvider) = when {
        icon.sending -> colors.tertiaryContainer to colors.onTertiaryContainer
        icon.kind == HeatingIconKind.HEATING -> colors.primaryContainer to colors.onPrimaryContainer
        icon.kind == HeatingIconKind.ERROR -> colors.errorContainer to colors.onErrorContainer
        icon.kind == HeatingIconKind.LOCKED -> colors.secondaryContainer to colors.onSecondaryContainer
        else -> colors.surfaceVariant to colors.onSurfaceVariant
    }
    val drawable = when (icon.kind) {
        HeatingIconKind.HEATING -> R.drawable.ic_widget_flame
        HeatingIconKind.OFF -> R.drawable.ic_widget_snowflake
        HeatingIconKind.IDLE -> R.drawable.ic_widget_thermostat
        HeatingIconKind.LOCKED -> R.drawable.ic_widget_lock
        HeatingIconKind.ERROR -> R.drawable.ic_widget_error
    }
    val label = when {
        icon.stage != null -> context.getString(R.string.widget_heating_stage, icon.stage)
        icon.targetCelsius != null -> context.getString(R.string.heating_celsius, icon.targetCelsius)
        icon.kind == HeatingIconKind.LOCKED -> context.getString(R.string.widget_heating_locked)
        else -> context.getString(R.string.widget_heating_label)
    }
    val tap = if (display.opensApp) actionStartActivity<MainActivity>() else actionStartActivity<HeatingStageActivity>()
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(28.dp)
            .background(background)
            .padding(4.dp)
            .semantics { contentDescription = context.getString(R.string.widget_stage_description, label) }
            .clickable(tap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            provider = ImageProvider(drawable),
            contentDescription = null,
            colorFilter = ColorFilter.tint(foreground),
            modifier = GlanceModifier.size(32.dp),
        )
        Text(text = label, maxLines = 1, style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = foreground))
    }
}

class HeatingStageWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HeatingStageWidget()
}
