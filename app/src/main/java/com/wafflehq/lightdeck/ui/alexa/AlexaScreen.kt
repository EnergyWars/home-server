package com.wafflehq.lightdeck.ui.alexa

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Delete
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
import com.wafflehq.homeserver.shared.alexa.AlexaCommand
import com.wafflehq.homeserver.shared.alexa.AlexaDeviceDto
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.repository.HomeData
import com.wafflehq.lightdeck.domain.alexa.AlexaActionTemplates
import com.wafflehq.lightdeck.domain.alexa.AlexaDescriber
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.lightdeck.ui.components.BusyIndicator
import com.wafflehq.lightdeck.ui.components.EmptyHint
import com.wafflehq.lightdeck.ui.components.ErrorBanner
import com.wafflehq.lightdeck.ui.components.PageScaffold
import com.wafflehq.lightdeck.ui.components.Shell
import com.wafflehq.lightdeck.ui.components.SwitchLine
import com.wafflehq.lightdeck.ui.components.resolve
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.button.AppExtendedFab
import com.wafflehq.lib.uicore.button.AppIconButton
import com.wafflehq.lib.uicore.components.AppBanner
import com.wafflehq.lib.uicore.components.AppBannerRole
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.components.DeleteConfirmationDialog
import com.wafflehq.lib.uicore.theme.AppSpacing

object AlexaTags {
    const val ROOT = "alexa_root"
    const val ADD = "alexa_add"
    const val ENABLED = "alexa_enabled"
    const val GENERATE = "alexa_generate"
    const val STATUS = "alexa_status"
    const val NOTICE = "alexa_notice"
    fun card(id: Int) = "alexa_card_$id"
    fun delete(id: Int) = "alexa_delete_$id"
}

data class AlexaActions(
    val onOpen: (Int) -> Unit = {},
    val onCreate: () -> Unit = {},
    val onEnabled: (Boolean) -> Unit = {},
    val onGenerate: () -> Unit = {},
    val onDelete: (AlexaDeviceDto) -> Unit = {},
    val onDismissError: () -> Unit = {},
)

@Composable
fun AlexaRoute(shell: Shell, onOpen: (Int) -> Unit, onCreate: () -> Unit, viewModel: AlexaViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val data by viewModel.data.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refresh() }
    AlexaContent(
        shell, state, data, error, busy,
        AlexaActions(onOpen, onCreate, viewModel::setEnabled, viewModel::generate, viewModel::delete, viewModel::dismissError),
    )
}

@Composable
fun AlexaContent(shell: Shell, state: AlexaUiState, data: HomeData, error: UiText?, busy: Boolean, actions: AlexaActions) {
    var deleting by rememberSaveable { mutableStateOf<Int?>(null) }
    val describer = AlexaDescriber(RoutineReferences(data.snapshot, data.valves, data.sensors))
    val alexa = state.alexa
    PageScaffold(
        title = stringResource(R.string.nav_alexa),
        shell = shell,
        tag = AlexaTags.ROOT,
        floating = {
            AppExtendedFab(
                text = stringResource(R.string.alexa_add),
                icon = Icons.Outlined.Add,
                role = AppButtonRole.Primary,
                onClick = actions.onCreate,
                modifier = Modifier.testTag(AlexaTags.ADD),
            )
        },
    ) {
        BusyIndicator(busy)
        ErrorBanner(error, actions.onDismissError)
        Text(stringResource(R.string.alexa_intro), style = MaterialTheme.typography.bodyMedium)
        if (alexa != null) {
            SwitchLine(stringResource(R.string.alexa_enabled), alexa.config.enabled, actions.onEnabled, tag = AlexaTags.ENABLED)
            if (alexa.config.enabled) {
                AppBanner(
                    text = if (alexa.listening) {
                        stringResource(R.string.alexa_listening, alexa.port)
                    } else {
                        stringResource(R.string.alexa_not_listening, alexa.port)
                    },
                    role = if (alexa.listening) AppBannerRole.Primary else AppBannerRole.Warning,
                    modifier = Modifier.fillMaxWidth().testTag(AlexaTags.STATUS),
                )
            }
            AppButton(
                text = stringResource(R.string.alexa_generate),
                role = AppButtonRole.Primary,
                variant = AppButtonVariant.Tonal,
                leadingIcon = Icons.Outlined.AutoAwesome,
                onClick = actions.onGenerate,
                modifier = Modifier.fillMaxWidth().testTag(AlexaTags.GENERATE),
            )
            state.generated?.let { count ->
                Text(
                    text = if (count == 0) stringResource(R.string.alexa_generated_none) else stringResource(R.string.alexa_generated, count),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag(AlexaTags.NOTICE),
                )
            }
            if (alexa.config.devices.isEmpty()) EmptyHint(stringResource(R.string.alexa_empty))
            alexa.config.devices.forEach { device -> DeviceCard(device, describer, actions) { deleting = device.id } }
        }
    }
    alexa?.config?.devices.orEmpty().firstOrNull { it.id == deleting }?.let { device ->
        DeleteConfirmationDialog(
            title = stringResource(R.string.alexa_delete_title),
            message = stringResource(R.string.alexa_delete_message, device.name),
            onConfirm = {
                actions.onDelete(device)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun DeviceCard(device: AlexaDeviceDto, describer: AlexaDescriber, actions: AlexaActions, onDelete: () -> Unit) {
    AppCard(onClick = { actions.onOpen(device.id) }, modifier = Modifier.fillMaxWidth().testTag(AlexaTags.card(device.id))) {
        Column(modifier = Modifier.padding(AppSpacing.md), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(device.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                AppIconButton(
                    icon = Icons.Outlined.Delete, contentDescription = stringResource(R.string.alexa_delete_title), role = AppButtonRole.Error,
                    onClick = onDelete, modifier = Modifier.testTag(AlexaTags.delete(device.id)),
                )
            }
            AlexaCommand.entries.forEach { command ->
                val texts = device.actions(command).map { describer.action(it).resolve() }
                if (texts.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.alexa_summary, stringResource(AlexaActionTemplates.commandLabel(command)), texts.joinToString()),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
