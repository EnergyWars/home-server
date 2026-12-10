package com.wafflehq.lightdeck.ui.routines

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.repository.HomeData
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RoutineDescriber
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.homeserver.shared.routine.RoutineDto
import com.wafflehq.homeserver.shared.routine.RoutineRunDto
import com.wafflehq.lightdeck.ui.components.BusyIndicator
import com.wafflehq.lightdeck.ui.components.EmptyHint
import com.wafflehq.lightdeck.ui.components.ErrorBanner
import com.wafflehq.lightdeck.ui.components.PageScaffold
import com.wafflehq.lightdeck.ui.components.Shell
import com.wafflehq.lightdeck.ui.components.resolve
import com.wafflehq.lightdeck.ui.events.EventTime
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.button.AppExtendedFab
import com.wafflehq.lib.uicore.button.AppIconButton
import com.wafflehq.lib.uicore.components.AppBanner
import com.wafflehq.lib.uicore.components.AppBannerRole
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.components.AppSwitch
import com.wafflehq.lib.uicore.components.DeleteConfirmationDialog
import com.wafflehq.lib.uicore.theme.AppSpacing

object RoutinesTags {
    const val ROOT = "routines_root"
    const val ADD = "routines_add"
    const val MESSAGE = "routines_message"
    fun card(id: String) = "routine_card_$id"
    fun toggle(id: String) = "routine_toggle_$id"
    fun run(id: String) = "routine_run_$id"
    fun delete(id: String) = "routine_delete_$id"
}

data class RoutinesActions(
    val onOpen: (String) -> Unit = {},
    val onCreate: () -> Unit = {},
    val onToggle: (RoutineDto, Boolean) -> Unit = { _, _ -> },
    val onRun: (RoutineDto) -> Unit = {},
    val onDelete: (RoutineDto) -> Unit = {},
    val onDismissError: () -> Unit = {},
    val onDismissMessage: () -> Unit = {},
)

@Composable
fun RoutinesRoute(shell: Shell, onOpen: (String) -> Unit, onCreate: () -> Unit, viewModel: RoutinesViewModel = hiltViewModel()) {
    val routines by viewModel.routines.collectAsStateWithLifecycle()
    val data by viewModel.data.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.refresh() }
    RoutinesContent(
        shell, routines, data, message, error, busy,
        RoutinesActions(onOpen, onCreate, viewModel::setEnabled, viewModel::runNow, viewModel::delete, viewModel::dismissError, viewModel::dismissMessage),
    )
}

@Composable
fun RoutinesContent(
    shell: Shell,
    routines: List<RoutineDto>?,
    data: HomeData,
    message: UiText?,
    error: UiText?,
    busy: Boolean,
    actions: RoutinesActions,
) {
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val describer = RoutineDescriber(RoutineReferences(data.snapshot, data.valves, data.sensors, data.variables))
    PageScaffold(
        title = stringResource(R.string.nav_routines),
        shell = shell,
        tag = RoutinesTags.ROOT,
        floating = {
            AppExtendedFab(
                text = stringResource(R.string.routines_add),
                icon = Icons.Outlined.Add,
                role = AppButtonRole.Primary,
                onClick = actions.onCreate,
                modifier = Modifier.testTag(RoutinesTags.ADD),
            )
        },
    ) {
        BusyIndicator(busy)
        ErrorBanner(error, actions.onDismissError)
        message?.let {
            AppBanner(text = it.resolve(), role = AppBannerRole.Primary, onClick = actions.onDismissMessage, modifier = Modifier.testTag(RoutinesTags.MESSAGE))
        }
        if (routines != null && routines.isEmpty()) EmptyHint(stringResource(R.string.routines_empty))
        routines.orEmpty().forEach { routine -> RoutineCard(routine, describer, actions, onDelete = { deleting = routine.id }) }
    }
    routines.orEmpty().firstOrNull { it.id == deleting }?.let { routine ->
        DeleteConfirmationDialog(
            title = stringResource(R.string.routines_delete_title),
            message = stringResource(R.string.routines_delete_message, routine.name),
            onConfirm = {
                actions.onDelete(routine)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun RoutineCard(routine: RoutineDto, describer: RoutineDescriber, actions: RoutinesActions, onDelete: () -> Unit) {
    AppCard(onClick = { actions.onOpen(routine.id) }, modifier = Modifier.fillMaxWidth().testTag(RoutinesTags.card(routine.id))) {
        Column(modifier = Modifier.padding(AppSpacing.md), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(routine.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                AppSwitch(
                    checked = routine.enabled,
                    onCheckedChange = { actions.onToggle(routine, it) },
                    modifier = Modifier.testTag(RoutinesTags.toggle(routine.id)),
                )
            }
            routine.allBranches.forEachIndexed { branch, entry ->
                if (branch > 0) Text(stringResource(R.string.routines_or), style = MaterialTheme.typography.labelSmall)
                entry.triggers.forEach { Text(stringResource(R.string.routines_when, describer.trigger(it).resolve()), style = MaterialTheme.typography.bodyMedium) }
                entry.conditions.forEach { Text(stringResource(R.string.routines_if, describer.condition(it).resolve()), style = MaterialTheme.typography.bodySmall) }
            }
            routine.actions.forEach { Text(stringResource(R.string.routines_then, describer.action(it).resolve()), style = MaterialTheme.typography.bodySmall) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = routine.lastRunAt?.let {
                        stringResource(R.string.routines_last_run, EventTime.format(it), resultText(routine.lastResult))
                    } ?: stringResource(R.string.routines_never_run),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f),
                )
                AppButton(
                    text = stringResource(R.string.routines_run), role = AppButtonRole.Primary, variant = AppButtonVariant.Tonal,
                    leadingIcon = Icons.Outlined.PlayArrow,
                    onClick = { actions.onRun(routine) }, modifier = Modifier.testTag(RoutinesTags.run(routine.id)),
                )
                AppIconButton(
                    icon = Icons.Outlined.Delete, contentDescription = stringResource(R.string.routines_delete_title), role = AppButtonRole.Error,
                    onClick = onDelete, modifier = Modifier.testTag(RoutinesTags.delete(routine.id)),
                )
            }
        }
    }
}

@Composable
private fun resultText(result: String?): String =
    if (result == RoutineRunDto.RESULT_OK) stringResource(R.string.routines_result_ok) else result.orEmpty()
