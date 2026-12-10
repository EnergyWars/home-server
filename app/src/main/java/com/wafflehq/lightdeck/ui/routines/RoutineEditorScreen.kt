package com.wafflehq.lightdeck.ui.routines

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AutoAwesome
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.ConditionTree
import com.wafflehq.lightdeck.domain.routine.ItemType
import com.wafflehq.lightdeck.domain.routine.RoutineDescriber
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.lightdeck.domain.routine.RoutineTemplates
import com.wafflehq.homeserver.shared.routine.ActionDto
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.LogicOperator
import com.wafflehq.homeserver.shared.routine.RoutineIssue
import com.wafflehq.homeserver.shared.routine.RoutineIssueCode
import com.wafflehq.homeserver.shared.routine.RoutinePart
import com.wafflehq.homeserver.shared.routine.TriggerDto
import com.wafflehq.lightdeck.ui.components.BusyIndicator
import com.wafflehq.lightdeck.ui.components.ChoiceField
import com.wafflehq.lightdeck.ui.components.ErrorBanner
import com.wafflehq.lightdeck.ui.components.VariableNumberField
import com.wafflehq.homeserver.shared.routine.VariableSlots
import com.wafflehq.lightdeck.ui.components.SwitchLine
import com.wafflehq.lightdeck.ui.components.TextInput
import com.wafflehq.lightdeck.ui.components.resolve
import com.wafflehq.lib.gemini.GeminiErrorMessages
import com.wafflehq.lib.navigation.settings.EditorScaffold
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.button.AppIconButton
import com.wafflehq.lib.uicore.components.AppBanner
import com.wafflehq.lib.uicore.components.AppBannerRole
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.components.AppCircularProgress
import com.wafflehq.lib.uicore.components.AppDialog
import com.wafflehq.lib.uicore.components.AppSectionCard
import com.wafflehq.lib.uicore.components.AppTextField
import com.wafflehq.lib.uicore.theme.AppSpacing

object EditorTags {
    const val ROOT = "editor_root"
    const val NAME = "editor_name"
    const val ENABLED = "editor_enabled"
    const val COOLDOWN = "editor_cooldown"
    const val AI_INPUT = "editor_ai_input"
    const val AI_RUN = "editor_ai_run"
    const val AI_ERROR = "editor_ai_error"
    const val AI_HINT = "editor_ai_hint"
    const val ISSUES = "editor_issues"
    const val ITEM_TYPE = "item_type"
    const val ITEM_SAVE = "item_save"
    const val ITEM_CANCEL = "item_cancel"
    const val ADD_BRANCH = "editor_add_branch"
    fun removeBranch(branch: Int) = "editor_remove_branch_$branch"
    fun add(section: Section, branch: Int = 0) = "editor_add_${section.name}${suffix(branch)}"
    fun item(section: Section, index: Int, branch: Int = 0) = "editor_item_${section.name}_$index${suffix(branch)}"
    fun remove(section: Section, index: Int, branch: Int = 0) = "editor_remove_${section.name}_$index${suffix(branch)}"
    private fun suffix(branch: Int) = if (branch == 0) "" else "_branch$branch"
    fun up(index: Int) = "editor_up_$index"
    fun conditionScope(branch: Int) = "branch$branch"
    fun down(index: Int) = "editor_down_$index"
}

data class EditorActions(
    val onBack: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onName: (String) -> Unit = {},
    val onEnabled: (Boolean) -> Unit = {},
    val onCooldown: (Int) -> Unit = {},
    val onVariable: (String, String?) -> Unit = { _, _ -> },
    val onTrigger: (Int?, TriggerDto) -> Unit = { _, _ -> },
    val onConditions: (Int, List<ConditionDto>) -> Unit = { _, _ -> },
    val onAction: (Int?, ActionDto) -> Unit = { _, _ -> },
    val onRemove: (Section, Int) -> Unit = { _, _ -> },
    val onMove: (Int, Int) -> Unit = { _, _ -> },
    val onGenerate: (String) -> Unit = {},
    val onDismissAiError: () -> Unit = {},
    val onDismissError: () -> Unit = {},
    val onAddBranch: () -> Unit = {},
    val onRemoveBranch: (Int) -> Unit = {},
    val onBranchTrigger: (Int, Int?, TriggerDto) -> Unit = { _, _, _ -> },
    val onBranchRemove: (Int, Section, Int) -> Unit = { _, _, _ -> },
)

@Composable
fun RoutineEditorRoute(onBack: () -> Unit, viewModel: RoutineEditorViewModel = hiltViewModel()) {
    val editor by viewModel.editor.collectAsStateWithLifecycle()
    val refs by viewModel.references.collectAsStateWithLifecycle()
    val aiConfigured by viewModel.aiConfigured.collectAsStateWithLifecycle()
    val ai by viewModel.ai.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    LaunchedEffect(editor.saved) { if (editor.saved) onBack() }
    RoutineEditorContent(
        isNew = viewModel.isNew,
        editor = editor,
        refs = refs,
        aiConfigured = aiConfigured,
        ai = ai,
        error = error,
        busy = busy,
        actions = EditorActions(
            onBack = onBack,
            onSave = viewModel::save,
            onName = viewModel::setName,
            onEnabled = viewModel::setEnabled,
            onCooldown = viewModel::setCooldown,
            onVariable = viewModel::bindVariable,
            onTrigger = viewModel::putTrigger,
            onConditions = viewModel::setConditions,
            onAction = viewModel::putAction,
            onRemove = viewModel::remove,
            onMove = viewModel::move,
            onGenerate = viewModel::generate,
            onDismissAiError = viewModel::dismissAiError,
            onDismissError = viewModel::dismissError,
            onAddBranch = { viewModel.addBranch() },
            onRemoveBranch = { viewModel.removeBranch(it) },
            onBranchTrigger = { branch, index, trigger -> viewModel.putBranchTrigger(branch, index, trigger) },
            onBranchRemove = { branch, section, index -> viewModel.removeBranchItem(branch, section, index) },
        ),
    )
}

private sealed interface Editing {
    data class Trigger(val index: Int?, val item: TriggerDto, val branch: Int) : Editing
    data class Action(val index: Int?, val item: ActionDto) : Editing
}

@Composable
fun RoutineEditorContent(
    isNew: Boolean,
    editor: EditorState,
    refs: RoutineReferences,
    aiConfigured: Boolean,
    ai: AiState,
    error: UiText?,
    busy: Boolean,
    actions: EditorActions,
) {
    var editing by remember { mutableStateOf<Editing?>(null) }
    val routine = editor.routine
    val describer = RoutineDescriber(refs)
    val scrollState = rememberScrollState()
    EditorScaffold(
        title = stringResource(if (isNew) R.string.editor_title_new else R.string.editor_title_edit),
        onBack = actions.onBack,
        onSave = actions.onSave,
        canSave = editor.loaded && !busy,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scrollState)
                .padding(AppSpacing.lg)
                .testTag(EditorTags.ROOT),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
        ) {
            BusyIndicator(busy)
            ErrorBanner(error, actions.onDismissError)
            AiCard(aiConfigured, ai, actions)
            if (editor.issues.isNotEmpty()) {
                val issueTexts = editor.issues.map { issueText(it) }
                AppBanner(
                    text = issueTexts.joinToString("\n"),
                    role = AppBannerRole.Warning,
                    modifier = Modifier.fillMaxWidth().testTag(EditorTags.ISSUES),
                )
            }
            TextInput(stringResource(R.string.editor_name), routine.name, actions.onName, tag = EditorTags.NAME)
            SwitchLine(stringResource(R.string.editor_enabled), routine.enabled, actions.onEnabled, tag = EditorTags.ENABLED)
            VariableNumberField(
                label = stringResource(R.string.editor_cooldown),
                value = routine.cooldownSeconds,
                onValue = { it?.let { value -> actions.onCooldown(value.toInt()) } },
                variables = refs.variables,
                variableId = routine.vars[VariableSlots.COOLDOWN_SECONDS],
                onVariable = { actions.onVariable(VariableSlots.COOLDOWN_SECONDS, it) },
                decimal = false,
                tag = EditorTags.COOLDOWN,
            )
            routine.allBranches.forEachIndexed { branch, entry ->
                if (routine.branches.isNotEmpty()) {
                    BranchHeader(branch) { actions.onRemoveBranch(branch) }
                }
                ItemSection(
                    section = Section.TRIGGER, title = R.string.editor_triggers, hint = R.string.editor_triggers_hint,
                    items = entry.triggers.map(describer::trigger),
                    onAdd = { editing = Editing.Trigger(null, RoutineTemplates.triggers.first().create(refs), branch) },
                    onEdit = { editing = Editing.Trigger(it, entry.triggers[it], branch) },
                    onRemove = {
                        if (branch == 0) actions.onRemove(Section.TRIGGER, it) else actions.onBranchRemove(branch, Section.TRIGGER, it)
                    },
                    branch = branch,
                )
                ConditionTreeEditor(
                    title = R.string.editor_conditions,
                    hint = R.string.editor_conditions_hint,
                    root = ConditionTree.root(entry.conditions),
                    rootOperators = LogicOperator.entries,
                    refs = refs,
                    scope = EditorTags.conditionScope(branch),
                    onChange = { actions.onConditions(branch, ConditionTree.conditions(it)) },
                    scrollState = scrollState,
                )
            }
            AppButton(
                text = stringResource(R.string.editor_add_branch),
                role = AppButtonRole.Primary,
                variant = AppButtonVariant.Outlined,
                leadingIcon = Icons.Outlined.Add,
                onClick = actions.onAddBranch,
                modifier = Modifier.fillMaxWidth().testTag(EditorTags.ADD_BRANCH),
            )
            ItemSection(
                section = Section.ACTION, title = R.string.editor_actions, hint = R.string.editor_actions_hint,
                items = routine.actions.map(describer::action),
                onAdd = { editing = Editing.Action(null, RoutineTemplates.actions.first().create(refs)) },
                onEdit = { editing = Editing.Action(it, routine.actions[it]) },
                onRemove = { actions.onRemove(Section.ACTION, it) },
                onMove = actions.onMove,
            )
        }
    }
    when (val current = editing) {
        is Editing.Trigger -> ItemDialog(R.string.editor_triggers, RoutineTemplates.triggers, current.item, refs, {
            if (current.branch == 0) actions.onTrigger(current.index, it) else actions.onBranchTrigger(current.branch, current.index, it)
            editing = null
        }, { editing = null }) { item, change -> TriggerFields(item, refs, change) }
        is Editing.Action -> ItemDialog(R.string.editor_actions, RoutineTemplates.actions, current.item, refs, {
            actions.onAction(current.index, it)
            editing = null
        }, { editing = null }) { item, change -> ActionFields(item, refs, change) }
        null -> Unit
    }
}

@Composable
private fun AiCard(configured: Boolean, ai: AiState, actions: EditorActions) {
    var description by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    AppSectionCard(title = stringResource(R.string.editor_ai_title), icon = Icons.Outlined.AutoAwesome) {
        if (!configured) {
            Text(stringResource(R.string.editor_ai_not_configured), modifier = Modifier.testTag(EditorTags.AI_HINT))
            return@AppSectionCard
        }
        AppTextField(
            value = description,
            onValueChange = { description = it.take(com.wafflehq.lightdeck.domain.routine.RoutineAiGenerator.MAX_DESCRIPTION_LENGTH) },
            label = { Text(stringResource(R.string.editor_ai_input)) },
            minLines = 2,
            modifier = Modifier.fillMaxWidth().testTag(EditorTags.AI_INPUT),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
            AppButton(
                text = stringResource(R.string.editor_ai_run),
                role = AppButtonRole.Primary,
                variant = AppButtonVariant.Tonal,
                enabled = description.isNotBlank() && !ai.running,
                onClick = { actions.onGenerate(description) },
                modifier = Modifier.testTag(EditorTags.AI_RUN),
            )
            if (ai.running) AppCircularProgress()
        }
        ai.error?.let {
            AppBanner(
                text = GeminiErrorMessages.format(context, it),
                role = AppBannerRole.Error,
                onClick = actions.onDismissAiError,
                modifier = Modifier.fillMaxWidth().testTag(EditorTags.AI_ERROR),
            )
        }
    }
}

@Composable
private fun BranchHeader(branch: Int, onRemove: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(if (branch == 0) R.string.editor_branch_first else R.string.editor_branch_next, branch + 1),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        if (branch > 0) {
            AppIconButton(
                icon = Icons.Outlined.Delete, contentDescription = stringResource(R.string.editor_remove_branch), role = AppButtonRole.Error,
                onClick = onRemove, modifier = Modifier.testTag(EditorTags.removeBranch(branch)),
            )
        }
    }
}

@Composable
internal fun ItemSection(
    section: Section,
    title: Int,
    hint: Int,
    items: List<UiText>,
    onAdd: () -> Unit,
    onEdit: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onMove: ((Int, Int) -> Unit)? = null,
    branch: Int = 0,
) {
    AppSectionCard(title = stringResource(title)) {
        if (items.isEmpty()) Text(stringResource(hint), style = MaterialTheme.typography.bodySmall)
        items.forEachIndexed { index, text ->
            AppCard(onClick = { onEdit(index) }, modifier = Modifier.fillMaxWidth().testTag(EditorTags.item(section, index, branch))) {
                Row(modifier = Modifier.padding(AppSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                    Text(text.resolve(), modifier = Modifier.weight(1f).padding(start = AppSpacing.sm))
                    if (onMove != null) {
                        AppIconButton(
                            icon = Icons.Outlined.ArrowUpward, contentDescription = stringResource(R.string.editor_move_up), role = AppButtonRole.Neutral,
                            enabled = index > 0, onClick = { onMove(index, -1) }, modifier = Modifier.testTag(EditorTags.up(index)),
                        )
                        AppIconButton(
                            icon = Icons.Outlined.ArrowDownward, contentDescription = stringResource(R.string.editor_move_down), role = AppButtonRole.Neutral,
                            enabled = index < items.lastIndex, onClick = { onMove(index, 1) }, modifier = Modifier.testTag(EditorTags.down(index)),
                        )
                    }
                    AppIconButton(
                        icon = Icons.Outlined.Delete, contentDescription = stringResource(R.string.editor_remove), role = AppButtonRole.Error,
                        onClick = { onRemove(index) }, modifier = Modifier.testTag(EditorTags.remove(section, index, branch)),
                    )
                }
            }
        }
        AppButton(
            text = stringResource(R.string.editor_add),
            role = AppButtonRole.Primary,
            variant = AppButtonVariant.Outlined,
            leadingIcon = Icons.Outlined.Add,
            onClick = onAdd,
            modifier = Modifier.fillMaxWidth().testTag(EditorTags.add(section, branch)),
        )
    }
}

@Composable
internal fun <T : Any> ItemDialog(
    title: Int,
    types: List<ItemType<T>>,
    initial: T,
    refs: RoutineReferences,
    onSave: (T) -> Unit,
    onDismiss: () -> Unit,
    fields: @Composable (T, (T) -> Unit) -> Unit,
) {
    var item by remember(initial) { mutableStateOf(initial) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        confirmButton = {
            AppButton(
                text = stringResource(R.string.label_apply), role = AppButtonRole.Primary,
                onClick = { onSave(item) }, modifier = Modifier.testTag(EditorTags.ITEM_SAVE),
            )
        },
        dismissButton = {
            AppButton(
                text = stringResource(R.string.label_cancel), role = AppButtonRole.Neutral, variant = AppButtonVariant.Text,
                onClick = onDismiss, modifier = Modifier.testTag(EditorTags.ITEM_CANCEL),
            )
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
            ) {
                ChoiceField(
                    label = stringResource(R.string.field_type),
                    options = types,
                    selected = RoutineTemplates.typeOf(types, item),
                    optionLabel = { UiText.Res(it.labelRes) },
                    onSelect = { type -> if (!type.type.isInstance(item)) item = type.create(refs) },
                    tag = EditorTags.ITEM_TYPE,
                )
                fields(item) { item = it }
            }
        },
    )
}

@Composable
private fun issueText(issue: RoutineIssue): String {
    val part = stringResource(
        when (issue.part) {
            RoutinePart.ROUTINE -> R.string.issue_part_routine
            RoutinePart.TRIGGER -> R.string.issue_part_trigger
            RoutinePart.CONDITION -> R.string.issue_part_condition
            RoutinePart.ACTION -> R.string.issue_part_action
        },
    )
    val position = if (issue.index >= 0) " ${issue.index + 1}" else ""
    val text = stringResource(R.string.issue_format, part + position, stringResource(issueCodeLabel(issue.code)))
    return if (issue.branch == 0) text else stringResource(R.string.issue_branch, issue.branch + 1, text)
}

fun issueCodeLabel(code: RoutineIssueCode): Int = when (code) {
    RoutineIssueCode.NAME_BLANK -> R.string.issue_name_blank
    RoutineIssueCode.NAME_TOO_LONG -> R.string.issue_name_too_long
    RoutineIssueCode.NO_TRIGGER -> R.string.issue_no_trigger
    RoutineIssueCode.NO_ACTION -> R.string.issue_no_action
    RoutineIssueCode.TOO_MANY_ENTRIES -> R.string.issue_too_many
    RoutineIssueCode.INVALID_TIME -> R.string.issue_invalid_time
    RoutineIssueCode.NO_DAYS -> R.string.issue_no_days
    RoutineIssueCode.OFFSET_OUT_OF_RANGE -> R.string.issue_offset
    RoutineIssueCode.INTERVAL_OUT_OF_RANGE -> R.string.issue_interval
    RoutineIssueCode.MINUTES_OUT_OF_RANGE -> R.string.issue_minutes
    RoutineIssueCode.MISSING_REFERENCE -> R.string.issue_missing_reference
    RoutineIssueCode.VALUE_OUT_OF_RANGE -> R.string.issue_value
    RoutineIssueCode.UNKNOWN_BUTTON_EVENT -> R.string.issue_button_event
    RoutineIssueCode.EMPTY_LIGHT_COMMAND -> R.string.issue_empty_command
    RoutineIssueCode.DELAY_OUT_OF_RANGE -> R.string.issue_delay
    RoutineIssueCode.COOLDOWN_OUT_OF_RANGE -> R.string.issue_cooldown
    RoutineIssueCode.EMPTY_GROUP -> R.string.issue_empty_group
    RoutineIssueCode.GROUP_TOO_DEEP -> R.string.issue_group_too_deep
    RoutineIssueCode.UNKNOWN_VARIABLE -> R.string.issue_unknown_variable
}
