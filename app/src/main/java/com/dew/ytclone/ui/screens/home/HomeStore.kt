package com.dew.ytclone.ui.screens.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dew.ytclone.data.FeedsExtra
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.model.ChannelItem
import com.dew.ytclone.data.model.FeedItem
import com.dew.ytclone.ui.components.PagedState

val HomeTabs = listOf("Home", "Subs", "Music", "Live", "Gaming", "News", "Sports")
val HomeChips = listOf("All", "Music", "Gaming", "Live", "News", "Mixes", "Podcasts", "Recently uploaded", "Watched")

/**
 * Process-wide holder of the Home tabs' feeds and scroll positions, so leaving Home
 * (search, channel...) and coming back keeps everything as it was.
 */
object HomeStore {
    var tab by mutableIntStateOf(0)
    var chip by mutableIntStateOf(0)
    var unread by mutableIntStateOf(0)
    var subs by mutableStateOf<List<ChannelItem>>(emptyList())
    var loggedInSeen: Boolean? = null

    private val feeds = HashMap<String, PagedState<FeedItem>>()
    private val lists = HashMap<String, LazyListState>()

    /** Drops cached feeds (called when the login state changes). */
    fun reset() { feeds.clear(); lists.clear(); subs = emptyList(); unread = 0 }

    fun feedKey(tab: Int, chip: Int): String = when {
        tab == 0 && chip != 0 -> "chip:${HomeChips[chip]}"
        else -> "tab:${HomeTabs[tab]}"
    }

    fun list(key: String): LazyListState = lists.getOrPut(key) { LazyListState() }

    fun feed(key: String): PagedState<FeedItem> = feeds.getOrPut(key) {
        when {
            key.startsWith("chip:") -> { val q = key.removePrefix("chip:"); PagedState { n -> Repository.search(q, n) } }
            key == "tab:Home" -> PagedState { n -> Repository.home(n) }
            key == "tab:Subs" -> PagedState { n -> Repository.subscriptionsFeed(n) }
            else -> { val t = key.removePrefix("tab:"); PagedState { n -> FeedsExtra.destination(t, n) } }
        }
    }
}
