package com.wafflehq.lightdeck.ui.locks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wafflehq.homeserver.shared.heating.HeatingLockIssue
import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.model.LockOffMode
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.ConditionGroup
import com.wafflehq.homeserver.shared.routine.ContactCondition
import com.wafflehq.homeserver.shared.routine.LogicOperator
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.trv.Thermostat
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RoutineReferences
import com.wafflehq.lightdeck.domain.routine.RoutineTemplates
import com.wafflehq.lightdeck.ui.components.BusyIndicator
import com.wafflehq.lightdeck.ui.components.ChoiceField
import com.wafflehq.lightdeck.ui.components.ErrorBanner
import com.wafflehq.lightdeck.ui.components.VariableNumberField
import com.wafflehq.homeserver.shared.routine.VariableSlots
import com.wafflehq.lightdeck.ui.components.SwitchLine
import com.wafflehq.lightdeck.ui.components.TextInput
import com.wafflehq.lightdeck.ui.routines.ConditionTreeEditor
import com.wafflehq.lib.navigation.settings.EditorScaffold
import com.wafflehq.lib.uicore.components.AppBanner
import com.wafflehq.lib.uicore.components.AppBannerRole
import com.wafflehq.lib.uicore.components.AppSectionCard
import com.wafflehq.lib.uicore.theme.AppSpacing

object LockEditorTags {
    const val ROOT = "lock_editor_root"
    const val NAME = "lock_editor_name"
    const val ENABLED = "lock_editor_enabled"
    const val CONDITION_SCOPE = "lock"
    const val ALL_THERMOSTATS = "lock_editor_all_thermostats"
    const val DELAY = "lock_editor_delay"
    const val RELEASE_DELAY = "lock_editor_release_delay"
    const val OFF_MODE = "lock_editor_off_mode"
    const val RESTORE = "lock_editor_restore"
    const val CHILD_LOCK = "lock_editor_child_lock"
    const val SENSOR_MISSING = "lock_editor_sensor_missing"
    const val ISSUES = "lock_editor_issues"
    fun thermostat(address: String) = "lock_editor_thermostat_$address"
}

data class LockEditorActions(
    val onBack: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onName: (String) -> Unit = {},
    val onChange: ((HeatingLockDto) -> HeatingLockDto) -> Unit = {},
    val onVariable: (String, String?) -> Unit = { _, _ -> },
    val onAllThermostats: (Boolean) -> Unit = {},
    val onThermostat: (String, Boolean) -> Unit = { _, _ -> },
    val onDismissError: () -> Unit = {},
)

@Composable
fun HeatingLockEditorRoute(onBack: () -> Unit, viewModel: HeatingLockEditorViewModel = hiltViewModel()) {
    val editor by viewModel.editor.collectAsStateWithLifecycle()
    val refs by viewModel.references.collectAsStateWithLifecycle()
    val thermostats by viewModel.thermostats.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    LaunchedEffect(editor.saved) { if (editor.saved) onBack() }
    HeatingLockEditorContent(
        viewModel.isNew, editor, refs, thermostats, error, busy,
        LockEditorActions(
            onBack = onBack,
            onSave = viewModel::save,
            onName = viewModel::setName,
            onChange = viewModel::update,
            onVariable = viewModel::bindVariable,
            onAllThermostats = viewModel::setAllThermostats,
            onThermostat = viewModel::toggleThermostat,
            onDismissError = viewModel::dismissError,
        ),
    )
}

fun lockIssueLabel(issue: HeatingLockIssue): Int = when (issue) {
    HeatingLockIssue.NAME_BLANK -> R.string.issue_name_blank
    HeatingLockIssue.NAME_TOO_LONG -> R.string.issue_name_too_long
    HeatingLockIssue.NO_CONDITION -> R.string.lock_issue_no_condition
    HeatingLockIssue.TOO_MANY_ENTRIES -> R.string.issue_too_many
    HeatingLockIssue.INVALID_CONDITION -> R.string.lock_issue_invalid_condition
    HeatingLockIssue.MISSING_VALVE -> R.string.lock_issue_missing_valve
    HeatingLockIssue.DELAY_OUT_OF_RANGE -> R.string.issue_delay
    HeatingLockIssue.UNKNOWN_VARIABLE -> R.string.issue_unknown_variable
}

fun offModeLabel(mode: LockOffMode): Int = when (mode) {
    LockOffMode.FROST -> R.string.lock_off_frost
    LockOffMode.CLOSE -> R.string.lock_off_close
}

@Composable
fun HeatingLockEditorContent(
    isNew: Boolean,
    editor: LockEditorState,
    refs: RoutineReferences,
    thermostats: List<Thermostat>,
    error: UiText?,
    busy: Boolean,
    actions: LockEditorActions,
) {
    val lock = editor.lock
    val scrollState = rememberScrollState()
    EditorScaffold(
        title = stringResource(if (isNew) R.string.lock_title_new else R.string.lock_title_edit),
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
                .testTag(LockEditorTags.ROOT),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
        ) {
            BusyIndicator(busy)
            ErrorBanner(error, actions.onDismissError)
            if (editor.issues.isNotEmpty()) {
                val texts = editor.issues.map { stringResource(lockIssueLabel(it)) }
                AppBanner(text = texts.joinToString("\n"), role = AppBannerRole.Warning, modifier = Modifier.fillMaxWidth().testTag(LockEditorTags.ISSUES))
            }
            TextInput(stringResource(R.string.editor_name), lock.name, actions.onName, tag = LockEditorTags.NAME)
            SwitchLine(stringResource(R.string.editor_enabled), lock.enabled, { value -> actions.onChange { it.copy(enabled = value) } }, tag = LockEditorTags.ENABLED)
            ConditionTreeEditor(
                title = R.string.lock_conditions,
                hint = R.string.lock_conditions_hint,
                root = ConditionGroup(if (lock.requireAll) LogicOperator.ALL else LogicOperator.ANY, lock.conditions),
                rootOperators = listOf(LogicOperator.ALL, LogicOperator.ANY),
                refs = refs,
                scope = LockEditorTags.CONDITION_SCOPE,
                onChange = { root -> actions.onChange { it.copy(conditions = root.conditions, requireAll = root.operator == LogicOperator.ALL) } },
                scrollState = scrollState,
                newCondition = ::defaultCondition,
            )
            ThermostatSection(editor, thermostats, actions)
            BehaviourSection(lock, refs, actions)
        }
    }
}

private fun defaultCondition(refs: RoutineReferences): ConditionDto {
    val contact = RoutineTemplates.conditions.first { it.type == ContactCondition::class }
    return contact.create(refs)
}

@Composable
private fun ThermostatSection(editor: LockEditorState, thermostats: List<Thermostat>, actions: LockEditorActions) {
    AppSectionCard(title = stringResource(R.string.lock_thermostats)) {
        SwitchLine(stringResource(R.string.lock_all_thermostats), editor.allThermostats, actions.onAllThermostats, tag = LockEditorTags.ALL_THERMOSTATS)
        if (!editor.allThermostats) {
            val known = thermostats.map { it.device.address to it.device.name }
            val unknown = editor.lock.valves
                .filter { address -> known.none { it.first.equals(address, ignoreCase = true) } }
                .map { it to it }
            (known + unknown).forEach { (address, name) ->
                SwitchLine(
                    name,
                    editor.lock.valves.any { it.equals(address, ignoreCase = true) },
                    { actions.onThermostat(address, it) },
                    tag = LockEditorTags.thermostat(address),
                )
            }
        }
    }
}

@Composable
private fun BehaviourSection(lock: HeatingLockDto, refs: RoutineReferences, actions: LockEditorActions) {
    AppSectionCard(title = stringResource(R.string.lock_behaviour)) {
        VariableNumberField(
            label = stringResource(R.string.lock_delay),
            value = lock.delaySeconds,
            onValue = { value -> value?.let { seconds -> actions.onChange { it.copy(delaySeconds = seconds.toInt()) } } },
            variables = refs.variables,
            variableId = lock.vars[VariableSlots.DELAY_SECONDS],
            onVariable = { actions.onVariable(VariableSlots.DELAY_SECONDS, it) },
            decimal = false,
            tag = LockEditorTags.DELAY,
        )
        VariableNumberField(
            label = stringResource(R.string.lock_release_delay),
            value = lock.releaseDelaySeconds,
            onValue = { value -> value?.let { seconds -> actions.onChange { it.copy(releaseDelaySeconds = seconds.toInt()) } } },
            variables = refs.variables,
            variableId = lock.vars[VariableSlots.RELEASE_DELAY_SECONDS],
            onVariable = { actions.onVariable(VariableSlots.RELEASE_DELAY_SECONDS, it) },
            decimal = false,
            tag = LockEditorTags.RELEASE_DELAY,
        )
        ChoiceField(
            stringResource(R.string.lock_off_mode), LockOffMode.entries, lock.offMode,
            { UiText.Res(offModeLabel(it)) },
            { mode -> actions.onChange { it.copy(offMode = mode) } }, tag = LockEditorTags.OFF_MODE,
        )
        SwitchLine(stringResource(R.string.lock_restore), lock.restore, { value -> actions.onChange { it.copy(restore = value) } }, tag = LockEditorTags.RESTORE)
        SwitchLine(stringResource(R.string.lock_child_lock), lock.childLock, { value -> actions.onChange { it.copy(childLock = value) } }, tag = LockEditorTags.CHILD_LOCK)
        SwitchLine(
            stringResource(R.string.lock_sensor_missing), lock.lockWhenSensorMissing,
            { value -> actions.onChange { it.copy(lockWhenSensorMissing = value) } }, tag = LockEditorTags.SENSOR_MISSING,
        )
        Text(stringResource(R.string.lock_behaviour_hint), style = MaterialTheme.typography.bodySmall)
    }
}
