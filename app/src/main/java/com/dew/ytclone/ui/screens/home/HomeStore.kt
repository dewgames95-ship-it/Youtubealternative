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
    private val np get() = com.dew.ytclone.App.instance.getSharedPreferences("notif", android.content.Context.MODE_PRIVATE)
    fun seenNotifs(): Set<String> = np.getStringSet("seen", emptySet()) ?: emptySet()
    /** Bell opened: everything currently listed counts as seen, badge clears. */
    fun markSeen(ids: List<String>) { np.edit().putStringSet("seen", (seenNotifs() + ids).toList().takeLast(300).toSet()).apply(); unread = 0 }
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
        build(key).also { st ->
            if (key == "tab:Home" || key == "tab:Subs") {
                st.seed(FeedCache.read(key))
                st.onFirst = { FeedCache.write(key, it) }
            }
        }
    }

    private fun build(key: String): PagedState<FeedItem> = run {
        when {
            key.startsWith("chip:") -> { val q = key.removePrefix("chip:"); PagedState { n -> Repository.search(q, n) } }
            key == "tab:Home" -> PagedState { n -> Repository.home(n) }
            key == "tab:Subs" -> PagedState { n -> Repository.subscriptionsFeed(n) }
            else -> { val t = key.removePrefix("tab:"); PagedState { n -> FeedsExtra.destination(t, n) } }
        }
    }
}

/** Tiny disk cache of the first page of Home/Subs, so the feed shows instantly on app start. */
object FeedCache {
    private fun file(key: String) = java.io.File(com.dew.ytclone.App.instance.cacheDir, "feed_" + key.replace(":", "_") + ".json")
    fun write(key: String, items: List<FeedItem>) = runCatching {
        val a = org.json.JSONArray()
        items.mapNotNull { (it as? FeedItem.Video)?.video }.take(30).forEach { v ->
            a.put(org.json.JSONObject().put("id", v.id).put("t", v.title).put("c", v.channelName).put("ci", v.channelId)
                .put("ca", v.channelAvatar).put("th", v.thumbnail).put("d", v.duration).put("v", v.views).put("p", v.published)
                .put("s", v.isShort).put("l", v.isLive))
        }
        file(key).writeText(a.toString())
    }
    fun read(key: String): List<FeedItem> = runCatching {
        val a = org.json.JSONArray(file(key).readText())
        fun org.json.JSONObject.o(k: String) = optString(k).ifBlank { null }?.takeIf { it != "null" }
        (0 until a.length()).map { i -> val o = a.getJSONObject(i)
            FeedItem.Video(com.dew.ytclone.data.model.VideoItem(o.getString("id"), o.optString("t"), o.optString("c"), o.o("ci"), o.o("ca"),
                o.optString("th"), o.o("d"), o.o("v"), o.o("p"), o.optBoolean("s"), o.optBoolean("l"))) }
    }.getOrDefault(emptyList())
}
