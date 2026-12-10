package com.wafflehq.lightdeck.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.routine.RoutineDescriber
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppIconButton
import com.wafflehq.lib.uicore.components.AppTextField
import com.wafflehq.lib.uicore.menu.AppDropdownMenu
import com.wafflehq.lib.uicore.menu.AppDropdownMenuItem

object VariableFieldTags {
    const val FIXED = "variable_option_fixed"
    fun picker(tag: String?) = "${tag.orEmpty()}_variable"
    fun option(id: String) = "variable_option_$id"
}

@Composable
fun VariableNumberField(
    label: String,
    value: Number?,
    onValue: (Double?) -> Unit,
    variables: List<VariableDto>,
    variableId: String?,
    onVariable: (String?) -> Unit,
    modifier: Modifier = Modifier,
    decimal: Boolean = true,
    tag: String? = null,
) {
    if (variableId == null && variables.isEmpty()) {
        NumberField(label, value, onValue, modifier, decimal, tag)
        return
    }
    val picker: @Composable () -> Unit = { VariablePicker(variables, variableId, onVariable, tag) }
    if (variableId == null) {
        NumberField(label, value, onValue, modifier, decimal, tag, trailingIcon = picker)
        return
    }
    val variable = variables.firstOrNull { it.id == variableId }
    val shown = value?.let { RoutineDescriber.number(it.toDouble()) }.orEmpty()
    AppTextField(
        value = variable?.let { stringResource(R.string.variable_bound, it.name, shown) } ?: stringResource(R.string.variable_unknown),
        onValueChange = {},
        readOnly = true,
        isError = variable == null,
        label = { Text(label) },
        singleLine = true,
        trailingIcon = picker,
        modifier = modifier.fillMaxWidth().let { if (tag != null) it.testTag(tag) else it },
    )
}

@Composable
private fun VariablePicker(variables: List<VariableDto>, selected: String?, onVariable: (String?) -> Unit, tag: String?) {
    var open by remember { mutableStateOf(false) }
    Box {
        AppIconButton(
            icon = Icons.Outlined.DataObject,
            contentDescription = stringResource(R.string.variable_choose),
            role = AppButtonRole.Primary,
            onClick = { open = true },
            modifier = Modifier.testTag(VariableFieldTags.picker(tag)),
        )
        AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (selected != null) {
                AppDropdownMenuItem(
                    text = { Text(stringResource(R.string.variable_fixed)) },
                    onClick = {
                        open = false
                        onVariable(null)
                    },
                    modifier = Modifier.testTag(VariableFieldTags.FIXED),
                )
            }
            variables.forEach { variable ->
                AppDropdownMenuItem(
                    text = { Text(stringResource(R.string.variable_option, variable.name, RoutineDescriber.number(variable.value))) },
                    selected = variable.id == selected,
                    onClick = {
                        open = false
                        onVariable(variable.id)
                    },
                    modifier = Modifier.testTag(VariableFieldTags.option(variable.id)),
                )
            }
        }
    }
}
