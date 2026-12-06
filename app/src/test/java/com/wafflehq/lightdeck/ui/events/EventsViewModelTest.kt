package com.wafflehq.lightdeck.ui.events

import com.wafflehq.homeserver.shared.model.EventPageDto
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.lightdeck.testutil.FakeHomeServerApi
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.ServerTestData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class EventsViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeHomeServerApi()

    @Test
    fun `loads first page and pages further`() {
        api.eventPages = mutableListOf(
            EventPageDto(ServerTestData.events.take(2), nextBefore = 2),
            EventPageDto(ServerTestData.events.drop(2), nextBefore = null),
        )
        val viewModel = EventsViewModel(api)

        assertTrue(viewModel.events.value.loaded)
        assertTrue(viewModel.events.value.canLoadMore)

        viewModel.loadMore()

        assertEquals(ServerTestData.events, viewModel.events.value.events)
        assertFalse(viewModel.events.value.canLoadMore)
        assertEquals(2L, api.eventQueries.last().first)

        val calls = api.calls.size
        viewModel.loadMore()
        assertEquals(calls, api.calls.size)
    }

    @Test
    fun `selecting a source reloads filtered`() {
        val viewModel = EventsViewModel(api)

        viewModel.selectSource(EventSource.VALVE)

        assertEquals(EventSource.VALVE, viewModel.events.value.source)
        assertEquals(EventSource.VALVE, api.eventQueries.last().third)

        viewModel.reload()
        assertEquals(EventSource.VALVE, api.eventQueries.last().third)
    }
}
