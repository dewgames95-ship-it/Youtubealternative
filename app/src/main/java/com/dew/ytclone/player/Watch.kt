package com.dew.ytclone.player

import com.dew.ytclone.data.model.VideoItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Global state of the watch panel (full-screen watch page / mini player). */
object Watch {
    private val _current = MutableStateFlow<VideoItem?>(null)
    val current: StateFlow<VideoItem?> = _current
    private val _expanded = MutableStateFlow(false)
    val expanded: StateFlow<Boolean> = _expanded

    fun open(v: VideoItem) { _current.value = v; _expanded.value = true }
    fun expand() { if (_current.value != null) _expanded.value = true }
    fun minimize() { _expanded.value = false }
    fun close() { _expanded.value = false; _current.value = null }
}
