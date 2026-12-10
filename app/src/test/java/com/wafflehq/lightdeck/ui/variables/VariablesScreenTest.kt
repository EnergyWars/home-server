package com.wafflehq.lightdeck.ui.variables

import android.app.Application
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.homeserver.shared.model.VariableValidator
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.ui.components.Shell
import com.wafflehq.lightdeck.ui.components.StatusTags
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.testutil.tap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w320dp-h1200dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VariablesScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val temp = VariableDto("v1", "temp", 21.5)
    private val idle = VariableDto("v2", "idle", 5.0)
    private val calls = mutableListOf<String>()
    private val actions = VariablesActions(
        onSave = { id, name, value -> calls += "save $id $name $value" },
        onDelete = { calls += "delete $it" },
        onDismissError = { calls += "dismiss" },
    )

    private fun show(state: VariablesState, error: UiText? = null) {
        rule.setThemedContent { VariablesContent(Shell(), state, error, false, actions) }
    }

    @Test
    fun `list shows values usage and an empty hint`() {
        show(VariablesState(listOf(temp, idle), mapOf(temp.id to listOf("Heating", "Window open"))))

        rule.onNodeWithTag(VariablesTags.value(temp.id)).assertTextContains("21.5")
        rule.onNodeWithText(string(R.string.variables_used_in, "Heating, Window open")).assertExists()
        rule.onNodeWithText(string(R.string.variables_unused)).assertExists()
        rule.onNodeWithText(string(R.string.variables_empty)).assertDoesNotExist()
    }

    @Test
    fun `empty and loading states`() {
        show(VariablesState(emptyList()))
        rule.onNodeWithText(string(R.string.variables_empty)).assertExists()
        rule.onNodeWithTag(VariablesTags.ADD).assertExists()
    }

    @Test
    fun `add button waits for the list`() {
        show(VariablesState(null), error = UiText.Res(R.string.error_network))

        rule.onNodeWithTag(VariablesTags.ADD).assertDoesNotExist()
        rule.onNodeWithTag(StatusTags.ERROR).performClick()
        assertEquals(listOf("dismiss"), calls)
    }

    @Test
    fun `a new variable needs a free name and a valid number`() {
        show(VariablesState(listOf(temp)))

        rule.onNodeWithTag(VariablesTags.ADD).performClick()
        rule.onNodeWithTag(VariablesTags.SAVE).assertIsNotEnabled()
        rule.onNodeWithTag(VariablesTags.NAME).performTextReplacement("TEMP")
        rule.onNodeWithText(string(R.string.variable_name_taken)).assertExists()
        rule.onNodeWithTag(VariablesTags.NAME).performTextReplacement("night")
        rule.onNodeWithTag(VariablesTags.VALUE).performTextReplacement("2000000")
        rule.onNodeWithText(string(R.string.variable_value_invalid)).assertExists()
        rule.onNodeWithTag(VariablesTags.SAVE).assertIsNotEnabled()
        rule.onNodeWithTag(VariablesTags.VALUE).performTextReplacement("17,5")
        rule.onNodeWithTag(VariablesTags.SAVE).assertIsEnabled().performClick()

        assertEquals(listOf("save null night 17.5"), calls)
    }

    @Test
    fun `a variable is edited cancelled and deleted`() {
        show(VariablesState(listOf(temp, idle)))

        rule.onNodeWithTag(VariablesTags.card(temp.id)).tap()
        rule.onNodeWithTag(VariablesTags.VALUE).performTextReplacement("22")
        rule.onNodeWithTag(VariablesTags.SAVE).performClick()
        rule.onNodeWithTag(VariablesTags.card(idle.id)).tap()
        rule.onNodeWithTag(VariablesTags.CANCEL).performClick()
        rule.onNodeWithTag(VariablesTags.delete(idle.id)).tap()
        rule.onNodeWithText("Delete").performClick()

        assertEquals(listOf("save v1 temp 22.0", "delete v2"), calls)
    }

    @Test
    fun `form checks`() {
        assertTrue(nameTaken(listOf(temp), null, " Temp "))
        assertFalse(nameTaken(listOf(temp), temp.id, "temp"))
        assertFalse(valueAllowed(null))
        assertTrue(valueAllowed(-VariableValidator.MAX_ABS_VALUE))
        assertFalse(valueAllowed(VariableValidator.MAX_ABS_VALUE + 1))
    }
}
