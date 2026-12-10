package com.wafflehq.lightdeck.ui.routines

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.DragIndicator
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.ConditionGroup
import com.wafflehq.homeserver.shared.routine.LogicOperator
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.ConditionRow
import com.wafflehq.lightdeck.domain.routine.ConditionTree
import com.wafflehq.lightdeck.domain.routine.RoutineDescriber
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.lightdeck.domain.routine.RoutineTemplates
import com.wafflehq.lightdeck.ui.components.ChoiceField
import com.wafflehq.lightdeck.ui.components.resolve
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.button.AppIconButton
import com.wafflehq.lib.uicore.components.AppAssistChip
import com.wafflehq.lib.uicore.components.AppCard
import com.wafflehq.lib.uicore.components.AppLabelChip
import com.wafflehq.lib.uicore.components.AppSectionCard
import com.wafflehq.lib.uicore.components.DragReorderableList
import com.wafflehq.lib.uicore.menu.AppDropdownMenu
import com.wafflehq.lib.uicore.menu.AppDropdownMenuItem
import com.wafflehq.lib.uicore.theme.AppSpacing

object ConditionTreeTags {
    const val MENU_ADD = "tree_menu_add"
    const val MENU_ADD_GROUP = "tree_menu_add_group"
    const val MENU_WRAP = "tree_menu_wrap"
    const val MENU_UNWRAP = "tree_menu_unwrap"
    const val MENU_DELETE = "tree_menu_delete"
    fun rootOperator(scope: String) = "tree_root_operator_$scope"
    fun formula(scope: String) = "tree_formula_$scope"
    fun add(scope: String) = "tree_add_$scope"
    fun addGroup(scope: String) = "tree_add_group_$scope"
    fun row(scope: String, path: List<Int>) = "tree_row_${scope}_${id(path)}"
    fun close(scope: String, path: List<Int>) = "tree_close_${scope}_${id(path)}"
    fun handle(scope: String, path: List<Int>) = "tree_handle_${scope}_${id(path)}"
    fun menu(scope: String, path: List<Int>) = "tree_menu_${scope}_${id(path)}"
    fun operator(scope: String, path: List<Int>) = "tree_operator_${scope}_${id(path)}"
    fun operatorOption(operator: LogicOperator) = "tree_operator_option_${operator.name}"
    private fun id(path: List<Int>) = path.joinToString("_")
}

private data class TreeEdit(val path: List<Int>?, val parent: List<Int>, val condition: ConditionDto)

private class TreeActions(
    val root: ConditionGroup,
    val onChange: (ConditionGroup) -> Unit,
    val onEdit: (TreeEdit) -> Unit,
    val newCondition: () -> ConditionDto,
) {
    fun change(updated: ConditionGroup) {
        if (ConditionTree.fits(updated)) onChange(updated)
    }

    fun newGroup(): ConditionGroup = ConditionGroup(LogicOperator.ANY, listOf(newCondition()))

    fun canAddGroup(parent: List<Int>): Boolean = ConditionTree.fits(ConditionTree.append(root, parent, newGroup()))

    fun canWrap(path: List<Int>): Boolean = ConditionTree.fits(ConditionTree.wrap(root, path))
}

@Composable
fun ConditionTreeEditor(
    title: Int,
    hint: Int,
    root: ConditionGroup,
    rootOperators: List<LogicOperator>,
    refs: RoutineReferences,
    scope: String,
    onChange: (ConditionGroup) -> Unit,
    scrollState: ScrollState? = null,
    newCondition: (RoutineReferences) -> ConditionDto = { RoutineTemplates.conditions.first().create(it) },
) {
    var editing by remember { mutableStateOf<TreeEdit?>(null) }
    var collapsed by remember { mutableStateOf<List<Int>?>(null) }
    var draggedKey by remember { mutableStateOf<String?>(null) }
    val describer = RoutineDescriber(refs)
    val actions = TreeActions(root, onChange, { editing = it }, { newCondition(refs) })
    val rows = ConditionTree.rows(root, collapsed)
    AppSectionCard(title = stringResource(title)) {
        if (root.conditions.size > 1 && rootOperators.size > 1) {
            ChoiceField(
                stringResource(R.string.tree_root_operator), rootOperators, root.operator,
                { UiText.Res(RoutineDescriber.operatorLabel(it)) },
                { onChange(ConditionTree.setOperator(root, emptyList(), it)) }, tag = ConditionTreeTags.rootOperator(scope),
            )
        }
        if (root.conditions.isEmpty()) {
            Text(stringResource(hint), style = MaterialTheme.typography.bodySmall)
        } else {
            Text(
                stringResource(R.string.formula_preview, describer.formula(root).resolve()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(ConditionTreeTags.formula(scope)),
            )
        }
        DragReorderableList(
            items = rows,
            keyOf = { it.key },
            onOrderChanged = { reordered ->
                val dragged = reordered.firstOrNull { it.key == draggedKey }
                draggedKey = null
                if (dragged is ConditionRow.Open && !dragged.collapsed) return@DragReorderableList
                ConditionTree.rebuild(root.operator, reordered)?.let(actions::change)
            },
            itemSpacing = AppSpacing.sm,
            onDragMove = { row, _, _ ->
                draggedKey = row.key
                if (row is ConditionRow.Open && collapsed != row.path) collapsed = row.path
                false
            },
            onDragEnd = {
                collapsed = null
                false
            },
            onDragCancel = {
                collapsed = null
                draggedKey = null
            },
            autoScrollState = scrollState,
        ) { row, _, _, handle ->
            Box(modifier = Modifier.fillMaxWidth().padding(start = AppSpacing.lg * row.depth)) {
                when (row) {
                    is ConditionRow.Leaf -> LeafRow(row, describer, scope, handle, actions)
                    is ConditionRow.Open -> OpenRow(row, describer, scope, handle, actions)
                    is ConditionRow.Close -> Text(
                        stringResource(R.string.tree_close),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = AppSpacing.sm).testTag(ConditionTreeTags.close(scope, row.path)),
                    )
                }
            }
        }
        if (rows.size > 1) {
            Text(stringResource(R.string.tree_drag_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), modifier = Modifier.fillMaxWidth()) {
            AppButton(
                text = stringResource(R.string.tree_add_condition),
                role = AppButtonRole.Primary,
                variant = AppButtonVariant.Outlined,
                leadingIcon = Icons.Outlined.Add,
                onClick = { editing = TreeEdit(null, emptyList(), newCondition(refs)) },
                modifier = Modifier.weight(1f).testTag(ConditionTreeTags.add(scope)),
            )
            AppButton(
                text = stringResource(R.string.tree_add_group),
                role = AppButtonRole.Primary,
                variant = AppButtonVariant.Outlined,
                leadingIcon = Icons.Outlined.Add,
                enabled = actions.canAddGroup(emptyList()),
                onClick = { actions.change(ConditionTree.append(root, emptyList(), actions.newGroup())) },
                modifier = Modifier.weight(1f).testTag(ConditionTreeTags.addGroup(scope)),
            )
        }
    }
    editing?.let { current ->
        ItemDialog(
            R.string.editor_conditions, RoutineTemplates.conditions, current.condition, refs,
            onSave = { saved ->
                val path = current.path
                actions.change(if (path == null) ConditionTree.append(root, current.parent, saved) else ConditionTree.replace(root, path, saved))
                editing = null
            },
            onDismiss = { editing = null },
        ) { item, change -> ConditionFields(item, refs, change) }
    }
}

@Composable
private fun DragHandle(modifier: Modifier, scope: String, path: List<Int>) {
    Icon(
        Icons.Outlined.DragIndicator,
        contentDescription = stringResource(R.string.tree_drag),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.testTag(ConditionTreeTags.handle(scope, path)).padding(AppSpacing.xs),
    )
}

@Composable
private fun Connector(operator: LogicOperator?) {
    if (operator == null) return
    AppLabelChip(
        text = stringResource(RoutineDescriber.connectorLabel(operator)),
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )
}

@Composable
private fun LeafRow(row: ConditionRow.Leaf, describer: RoutineDescriber, scope: String, handle: Modifier, actions: TreeActions) {
    AppCard(
        onClick = { actions.onEdit(TreeEdit(row.path, emptyList(), row.condition)) },
        modifier = Modifier.fillMaxWidth().testTag(ConditionTreeTags.row(scope, row.path)),
    ) {
        Row(
            modifier = Modifier.padding(AppSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            DragHandle(handle, scope, row.path)
            Connector(row.connector)
            Text(describer.condition(row.condition).resolve(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            RowMenu(scope, row.path) { dismiss ->
                AppDropdownMenuItem(
                    text = { Text(stringResource(R.string.tree_wrap)) },
                    enabled = actions.canWrap(row.path),
                    onClick = {
                        dismiss()
                        actions.change(ConditionTree.wrap(actions.root, row.path))
                    },
                    modifier = Modifier.testTag(ConditionTreeTags.MENU_WRAP),
                )
                AppDropdownMenuItem(
                    text = { Text(stringResource(R.string.editor_remove)) },
                    onClick = {
                        dismiss()
                        actions.change(ConditionTree.remove(actions.root, row.path))
                    },
                    modifier = Modifier.testTag(ConditionTreeTags.MENU_DELETE),
                )
            }
        }
    }
}

@Composable
private fun OpenRow(row: ConditionRow.Open, describer: RoutineDescriber, scope: String, handle: Modifier, actions: TreeActions) {
    Row(
        modifier = Modifier.fillMaxWidth().testTag(ConditionTreeTags.row(scope, row.path)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
    ) {
        DragHandle(handle, scope, row.path)
        Connector(row.connector)
        if (row.collapsed) {
            Text(describer.condition(row.group).resolve(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            return@Row
        }
        Text(
            stringResource(if (row.group.operator == LogicOperator.NONE) R.string.tree_open_not else R.string.tree_open),
            style = MaterialTheme.typography.titleMedium,
        )
        OperatorChip(row, scope, actions)
        Box(modifier = Modifier.weight(1f))
        RowMenu(scope, row.path) { dismiss ->
            AppDropdownMenuItem(
                text = { Text(stringResource(R.string.tree_add_condition_inside)) },
                onClick = {
                    dismiss()
                    actions.onEdit(TreeEdit(null, row.path, actions.newCondition()))
                },
                modifier = Modifier.testTag(ConditionTreeTags.MENU_ADD),
            )
            AppDropdownMenuItem(
                text = { Text(stringResource(R.string.tree_add_group_inside)) },
                enabled = actions.canAddGroup(row.path),
                onClick = {
                    dismiss()
                    actions.change(ConditionTree.append(actions.root, row.path, actions.newGroup()))
                },
                modifier = Modifier.testTag(ConditionTreeTags.MENU_ADD_GROUP),
            )
            AppDropdownMenuItem(
                text = { Text(stringResource(R.string.tree_unwrap)) },
                onClick = {
                    dismiss()
                    actions.change(ConditionTree.unwrap(actions.root, row.path))
                },
                modifier = Modifier.testTag(ConditionTreeTags.MENU_UNWRAP),
            )
            AppDropdownMenuItem(
                text = { Text(stringResource(R.string.tree_delete_group)) },
                onClick = {
                    dismiss()
                    actions.change(ConditionTree.remove(actions.root, row.path))
                },
                modifier = Modifier.testTag(ConditionTreeTags.MENU_DELETE),
            )
        }
    }
}

@Composable
private fun OperatorChip(row: ConditionRow.Open, scope: String, actions: TreeActions) {
    var open by remember { mutableStateOf(false) }
    Box {
        AppAssistChip(
            onClick = { open = true },
            label = { Text(stringResource(RoutineDescriber.groupOperatorLabel(row.group.operator))) },
            trailingIcon = { Icon(Icons.Outlined.ArrowDropDown, contentDescription = stringResource(R.string.tree_choose_operator)) },
            modifier = Modifier.testTag(ConditionTreeTags.operator(scope, row.path)),
        )
        AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            LogicOperator.entries.forEach { operator ->
                AppDropdownMenuItem(
                    text = { Text(stringResource(RoutineDescriber.operatorLabel(operator))) },
                    selected = operator == row.group.operator,
                    onClick = {
                        open = false
                        actions.change(ConditionTree.setOperator(actions.root, row.path, operator))
                    },
                    modifier = Modifier.testTag(ConditionTreeTags.operatorOption(operator)),
                )
            }
        }
    }
}

@Composable
private fun RowMenu(scope: String, path: List<Int>, items: @Composable (dismiss: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AppIconButton(
            icon = Icons.Outlined.MoreVert,
            contentDescription = stringResource(R.string.tree_more),
            role = AppButtonRole.Neutral,
            onClick = { open = true },
            modifier = Modifier.testTag(ConditionTreeTags.menu(scope, path)),
        )
        AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items { open = false }
        }
    }
}
