package com.wafflehq.lightdeck.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf

class BackHistory {

    class Entry internal constructor(internal val undo: () -> Unit)

    private val entries = mutableStateListOf<Entry>()

    val hasEntries: Boolean get() = entries.isNotEmpty()

    fun register(undo: () -> Unit): Entry = Entry(undo).also { entries.add(it) }

    fun unregister(entry: Entry) {
        entries.remove(entry)
    }

    fun undoLast() {
        val entry = entries.lastOrNull() ?: return
        entries.remove(entry)
        entry.undo()
    }
}

val LocalBackHistory = staticCompositionLocalOf { BackHistory() }

@Composable
fun BackHistoryEffect(active: Boolean, onUndo: () -> Unit) {
    val history = LocalBackHistory.current
    val latestUndo by rememberUpdatedState(onUndo)
    DisposableEffect(history, active) {
        val entry = if (active) history.register { latestUndo() } else null
        onDispose { entry?.let(history::unregister) }
    }
}
