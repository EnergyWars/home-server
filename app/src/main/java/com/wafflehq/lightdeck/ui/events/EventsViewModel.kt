package com.wafflehq.lightdeck.ui.events

import com.wafflehq.lightdeck.data.api.HomeServerApi
import com.wafflehq.homeserver.shared.model.EventDto
import com.wafflehq.homeserver.shared.model.EventSource
import com.wafflehq.lightdeck.ui.components.ServerViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

data class EventsState(
    val events: List<EventDto> = emptyList(),
    val nextBefore: Long? = null,
    val source: EventSource? = null,
    val loaded: Boolean = false,
) {
    val canLoadMore: Boolean get() = nextBefore != null
}

@HiltViewModel
class EventsViewModel @Inject constructor(private val api: HomeServerApi) : ServerViewModel() {

    private val state = MutableStateFlow(EventsState())
    val events: StateFlow<EventsState> = state.asStateFlow()
    private var loading: Job? = null

    init {
        reload()
    }

    fun selectSource(source: EventSource?) {
        state.value = EventsState(source = source)
        reload()
    }

    fun reload() {
        loading?.cancel()
        val source = state.value.source
        loading = launchCall {
            val page = api.events(source = source)
            state.value = EventsState(page.events, page.nextBefore, source, loaded = true)
        }
    }

    fun loadMore() {
        val current = state.value
        val before = current.nextBefore ?: return
        if (loading?.isActive == true) return
        loading = launchCall {
            val page = api.events(before = before, source = current.source)
            state.value = current.copy(events = current.events + page.events, nextBefore = page.nextBefore)
        }
    }
}
