package com.wafflehq.lightdeck.ui.locks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.repository.HomeData
import com.wafflehq.lightdeck.data.trv.Thermostat
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RoutineDescriber
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.lightdeck.ui.components.BusyIndicator
import com.wafflehq.lightdeck.ui.components.EmptyHint
import com.wafflehq.lightdeck.ui.components.ErrorBanner
import com.wafflehq.lightdeck.ui.components.PageScaffold
import com.wafflehq.lightdeck.ui.components.Shell
import com.wafflehq.lightdeck.ui.components.resolve
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppExtendedFab
import com.wafflehq.lib.uicore.button.AppIconButton
import com.wafflehq.lib.uicore.components.AppBanner
import com.wafflehq.lib.uicore.components.AppBannerRole
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.components.AppSwitch
import com.wafflehq.lib.uicore.components.DeleteConfirmationDialog
import com.wafflehq.lib.uicore.theme.AppSpacing

object HeatingLocksTags {
    const val ROOT = "locks_root"
    const val ADD = "locks_add"
    fun card(id: String) = "lock_card_$id"
    fun active(id: String) = "lock_active_$id"
    fun toggle(id: String) = "lock_toggle_$id"
    fun delete(id: String) = "lock_delete_$id"
}

data class HeatingLocksActions(
    val onOpen: (String) -> Unit = {},
    val onCreate: () -> Unit = {},
    val onToggle: (HeatingLockDto, Boolean) -> Unit = { _, _ -> },
    val onDelete: (HeatingLockDto) -> Unit = {},
    val onDismissError: () -> Unit = {},
)

@Composable
fun HeatingLocksRoute(shell: Shell, onOpen: (String) -> Unit, onCreate: () -> Unit, viewModel: HeatingLocksViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val data by viewModel.data.collectAsStateWithLifecycle()
    val thermostats by viewModel.thermostats.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refresh() }
    HeatingLocksContent(
        shell, state, data, thermostats, error, busy,
        HeatingLocksActions(onOpen, onCreate, viewModel::setEnabled, viewModel::delete, viewModel::dismissError),
    )
}

@Composable
fun HeatingLocksContent(
    shell: Shell,
    state: HeatingLocksState,
    data: HomeData,
    thermostats: List<Thermostat>,
    error: UiText?,
    busy: Boolean,
    actions: HeatingLocksActions,
) {
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val describer = RoutineDescriber(RoutineReferences(data.snapshot, data.valves, data.sensors, data.variables))
    PageScaffold(
        title = stringResource(R.string.nav_heating_locks),
        shell = shell,
        tag = HeatingLocksTags.ROOT,
        floating = {
            AppExtendedFab(
                text = stringResource(R.string.lock_add),
                icon = Icons.Outlined.Add,
                role = AppButtonRole.Primary,
                onClick = actions.onCreate,
                modifier = Modifier.testTag(HeatingLocksTags.ADD),
            )
        },
    ) {
        BusyIndicator(busy)
        ErrorBanner(error, actions.onDismissError)
        if (state.locks != null && state.locks.isEmpty()) EmptyHint(stringResource(R.string.lock_empty))
        state.locks.orEmpty().forEach { lock ->
            LockCard(lock, lock.id in state.activeIds, describer, thermostats, actions) { deleting = lock.id }
        }
    }
    state.locks.orEmpty().firstOrNull { it.id == deleting }?.let { lock ->
        DeleteConfirmationDialog(
            title = stringResource(R.string.lock_delete_title),
            message = stringResource(R.string.lock_delete_message, lock.name),
            onConfirm = {
                actions.onDelete(lock)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun LockCard(
    lock: HeatingLockDto,
    active: Boolean,
    describer: RoutineDescriber,
    thermostats: List<Thermostat>,
    actions: HeatingLocksActions,
    onDelete: () -> Unit,
) {
    AppCard(onClick = { actions.onOpen(lock.id) }, modifier = Modifier.fillMaxWidth().testTag(HeatingLocksTags.card(lock.id))) {
        Column(modifier = Modifier.padding(AppSpacing.md), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(lock.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                AppSwitch(
                    checked = lock.enabled,
                    onCheckedChange = { actions.onToggle(lock, it) },
                    modifier = Modifier.testTag(HeatingLocksTags.toggle(lock.id)),
                )
            }
            if (active) {
                AppBanner(
                    text = stringResource(R.string.lock_active),
                    role = AppBannerRole.Warning,
                    icon = Icons.Outlined.Lock,
                    modifier = Modifier.testTag(HeatingLocksTags.active(lock.id)),
                )
            }
            lock.conditions.forEach { Text(stringResource(R.string.routines_if, describer.condition(it).resolve()), style = MaterialTheme.typography.bodyMedium) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val names = lock.valves.map { address ->
                    thermostats.firstOrNull { it.device.address.equals(address, ignoreCase = true) }?.device?.name ?: address
                }
                Text(
                    text = if (names.isEmpty()) {
                        stringResource(R.string.lock_all_thermostats)
                    } else {
                        stringResource(R.string.lock_thermostats_list, names.joinToString())
                    },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                AppIconButton(
                    icon = Icons.Outlined.Delete, contentDescription = stringResource(R.string.lock_delete_title), role = AppButtonRole.Error,
                    onClick = onDelete, modifier = Modifier.testTag(HeatingLocksTags.delete(lock.id)),
                )
            }
        }
    }
}
