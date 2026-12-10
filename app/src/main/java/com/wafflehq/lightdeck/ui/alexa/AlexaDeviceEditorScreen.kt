package com.wafflehq.lightdeck.ui.alexa

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wafflehq.homeserver.shared.alexa.AlexaActionDto
import com.wafflehq.homeserver.shared.alexa.AlexaActionType
import com.wafflehq.homeserver.shared.alexa.AlexaCommand
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.alexa.AlexaActionTemplates
import com.wafflehq.lightdeck.domain.alexa.AlexaDescriber
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.lightdeck.ui.components.BusyIndicator
import com.wafflehq.lightdeck.ui.components.ChoiceField
import com.wafflehq.lightdeck.ui.components.ErrorBanner
import com.wafflehq.lightdeck.ui.components.NumberField
import com.wafflehq.lightdeck.ui.components.RefChoiceField
import com.wafflehq.lightdeck.ui.components.SwitchLine
import com.wafflehq.lightdeck.ui.components.TextInput
import com.wafflehq.lightdeck.ui.components.resolve
import com.wafflehq.lib.navigation.settings.EditorScaffold
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.button.AppIconButton
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.components.AppDialog
import com.wafflehq.lib.uicore.components.AppSectionCard
import com.wafflehq.lib.uicore.theme.AppSpacing

object AlexaEditorTags {
    const val ROOT = "alexa_editor_root"
    const val NAME = "alexa_editor_name"
    const val TYPE = "alexa_editor_type"
    const val TARGET = "alexa_editor_target"
    const val VALUE = "alexa_editor_value"
    const val USE_ALEXA = "alexa_editor_use_alexa"
    const val ITEM_SAVE = "alexa_editor_item_save"
    const val ITEM_CANCEL = "alexa_editor_item_cancel"
    fun add(command: AlexaCommand) = "alexa_editor_add_${command.name}"
    fun action(command: AlexaCommand, index: Int) = "alexa_editor_action_${command.name}_$index"
    fun remove(command: AlexaCommand, index: Int) = "alexa_editor_remove_${command.name}_$index"
}

data class AlexaEditorActions(
    val onBack: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onName: (String) -> Unit = {},
    val onPutAction: (AlexaCommand, Int?, AlexaActionDto) -> Unit = { _, _, _ -> },
    val onRemoveAction: (AlexaCommand, Int) -> Unit = { _, _ -> },
    val onDismissError: () -> Unit = {},
)

@Composable
fun AlexaDeviceEditorRoute(onBack: () -> Unit, viewModel: AlexaDeviceEditorViewModel = hiltViewModel()) {
    val editor by viewModel.editor.collectAsStateWithLifecycle()
    val refs by viewModel.references.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    LaunchedEffect(editor.saved) { if (editor.saved) onBack() }
    AlexaDeviceEditorContent(
        viewModel.isNew, editor, refs, error, busy,
        AlexaEditorActions(onBack, viewModel::save, viewModel::setName, viewModel::putAction, viewModel::removeAction, viewModel::dismissError),
    )
}

private data class EditedAction(val command: AlexaCommand, val index: Int?, val action: AlexaActionDto)

@Composable
fun AlexaDeviceEditorContent(
    isNew: Boolean,
    editor: AlexaEditorState,
    refs: RoutineReferences,
    error: UiText?,
    busy: Boolean,
    actions: AlexaEditorActions,
) {
    var editing by remember { mutableStateOf<EditedAction?>(null) }
    val describer = AlexaDescriber(refs)
    EditorScaffold(
        title = stringResource(if (isNew) R.string.alexa_device_title_new else R.string.alexa_device_title_edit),
        onBack = actions.onBack,
        onSave = actions.onSave,
        canSave = editor.loaded && !busy,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(AppSpacing.lg)
                .testTag(AlexaEditorTags.ROOT),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
        ) {
            BusyIndicator(busy)
            ErrorBanner(error, actions.onDismissError)
            TextInput(stringResource(R.string.editor_name), editor.device.name, actions.onName, tag = AlexaEditorTags.NAME)
            AlexaCommand.entries.forEach { command ->
                CommandSection(
                    command = command,
                    items = editor.device.actions(command).map { describer.action(it) },
                    onAdd = { editing = EditedAction(command, null, AlexaActionTemplates.defaultAction(command, refs)) },
                    onEdit = { index -> editing = EditedAction(command, index, editor.device.actions(command)[index]) },
                    onRemove = { actions.onRemoveAction(command, it) },
                )
            }
        }
    }
    editing?.let { current ->
        ActionDialog(
            current.command, current.action, refs,
            onSave = {
                actions.onPutAction(current.command, current.index, it)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun CommandSection(
    command: AlexaCommand,
    items: List<UiText>,
    onAdd: () -> Unit,
    onEdit: (Int) -> Unit,
    onRemove: (Int) -> Unit,
) {
    AppSectionCard(title = stringResource(AlexaActionTemplates.commandLabel(command))) {
        Text(stringResource(AlexaActionTemplates.commandHint(command)), style = MaterialTheme.typography.bodySmall)
        if (items.isEmpty()) Text(stringResource(R.string.alexa_no_actions), style = MaterialTheme.typography.bodyMedium)
        items.forEachIndexed { index, text ->
            AppCard(onClick = { onEdit(index) }, modifier = Modifier.fillMaxWidth().testTag(AlexaEditorTags.action(command, index))) {
                Row(modifier = Modifier.padding(AppSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                    Text(text.resolve(), modifier = Modifier.weight(1f).padding(start = AppSpacing.sm))
                    AppIconButton(
                        icon = Icons.Outlined.Delete, contentDescription = stringResource(R.string.editor_remove), role = AppButtonRole.Error,
                        onClick = { onRemove(index) }, modifier = Modifier.testTag(AlexaEditorTags.remove(command, index)),
                    )
                }
            }
        }
        AppButton(
            text = stringResource(R.string.alexa_add_action),
            role = AppButtonRole.Primary,
            variant = AppButtonVariant.Outlined,
            leadingIcon = Icons.Outlined.Add,
            onClick = onAdd,
            modifier = Modifier.fillMaxWidth().testTag(AlexaEditorTags.add(command)),
        )
    }
}

@Composable
private fun ActionDialog(
    command: AlexaCommand,
    initial: AlexaActionDto,
    refs: RoutineReferences,
    onSave: (AlexaActionDto) -> Unit,
    onDismiss: () -> Unit,
) {
    var action by remember(initial) { mutableStateOf(initial) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.alexa_action_dialog_title)) },
        confirmButton = {
            AppButton(
                text = stringResource(R.string.label_apply), role = AppButtonRole.Primary,
                enabled = AlexaActionTemplates.isComplete(command, action),
                onClick = { onSave(action) }, modifier = Modifier.testTag(AlexaEditorTags.ITEM_SAVE),
            )
        },
        dismissButton = {
            AppButton(
                text = stringResource(R.string.label_cancel), role = AppButtonRole.Neutral, variant = AppButtonVariant.Text,
                onClick = onDismiss, modifier = Modifier.testTag(AlexaEditorTags.ITEM_CANCEL),
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
                ChoiceField(
                    label = stringResource(R.string.field_type),
                    options = AlexaActionTemplates.types(command),
                    selected = action.type,
                    optionLabel = { UiText.Res(AlexaActionTemplates.label(it)) },
                    onSelect = { type -> if (type != action.type) action = AlexaActionTemplates.create(command, type, refs) },
                    tag = AlexaEditorTags.TYPE,
                )
                val targets = refs.options(AlexaActionTemplates.kind(action.type))
                if (targets.isEmpty()) {
                    Text(stringResource(R.string.alexa_no_targets), style = MaterialTheme.typography.bodySmall)
                } else {
                    RefChoiceField(
                        label = stringResource(R.string.alexa_field_target),
                        options = targets,
                        selectedId = action.targetId,
                        onSelect = { action = action.copy(targetId = it) },
                        tag = AlexaEditorTags.TARGET,
                    )
                }
                ValueFields(command, action) { action = it }
            }
        },
    )
}

@Composable
private fun ValueFields(command: AlexaCommand, action: AlexaActionDto, onChange: (AlexaActionDto) -> Unit) {
    when (action.type) {
        AlexaActionType.VALVE_TARGET -> NumberField(
            stringResource(R.string.alexa_field_temperature), action.value,
            { onChange(action.copy(value = it)) }, tag = AlexaEditorTags.VALUE,
        )
        AlexaActionType.VALVE_MIN_OPENING -> {
            if (command == AlexaCommand.BRIGHTNESS) {
                SwitchLine(
                    stringResource(R.string.alexa_use_alexa_value), action.value == null,
                    { onChange(action.copy(value = if (it) null else 0.0)) }, tag = AlexaEditorTags.USE_ALEXA,
                )
            }
            if (action.value != null) {
                NumberField(
                    stringResource(R.string.alexa_field_opening), action.value,
                    { onChange(action.copy(value = it)) }, tag = AlexaEditorTags.VALUE,
                )
            }
        }
        else -> Unit
    }
}
