package com.wafflehq.lightdeck.ui.components

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextReplacement
import com.wafflehq.homeserver.shared.model.VariableDto
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.testutil.tap
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VariableNumberFieldTest {
    @get:Rule
    val rule = createComposeRule()

    private val temp = VariableDto("v1", "temp", 21.5)
    private val night = VariableDto("v2", "night", 17.0)
    private val values = mutableListOf<Double?>()
    private val chosen = mutableListOf<String?>()
    private var bound by mutableStateOf<String?>(null)

    private fun show(variables: List<VariableDto>, value: Number? = 20) {
        rule.setThemedContent {
            VariableNumberField(
                label = "Celsius",
                value = value,
                onValue = { values += it },
                variables = variables,
                variableId = bound,
                onVariable = {
                    chosen += it
                    bound = it
                },
                tag = TAG,
            )
        }
    }

    @Test
    fun `without variables it is a plain number field`() {
        show(emptyList())

        rule.onNodeWithTag(TAG).performTextReplacement("22,5")
        rule.onNodeWithTag(VariableFieldTags.picker(TAG)).assertDoesNotExist()

        assertEquals(listOf<Double?>(22.5), values)
    }

    @Test
    fun `a variable can be chosen and replaced by a fixed number`() {
        show(listOf(temp, night))

        rule.onNodeWithTag(TAG).performTextReplacement("19")
        rule.onNodeWithTag(VariableFieldTags.picker(TAG)).tap()
        rule.onNodeWithTag(VariableFieldTags.FIXED).assertDoesNotExist()
        rule.onNodeWithTag(VariableFieldTags.option(night.id)).tap()
        rule.onNodeWithTag(TAG).assertTextContains(string(R.string.variable_bound, "night", "20"))
        rule.onNodeWithTag(VariableFieldTags.picker(TAG)).tap()
        rule.onNodeWithTag(VariableFieldTags.FIXED).tap()

        assertEquals(listOf<Double?>(19.0), values)
        assertEquals(listOf(night.id, null), chosen)
    }

    @Test
    fun `a missing variable is marked`() {
        bound = "gone"
        show(listOf(temp), value = null)

        rule.onNodeWithTag(TAG).assertTextContains(string(R.string.variable_unknown))
    }

    private companion object {
        const val TAG = "field"
    }
}
