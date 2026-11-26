package com.example.shortcuts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

data class PinnedShortcutEvent(
    val shortcutId: String,
    val label: String
)

object PinnedShortcutEvents {
    private val _events = MutableSharedFlow<PinnedShortcutEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PinnedShortcutEvent> = _events.asSharedFlow()

    fun emit(event: PinnedShortcutEvent) {
        _events.tryEmit(event)
    }
}

class PinnedShortcutReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val shortcutId = intent.getStringExtra(LinkUpShortcutManager.EXTRA_PINNED_SHORTCUT_ID)
            ?.trim()
            .orEmpty()
        val label = intent.getStringExtra(LinkUpShortcutManager.EXTRA_PINNED_SHORTCUT_LABEL)
            ?.trim()
            .orEmpty()
        if (shortcutId.isNotEmpty()) {
            PinnedShortcutEvents.emit(PinnedShortcutEvent(shortcutId = shortcutId, label = label))
        }
    }
}
