package com.wafflehq.lightdeck.ui.settings

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.wafflehq.lightdeck.BuildConfig
import com.wafflehq.lightdeck.data.model.ThemeMode
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.domain.buildinfo.BuildTimeFormatter
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.ui.theme.BaseAppTheme
import com.wafflehq.lib.navigation.settings.SettingsHomePageTestTags
import com.wafflehq.lib.uicore.scaffold.AppScaffoldTestTags
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w400dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun showSettings() {
        rule.setContent {
            BaseAppTheme(themeMode = ThemeMode.LIGHT) {
                SettingsScreen(
                    SettingsNavigation(
                        onBack = { calls += "back" },
                        onOpenConnection = { calls += "connection" },
                        onOpenMode = { calls += "mode" },
                        onOpenBridge = { calls += "bridge" },
                        onOpenServerBridge = { calls += "server bridge" },
                        onOpenOptions = { calls += "options" },
                        onOpenDisplay = { calls += "display" },
                        onOpenColors = { calls += "colors" },
                        onOpenGemini = { calls += "gemini" },
                        onOpenLicenses = { calls += "licenses" },
                    ),
                )
            }
        }
    }

    @Test
    fun `settings home lists bridge display and colors`() {
        showSettings()

        rule.onNodeWithTag(AppScaffoldTestTags.TITLE).assertTextEquals("Settings")
        rule.onNodeWithTag(SettingsHomePageTestTags.entry("Hue Bridge (direct)")).assertIsDisplayed()
        rule.onNodeWithTag(SettingsHomePageTestTags.entry("Display")).assertIsDisplayed()
        rule.onNodeWithTag(SettingsHomePageTestTags.entry("Colors")).assertIsDisplayed()
    }

    @Test
    fun `settings home shows the build version entry with the formatted build time`() {
        showSettings()

        rule.onNodeWithTag(SettingsHomePageTestTags.entry("Build version")).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(BuildTimeFormatter.format(BuildConfig.BUILD_TIME_MILLIS)).assertIsDisplayed()
    }

    @Test
    fun `entries and back button invoke their callbacks`() {
        showSettings()

        listOf(
            "Server connection", "Connection type", "Hue Bridge (direct)", "Hue Bridge on the server", "Location & server",
            "Display", "Colors", "AI assistant", "Open source licenses",
        ).forEach { rule.onNodeWithTag(SettingsHomePageTestTags.entry(it)).performScrollTo().performClick() }
        rule.onNodeWithTag(AppScaffoldTestTags.BACK).performClick()

        assertEquals(
            listOf("connection", "mode", "bridge", "server bridge", "options", "display", "colors", "gemini", "licenses", "back"),
            calls,
        )
    }

    @Test
    fun `display settings shows theme mode and poll interval`() {
        val repository = SettingsRepository(FakePreferencesDataStore())
        val viewModel = SettingsViewModel(repository)
        rule.setContent {
            BaseAppTheme(themeMode = ThemeMode.LIGHT) {
                DisplaySettingsScreen(onBack = { calls += "back" }, viewModel = viewModel)
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(AppScaffoldTestTags.TITLE).assertTextEquals("Display")
        rule.onNodeWithText("System default").assertIsDisplayed()
        rule.onNodeWithText("5 seconds").assertIsDisplayed()

        runBlocking {
            repository.setThemeMode(ThemeMode.DARK)
            repository.setPollIntervalSeconds(2)
        }
        rule.waitUntil(5_000) { textExists("Dark") && textExists("2 seconds") }

        rule.onNodeWithTag(AppScaffoldTestTags.BACK).performClick()
        assertEquals(listOf("back"), calls)
    }

    private fun textExists(text: String): Boolean =
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
}
