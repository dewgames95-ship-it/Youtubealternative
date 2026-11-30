package com.dew.ytclone.ui.screens.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.model.FeedItem
import com.dew.ytclone.data.model.Paged
import com.dew.ytclone.data.model.VideoItem
import com.dew.ytclone.ui.LocalNavigator
import com.dew.ytclone.ui.components.Avatar
import com.dew.ytclone.ui.components.FeedItemView
import com.dew.ytclone.ui.components.ShortCard

val SearchFilters = listOf("All", "Shorts", "Videos", "Unwatched", "Watched", "Recently uploaded", "Live")

/** One row of the results list: a normal feed item or two shorts side by side. */
sealed interface SearchRow {
    data class Single(val item: FeedItem) : SearchRow
    data class ShortsPair(val left: VideoItem, val right: VideoItem?) : SearchRow
}

private fun matches(filter: String, v: VideoItem): Boolean = when (filter) {
    "Shorts" -> v.isShort
    "Videos" -> !v.isShort && !v.isLive
    "Live" -> v.isLive
    "Recently uploaded" -> v.published?.let { p ->
        listOf("second", "minute", "hour", "day", "streamed").any { p.contains(it, ignoreCase = true) }
    } ?: false
    else -> true
}

/**
 * Loads one page of results for [query] with the client-side [filter] applied.
 * For restrictive filters several raw pages are fetched until enough rows match.
 */
suspend fun loadSearchPage(query: String, filter: String, next: Any?): Paged<SearchRow> {
    val restrictive = filter in setOf("Shorts", "Videos", "Live", "Recently uploaded")
    val flat = ArrayList<FeedItem>()
    var cursor = next
    var pages = 0
    var more: Any?
    while (true) {
        val r = Repository.search(query, cursor)
        pages++
        more = r.next
        for (it in r.items) {
            when (it) {
                is FeedItem.ShortsShelf -> it.shorts.forEach { s -> flat += FeedItem.Video(s.copy(isShort = true)) }
                else -> flat += it
            }
        }
        val kept = if (restrictive) flat.count { it is FeedItem.Video && matches(filter, it.video) } else flat.size
        if (more == null || kept >= 6 || !restrictive || pages >= 4) break
        cursor = more
    }
    val items = if (filter == "Shorts") flat.filter { it is FeedItem.Video && it.video.isShort }
    else if (restrictive) flat.filter { it is FeedItem.Video && matches(filter, it.video) }
    else flat

    // group consecutive shorts in pairs for the 2-column grid
    val rows = ArrayList<SearchRow>()
    var pending: VideoItem? = null
    fun flush() { pending?.let { rows += SearchRow.ShortsPair(it, null) }; pending = null }
    for (it in items) {
        if (it is FeedItem.Video && it.video.isShort) {
            val p = pending
            if (p == null) pending = it.video else { rows += SearchRow.ShortsPair(p, it.video); pending = null }
        } else {
            flush(); rows += SearchRow.Single(it)
        }
    }
    flush()
    return Paged(rows, more)
}

@Composable
fun SearchRowView(row: SearchRow) {
    when (row) {
        is SearchRow.Single -> FeedItemView(row.item)
        is SearchRow.ShortsPair -> Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ShortGridCell(row.left, Modifier.weight(1f))
            if (row.right != null) ShortGridCell(row.right, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun ShortGridCell(v: VideoItem, modifier: Modifier) {
    val nav = LocalNavigator.current
    Column(modifier) {
        ShortCard(v, Modifier.fillMaxWidth())
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(v.channelAvatar, 36.dp, v.channelName,
                Modifier.clickable(enabled = v.channelId != null) { v.channelId?.let { nav.channel(it) } })
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(v.channelName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (v.meta.isNotBlank()) Text(v.meta, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
