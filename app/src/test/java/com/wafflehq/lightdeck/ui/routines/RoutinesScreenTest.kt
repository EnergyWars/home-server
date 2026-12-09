package com.wafflehq.lightdeck.ui.routines

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.repository.HomeData
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.testutil.tap
import com.wafflehq.lightdeck.ui.components.Shell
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
class RoutinesScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()
    private val actions = RoutinesActions(
        onOpen = { calls += "open $it" },
        onCreate = { calls += "create" },
        onToggle = { r, e -> calls += "toggle ${r.id} $e" },
        onRun = { calls += "run ${it.id}" },
        onDelete = { calls += "delete ${it.id}" },
        onDismissMessage = { calls += "dismiss" },
    )

    @Test
    fun `routine card describes and controls routine`() {
        rule.setThemedContent {
            RoutinesContent(Shell(), listOf(ServerTestData.routine), HomeData(snapshot = ServerTestData.snapshot), UiText.Plain("Started"), null, false, actions)
        }

        rule.onNodeWithText(string(R.string.routines_when, string(R.string.desc_trigger_motion, "Hall sensor"))).assertExists()
        rule.onNodeWithText(string(R.string.routines_then, "Living room: on · 80 %")).assertExists()
        rule.onNodeWithText(string(R.string.routines_run)).assertExists()
        rule.onNodeWithText(string(R.string.routines_result_ok), substring = true).assertExists()
        rule.onNodeWithTag(RoutinesTags.MESSAGE).performClick()
        rule.onNodeWithTag(RoutinesTags.toggle("r1")).tap()
        rule.onNodeWithTag(RoutinesTags.run("r1")).tap()
        rule.onNodeWithTag(RoutinesTags.delete("r1")).tap()
        rule.onNodeWithText("Delete").performClick()
        rule.onNodeWithTag(RoutinesTags.ADD).performClick()

        assertEquals(listOf("dismiss", "toggle r1 false", "run r1", "delete r1", "create"), calls)
    }

    @Test
    fun `never run routine and empty list`() {
        rule.setThemedContent {
            RoutinesContent(Shell(), listOf(ServerTestData.routine.copy(lastRunAt = null)), HomeData(), null, null, false, actions)
        }
        rule.onNodeWithText(string(R.string.routines_never_run)).assertExists()
        rule.onNodeWithTag(RoutinesTags.delete("r1")).tap()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun `empty routines show hint`() {
        rule.setThemedContent { RoutinesContent(Shell(), emptyList(), HomeData(), null, null, false, actions) }

        rule.onNodeWithText(string(R.string.routines_empty)).assertExists()
    }
}
