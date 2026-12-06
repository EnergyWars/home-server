package com.wafflehq.lightdeck.ui.components

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.domain.routine.RefOption
import com.wafflehq.homeserver.shared.routine.Weekday
import com.wafflehq.lightdeck.testutil.choose
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.ui.navigation.Routes
import com.wafflehq.lib.navigation.shell.AppNavigationTestTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComponentsTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `ui text resolves all variants`() {
        val resources = ApplicationProvider.getApplicationContext<Application>().resources
        val text = UiText.Joined(listOf(UiText.Plain("A"), UiText.Res(R.string.desc_trigger_interval, 5), UiText.Res(R.string.desc_trigger_motion, UiText.Plain("Hall"))))

        assertEquals("A · every 5 minutes · motion at Hall", text.resolve(resources))
        var composed = ""
        rule.setThemedContent { composed = text.resolve() }
        rule.waitForIdle()
        assertEquals("A · every 5 minutes · motion at Hall", composed)
    }

    @Test
    fun `drawer lists pages and reports selection`() {
        val selected = mutableListOf<String>()
        var closed = 0
        rule.setThemedContent { AppDrawer(currentRoute = Routes.LIGHTS, onSelect = { selected += it }, onClose = { closed++ }) }

        DrawerPages.forEach { page -> rule.onNodeWithTag(AppNavigationTestTags.drawerItem(string(page.labelRes))).assertExists() }
        rule.onNodeWithTag(AppNavigationTestTags.drawerItem(string(R.string.heating_title))).performClick()

        assertEquals(listOf(Routes.HEATING), selected)
    }

    @Test
    fun `status components`() {
        var dismissed = 0
        var opened = 0
        rule.setThemedContent {
            androidx.compose.foundation.layout.Column {
                ErrorBanner(UiText.Res(R.string.error_network), { dismissed++ })
                ErrorBanner(null, {})
                BusyIndicator(true)
                NotConnectedState({ opened++ })
                EmptyHint("Nothing", actionLabel = "Act", onAction = { opened++ })
            }
        }

        rule.onNodeWithText(string(R.string.error_network)).assertExists()
        rule.onNodeWithTag(StatusTags.ERROR).performClick()
        rule.onNodeWithTag(StatusTags.BUSY).assertExists()
        rule.onNodeWithText(string(R.string.not_connected_action)).performClick()
        rule.onNodeWithText("Act").performClick()

        assertEquals(1, dismissed)
        assertEquals(2, opened)
    }

    @Test
    fun `pickers report changes`() {
        var choice: String? = null
        var ref: String? = null
        var number: Double? = 1.0
        var text = ""
        var switched = false
        var days = setOf(Weekday.MONDAY)
        var picked = -1
        rule.setThemedContent {
            var current by mutableStateOf(number)
            androidx.compose.foundation.layout.Column {
                ChoiceField("Choice", listOf("a", "b"), "a", { UiText.Plain(it.uppercase()) }, { choice = it }, tag = "choice")
                RefChoiceField("Ref", listOf(RefOption("x", UiText.Plain("X")), RefOption("y", UiText.Plain("Y"))), "X", { ref = it }, tag = "ref")
                NumberField("Number", current, {
                    number = it
                    current = it
                }, tag = "number")
                TextInput("Text", text, { text = it }, tag = "text")
                SwitchLine("Switch", switched, { switched = it }, tag = "switch")
                WeekdayPicker(days, { days = it })
                ColorSwatches(listOf(com.wafflehq.lightdeck.domain.light.RgbColor(1f, 0f, 0f)), listOf("Red"), { picked = it })
                LabeledColumn { Text("Labeled") }
            }
        }

        rule.choose("choice", "B")
        rule.choose("ref", "Y")
        rule.onNodeWithTag("number").performTextReplacement("21,5")
        rule.onNodeWithText("21,5").assertExists()
        rule.onNodeWithTag("text").performTextReplacement("hello")
        rule.onNodeWithTag("switch").performClick()
        rule.onNodeWithTag("swatch_0").performClick()
        rule.onNodeWithText("Labeled").assertExists()

        assertEquals("b", choice)
        assertEquals("y", ref)
        assertEquals(21.5, number)
        assertEquals("hello", text)
        assertEquals(true, switched)
        assertEquals(0, picked)

        rule.onNodeWithTag("number").performTextReplacement("abc")
        assertNull(number)
    }

    @Test
    fun `page scaffold shows title content and floating action`() {
        var fab = 0
        rule.setThemedContent {
            PageScaffold(title = "Page", shell = Shell(), tag = "page", floating = { Text("FAB", modifier = androidx.compose.ui.Modifier.let { it }) }) {
                Text("Content")
            }
            AutoRefresh(0) { fab++ }
        }

        rule.onNodeWithText("Content").assertExists()
        rule.onNodeWithText("FAB").assertExists()
        assertEquals(0, fab)
    }

    @Test
    fun `auto refresh fires periodically`() {
        var refreshes = 0
        rule.mainClock.autoAdvance = false
        rule.setThemedContent { AutoRefresh(1_000) { refreshes++ } }

        rule.mainClock.advanceTimeBy(2_500)

        assertEquals(2, refreshes)
    }
}
