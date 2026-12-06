package com.wafflehq.lightdeck.ui.events

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.homeserver.shared.model.EventDto
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.lightdeck.ui.components.BusyIndicator
import com.wafflehq.lightdeck.ui.components.EmptyHint
import com.wafflehq.lightdeck.ui.components.ErrorBanner
import com.wafflehq.lightdeck.ui.components.PageScaffold
import com.wafflehq.lightdeck.ui.components.Shell
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.components.AppFilterChip
import com.wafflehq.lib.uicore.components.AppListItem
import com.wafflehq.lib.uicore.theme.AppSpacing

object EventsTags {
    const val ROOT = "events_root"
    const val MORE = "events_more"
    const val ALL = "events_filter_all"
    fun filter(source: EventSource) = "events_filter_${source.name}"
    fun event(id: Long) = "events_event_$id"
}

data class EventsActions(
    val onSource: (EventSource?) -> Unit = {},
    val onMore: () -> Unit = {},
    val onReload: () -> Unit = {},
    val onDismissError: () -> Unit = {},
)

@Composable
fun EventsRoute(shell: Shell, viewModel: EventsViewModel = hiltViewModel()) {
    val state by viewModel.events.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    EventsContent(shell, state, error, busy, EventsActions(viewModel::selectSource, viewModel::loadMore, viewModel::reload, viewModel::dismissError))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventsContent(shell: Shell, state: EventsState, error: UiText?, busy: Boolean, actions: EventsActions) {
    PageScaffold(title = stringResource(R.string.nav_events), shell = shell, tag = EventsTags.ROOT) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            AppFilterChip(
                selected = state.source == null,
                onClick = { actions.onSource(null) },
                label = { Text(stringResource(R.string.events_all)) },
                modifier = Modifier.testTag(EventsTags.ALL),
            )
            EventSource.entries.forEach { source ->
                AppFilterChip(
                    selected = state.source == source,
                    onClick = { actions.onSource(source) },
                    label = { Text(stringResource(sourceLabel(source))) },
                    modifier = Modifier.testTag(EventsTags.filter(source)),
                )
            }
        }
        BusyIndicator(busy)
        ErrorBanner(error, actions.onDismissError)
        if (state.loaded && state.events.isEmpty()) EmptyHint(stringResource(R.string.events_empty))
        state.events.forEach { event ->
            AppListItem(
                modifier = Modifier.testTag(EventsTags.event(event.id)),
                overlineContent = { Text("${EventTime.format(event.timestamp)} · ${stringResource(sourceLabel(event.source))}") },
                headlineContent = { Text(eventTitle(event)) },
                supportingContent = eventDetail(event)?.let { detail -> { Text(detail) } },
            )
        }
        if (state.canLoadMore) {
            AppButton(
                text = stringResource(R.string.events_more),
                role = AppButtonRole.Primary,
                variant = AppButtonVariant.Outlined,
                onClick = actions.onMore,
                modifier = Modifier.fillMaxWidth().testTag(EventsTags.MORE),
            )
        }
    }
}

fun sourceLabel(source: EventSource): Int = when (source) {
    EventSource.HUE -> R.string.events_source_hue
    EventSource.VALVE -> R.string.events_source_valve
    EventSource.ROUTINE -> R.string.events_source_routine
    EventSource.SYSTEM -> R.string.events_source_system
}

@Composable
private fun eventTitle(event: EventDto): String {
    val type = typeLabel(event.type)?.let { stringResource(it) } ?: event.type
    return event.subjectName?.let { stringResource(R.string.events_title, type, it) } ?: type
}

private fun eventDetail(event: EventDto): String? = listOfNotNull(event.value, event.message).joinToString(" · ").ifEmpty { null }

fun typeLabel(type: String): Int? = when (type) {
    "motion" -> R.string.event_type_motion
    "light_level" -> R.string.event_type_light_level
    "temperature" -> R.string.event_type_temperature
    "button" -> R.string.event_type_button
    "light_state" -> R.string.event_type_light_state
    "group_state" -> R.string.event_type_group_state
    "valve_status" -> R.string.event_type_valve_status
    "bridge_connection" -> R.string.event_type_bridge_connection
    "routine_run" -> R.string.event_type_routine_run
    "routine_failed" -> R.string.event_type_routine_failed
    else -> null
}
