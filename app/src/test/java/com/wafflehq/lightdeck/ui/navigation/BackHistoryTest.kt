package com.wafflehq.lightdeck.ui.navigation

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BackHistoryTest {

    @get:Rule
    val rule = createComposeRule()

    private val history = BackHistory()
    private var first by mutableStateOf(false)
    private var second by mutableStateOf(false)
    private var showSecond by mutableStateOf(true)

    private fun setContent() = rule.setContent {
        CompositionLocalProvider(LocalBackHistory provides history) {
            BackHistoryEffect(first) { first = false }
            if (showSecond) BackHistoryEffect(second) { second = false }
        }
    }

    @Test
    fun `inactive states register nothing`() {
        setContent()
        rule.waitForIdle()
        assertFalse(history.hasEntries)
        history.undoLast()
    }

    @Test
    fun `actions are undone in reverse order`() {
        setContent()
        first = true
        rule.waitForIdle()
        second = true
        rule.waitForIdle()
        assertTrue(history.hasEntries)

        history.undoLast()
        rule.waitForIdle()
        assertTrue(first)
        assertFalse(second)

        history.undoLast()
        rule.waitForIdle()
        assertFalse(first)
        assertFalse(history.hasEntries)
    }

    @Test
    fun `entry disappears when state is reset manually`() {
        setContent()
        first = true
        rule.waitForIdle()
        first = false
        rule.waitForIdle()
        assertFalse(history.hasEntries)
    }

    @Test
    fun `entry disappears when its composable leaves the composition`() {
        setContent()
        second = true
        rule.waitForIdle()
        assertTrue(history.hasEntries)
        showSecond = false
        rule.waitForIdle()
        assertFalse(history.hasEntries)
    }

    @Test
    fun `undo calls the latest callback`() {
        var calls = 0
        val standalone = BackHistory()
        standalone.register { calls++ }
        standalone.undoLast()
        assertEquals(1, calls)
        assertFalse(standalone.hasEntries)
    }
}
