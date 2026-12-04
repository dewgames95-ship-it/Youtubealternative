package com.dew.ytclone.player

import com.dew.ytclone.data.model.FeedItem
import com.dew.ytclone.data.model.VideoItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object Watch {
    private val _current = MutableStateFlow<VideoItem?>(null)
    val current: StateFlow<VideoItem?> = _current
    private val _expanded = MutableStateFlow(false)
    val expanded: StateFlow<Boolean> = _expanded
    /** videos watched before the current one (for the "previous" button) */
    private val history = ArrayDeque<VideoItem>()
    val hasPrevious = MutableStateFlow(false)
    /** window bounds of the tapped thumbnail: the player grows out of it (shared-element style) */
    val origin = MutableStateFlow<androidx.compose.ui.geometry.Rect?>(null)

    fun open(v: VideoItem) {
        val cur = _current.value
        if (cur != null && cur.id != v.id) { history.addLast(cur); if (history.size > 50) history.removeFirst() }
        hasPrevious.value = history.isNotEmpty()
        _current.value = v; _expanded.value = true
    }
    fun open(v: VideoItem, from: androidx.compose.ui.geometry.Rect?) {
        origin.value = if (_expanded.value) null else from
        open(v)
    }
    fun previous() {
        val v = history.removeLastOrNull() ?: return
        hasPrevious.value = history.isNotEmpty()
        _current.value = v; _expanded.value = true
    }
    /** play the first related video */
    fun next() {
        val d = PlayerController.details.value ?: return
        val v = d.related.firstNotNullOfOrNull { (it as? FeedItem.Video)?.video?.takeIf { x -> !x.isShort } } ?: return
        open(v)
    }
    fun expand() { if (_current.value != null) _expanded.value = true }
    fun minimize() { _expanded.value = false }
    fun close() { _expanded.value = false; _current.value = null; history.clear(); hasPrevious.value = false }
}
