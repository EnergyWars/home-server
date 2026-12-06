package com.wafflehq.lightdeck.ui.group

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.model.LightColor
import com.wafflehq.lightdeck.domain.model.Preset
import com.wafflehq.lightdeck.domain.preset.PresetNameError
import com.wafflehq.lightdeck.testutil.preset
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.ui.components.COLOR_SWATCH_TAG
import com.wafflehq.lightdeck.ui.components.ColorChoices
import com.wafflehq.lightdeck.ui.components.ColorPalette
import com.wafflehq.lightdeck.ui.components.TEMPERATURE_SWATCH_TAG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PresetEditorDialogTest {

    @get:Rule
    val rule = createComposeRule()

    private val saved = mutableListOf<Preset>()
    private var dismissed = 0

    private fun show(initial: Preset, choices: ColorChoices = ColorChoices(153..500, supportsColor = true)) {
        rule.setThemedContent {
            PresetEditorDialog(initial, choices, PresetEditorActions(onSave = { saved += it }, onDismiss = { dismissed++ }))
        }
    }

    @Test
    fun `invalid names are rejected with a message`() {
        show(preset(Preset.NEW_ID, "ceiling", name = ""))

        rule.onNodeWithTag(PRESET_SAVE_TAG).performClick()
        rule.onNodeWithText(string(R.string.preset_error_empty)).assertIsDisplayed()

        rule.onNodeWithTag(PRESET_NAME_TAG).performTextReplacement("x".repeat(60))
        rule.onNodeWithText(string(R.string.preset_error_too_long)).assertIsDisplayed()
        rule.onNodeWithTag(PRESET_SAVE_TAG).performClick()
        assertTrue(saved.isEmpty())

        rule.onNodeWithText(string(R.string.action_cancel)).performClick()
        assertEquals(1, dismissed)
    }

    @Test
    fun `white and color modes store the chosen color`() {
        show(preset(5, "ceiling", name = " Cozy ", brightness = 40, color = null))

        rule.onNodeWithTag(PRESET_BRIGHTNESS_TAG).performSemanticsAction(SemanticsActions.SetProgress) { it(55.4f) }
        rule.onNodeWithTag(PRESET_MODE_TAG + PresetColorMode.WHITE.name).performClick()
        rule.onNodeWithTag(TEMPERATURE_SWATCH_TAG + "1").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag(PRESET_SAVE_TAG).performClick()

        rule.onNodeWithTag(PRESET_MODE_TAG + PresetColorMode.COLOR.name).performClick()
        rule.onNodeWithTag(COLOR_SWATCH_TAG + "2").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag(PRESET_SAVE_TAG).performClick()

        rule.onNodeWithTag(PRESET_MODE_TAG + PresetColorMode.KEEP.name).performClick()
        rule.onNodeWithTag(PRESET_SAVE_TAG).performClick()

        assertEquals("Cozy", saved[0].name)
        assertEquals(55, saved[0].brightness)
        assertEquals(ColorPalette.temperatures(153..500)[1], saved[0].color)
        assertEquals(ColorPalette.colors()[2], saved[1].color)
        assertNull(saved[2].color)
    }

    @Test
    fun `modes are hidden for lights without color support`() {
        show(preset(5, "desk", color = LightColor.Temperature(300)), ColorChoices(null, supportsColor = false))
        rule.onNodeWithText(string(R.string.preset_edit_title)).assertIsDisplayed()
        assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasTestTag(PRESET_MODE_TAG + "KEEP")).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag(PRESET_SAVE_TAG).performClick()
        assertEquals(LightColor.Temperature(300), saved.single().color)
    }

    @Test
    fun `default colors follow the mode`() {
        val choices = ColorChoices(153..454, supportsColor = true)
        val warm = LightColor.Temperature(400)
        val xy = LightColor.Xy(0.4, 0.4)

        assertEquals(warm, defaultColorFor(PresetColorMode.KEEP, choices, warm))
        assertEquals(warm, defaultColorFor(PresetColorMode.WHITE, choices, warm))
        assertEquals(ColorPalette.temperatures(153..454).first(), defaultColorFor(PresetColorMode.WHITE, choices, xy))
        assertNull(defaultColorFor(PresetColorMode.WHITE, choices.copy(mirekRange = null), xy))
        assertEquals(xy, defaultColorFor(PresetColorMode.COLOR, choices, xy))
        assertEquals(ColorPalette.colors().first(), defaultColorFor(PresetColorMode.COLOR, choices, warm))
        assertEquals(R.string.preset_error_empty, PresetNameError.EMPTY.messageRes())
        assertEquals(R.string.preset_error_too_long, PresetNameError.TOO_LONG.messageRes())
    }
}
