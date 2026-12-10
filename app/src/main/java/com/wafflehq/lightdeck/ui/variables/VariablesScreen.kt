package com.wafflehq.lightdeck.ui.variables

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.homeserver.shared.model.VariableValidator
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RoutineDescriber
import com.wafflehq.lightdeck.ui.components.BusyIndicator
import com.wafflehq.lightdeck.ui.components.EmptyHint
import com.wafflehq.lightdeck.ui.components.ErrorBanner
import com.wafflehq.lightdeck.ui.components.NumberField
import com.wafflehq.lightdeck.ui.components.PageScaffold
import com.wafflehq.lightdeck.ui.components.Shell
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.button.AppExtendedFab
import com.wafflehq.lib.uicore.button.AppIconButton
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.components.AppDialog
import com.wafflehq.lib.uicore.components.AppTextField
import com.wafflehq.lib.uicore.components.DeleteConfirmationDialog
import com.wafflehq.lib.uicore.theme.AppSpacing
import kotlin.math.abs

object VariablesTags {
    const val ROOT = "variables_root"
    const val ADD = "variables_add"
    const val NAME = "variable_name"
    const val VALUE = "variable_value"
    const val SAVE = "variable_save"
    const val CANCEL = "variable_cancel"
    fun card(id: String) = "variable_card_$id"
    fun value(id: String) = "variable_value_$id"
    fun delete(id: String) = "variable_delete_$id"
}

data class VariablesActions(
    val onSave: (String?, String, Double) -> Unit = { _, _, _ -> },
    val onDelete: (String) -> Unit = {},
    val onDismissError: () -> Unit = {},
)

@Composable
fun VariablesRoute(shell: Shell, viewModel: VariablesViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refresh() }
    VariablesContent(shell, state, error, busy, VariablesActions(viewModel::save, viewModel::delete, viewModel::dismissError))
}

private data class Editing(val variable: VariableDto?)

@Composable
fun VariablesContent(shell: Shell, state: VariablesState, error: UiText?, busy: Boolean, actions: VariablesActions) {
    var editing by remember { mutableStateOf<Editing?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val variables = state.variables.orEmpty()
    PageScaffold(
        title = stringResource(R.string.nav_variables),
        shell = shell,
        tag = VariablesTags.ROOT,
        floating = {
            if (state.variables != null) {
                AppExtendedFab(
                    text = stringResource(R.string.variables_add),
                    icon = Icons.Outlined.Add,
                    role = AppButtonRole.Primary,
                    onClick = { editing = Editing(null) },
                    modifier = Modifier.testTag(VariablesTags.ADD),
                )
            }
        },
    ) {
        BusyIndicator(busy)
        ErrorBanner(error, actions.onDismissError)
        Text(stringResource(R.string.variables_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.variables != null && variables.isEmpty()) EmptyHint(stringResource(R.string.variables_empty))
        variables.forEach { variable ->
            VariableCard(variable, state.usage[variable.id].orEmpty(), { editing = Editing(variable) }) { deleting = variable.id }
        }
    }
    editing?.let { current ->
        VariableDialog(current.variable, variables, { id, name, value ->
            actions.onSave(id, name, value)
            editing = null
        }) { editing = null }
    }
    variables.firstOrNull { it.id == deleting }?.let { variable ->
        DeleteConfirmationDialog(
            title = stringResource(R.string.variable_delete_title),
            message = stringResource(R.string.variable_delete_message, variable.name),
            onConfirm = {
                actions.onDelete(variable.id)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun VariableCard(variable: VariableDto, usage: List<String>, onEdit: () -> Unit, onDelete: () -> Unit) {
    AppCard(onClick = onEdit, modifier = Modifier.fillMaxWidth().testTag(VariablesTags.card(variable.id))) {
        Row(
            modifier = Modifier.padding(AppSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                Text(variable.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = if (usage.isEmpty()) {
                        stringResource(R.string.variables_unused)
                    } else {
                        stringResource(R.string.variables_used_in, usage.joinToString())
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                RoutineDescriber.number(variable.value),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.testTag(VariablesTags.value(variable.id)),
            )
            AppIconButton(
                icon = Icons.Outlined.Delete,
                contentDescription = stringResource(R.string.variable_delete_title),
                role = AppButtonRole.Error,
                onClick = onDelete,
                modifier = Modifier.testTag(VariablesTags.delete(variable.id)),
            )
        }
    }
}

internal fun nameTaken(variables: List<VariableDto>, id: String?, name: String): Boolean =
    variables.any { it.id != id && it.name.trim().equals(name.trim(), ignoreCase = true) }

internal fun valueAllowed(value: Double?): Boolean = value != null && abs(value) <= VariableValidator.MAX_ABS_VALUE

@Composable
private fun VariableDialog(
    initial: VariableDto?,
    variables: List<VariableDto>,
    onSave: (String?, String, Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var value by remember { mutableStateOf(initial?.value) }
    val taken = nameTaken(variables, initial?.id, name)
    val invalidValue = value != null && !valueAllowed(value)
    val ready = name.isNotBlank() && !taken && valueAllowed(value)
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.variable_title_new else R.string.variable_title_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
                AppTextField(
                    value = name,
                    onValueChange = { name = it.take(VariableValidator.MAX_NAME_LENGTH) },
                    label = { Text(stringResource(R.string.variable_name)) },
                    singleLine = true,
                    isError = taken,
                    supportingText = if (taken) {
                        { Text(stringResource(R.string.variable_name_taken)) }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth().testTag(VariablesTags.NAME),
                )
                NumberField(stringResource(R.string.variable_value), value, { value = it }, tag = VariablesTags.VALUE)
                if (invalidValue) {
                    Text(
                        stringResource(R.string.variable_value_invalid),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            AppButton(
                text = stringResource(R.string.label_apply),
                role = AppButtonRole.Primary,
                variant = AppButtonVariant.Tonal,
                enabled = ready,
                onClick = { value?.let { onSave(initial?.id, name.trim(), it) } },
                modifier = Modifier.testTag(VariablesTags.SAVE),
            )
        },
        dismissButton = {
            AppButton(
                text = stringResource(R.string.label_cancel),
                role = AppButtonRole.Neutral,
                variant = AppButtonVariant.Text,
                onClick = onDismiss,
                modifier = Modifier.testTag(VariablesTags.CANCEL),
            )
        },
    )
}
