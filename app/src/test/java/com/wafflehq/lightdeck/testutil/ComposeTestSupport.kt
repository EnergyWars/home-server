package com.wafflehq.lightdeck.testutil

import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.semantics.SemanticsActions
import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.test.core.app.ApplicationProvider
import com.wafflehq.lightdeck.data.model.ThemeMode
import com.wafflehq.lightdeck.ui.theme.BaseAppTheme

fun ComposeContentTestRule.setThemedContent(content: @Composable () -> Unit) {
    setContent {
        BaseAppTheme(themeMode = ThemeMode.LIGHT, content = content)
    }
}

fun plural(@PluralsRes id: Int, count: Int): String =
    ApplicationProvider.getApplicationContext<Context>().resources.getQuantityString(id, count, count)

fun string(@StringRes id: Int, vararg args: Any): String =
    ApplicationProvider.getApplicationContext<Context>().getString(id, *args)

private fun SemanticsNodeInteraction.revealIfHidden() {
    try {
        assertIsDisplayed()
    } catch (_: AssertionError) {
        performScrollTo()
    }
}

fun SemanticsNodeInteraction.tap(): SemanticsNodeInteraction {
    revealIfHidden()
    return performSemanticsAction(SemanticsActions.OnClick)
}

fun ComposeContentTestRule.choose(tag: String, option: String) {
    onNodeWithTag(tag).apply { revealIfHidden() }.performClick()
    onAllNodesWithText(option).onLast().performClick()
    waitForIdle()
}

fun SemanticsNodeInteraction.slideTo(value: Float) {
    revealIfHidden()
    performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
}
