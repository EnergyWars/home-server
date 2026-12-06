package com.wafflehq.lightdeck.ui.events

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.wafflehq.lightdeck.R
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.testutil.tap
import com.wafflehq.lightdeck.ui.components.Shell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class EventsScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `lists events filters and loads more`() {
        val sources = mutableListOf<EventSource?>()
        var more = 0
        rule.setThemedContent {
            EventsContent(
                Shell(), EventsState(ServerTestData.events, nextBefore = 1, loaded = true), null, false,
                EventsActions(onSource = { sources += it }, onMore = { more++ }),
            )
        }

        rule.onNodeWithText(string(R.string.events_title, string(R.string.event_type_motion), "Hall sensor")).assertExists()
        rule.onNodeWithText("custom_type").assertExists()
        rule.onNodeWithText("ok").assertExists()
        rule.onNodeWithTag(EventsTags.filter(EventSource.VALVE)).tap()
        rule.onNodeWithTag(EventsTags.ALL).tap()
        rule.onNodeWithTag(EventsTags.MORE).tap()

        assertEquals(listOf(EventSource.VALVE, null), sources)
        assertEquals(1, more)
    }

    @Test
    fun `empty list shows hint`() {
        rule.setThemedContent { EventsContent(Shell(), EventsState(loaded = true), null, false, EventsActions()) }

        rule.onNodeWithText(string(R.string.events_empty)).assertExists()
        rule.onNodeWithTag(EventsTags.MORE).assertDoesNotExist()
    }

    @Test
    fun `labels cover sources and types`() {
        assertEquals(EventSource.entries.size, EventSource.entries.map(::sourceLabel).toSet().size)
        listOf(
            "motion", "light_level", "temperature", "button", "light_state", "group_state", "valve_status", "bridge_connection",
            "routine_run", "routine_failed",
        ).forEach { assertNotNull(it, typeLabel(it)) }
        assertNull(typeLabel("other"))
    }
}
