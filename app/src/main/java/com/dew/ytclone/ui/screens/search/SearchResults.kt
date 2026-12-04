package com.dew.ytclone.ui.screens.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.dew.ytclone.ui.components.pressable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
        is SearchRow.Single -> (row.item as? FeedItem.Channel)?.let { SearchChannelCard(it.channel) } ?: FeedItemView(row.item)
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


/** Real app's channel result: big header with buttons and a "Latest videos" carousel. */
@Composable
private fun SearchChannelCard(c: com.dew.ytclone.data.model.ChannelItem) {
    val nav = LocalNavigator.current
    var latest by androidx.compose.runtime.remember(c.id) { androidx.compose.runtime.mutableStateOf<List<VideoItem>?>(null) }
    androidx.compose.runtime.LaunchedEffect(c.id) {
        latest = runCatching { Repository.channel(c.id).videos.items.filterIsInstance<FeedItem.Video>().map { it.video }.filter { !it.isShort }.take(10) }
            .getOrDefault(emptyList())
    }
    // soft tint from the avatar, like the app
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var tint by androidx.compose.runtime.remember(c.id) { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.graphics.Color(0xFF1E2326)) }
    androidx.compose.runtime.LaunchedEffect(c.avatar) {
        c.avatar?.let { url -> com.dew.ytclone.player.Ambient.color(ctx, url)?.let {
            tint = androidx.compose.ui.graphics.lerp(androidx.compose.ui.graphics.Color(0xFF181818), androidx.compose.ui.graphics.Color(it), 0.14f)
        } }
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp).background(tint).padding(vertical = 18.dp)) {
        Row(Modifier.fillMaxWidth().clickable { nav.channel(c.id) }.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(c.avatar, 86.dp, c.name)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(c.name, color = com.dew.ytclone.ui.theme.YT.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                    lineHeight = 30.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                c.handle?.let { Text(it, color = com.dew.ytclone.ui.theme.YT.TextSecondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                c.subscribers?.let { Text(it, color = com.dew.ytclone.ui.theme.YT.TextSecondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("View channel", color = com.dew.ytclone.ui.theme.YT.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, androidx.compose.ui.graphics.Color(0xFF5A5A5A), RoundedCornerShape(50))
                    .clickable { nav.channel(c.id) }.padding(horizontal = 18.dp, vertical = 9.dp))
        }
        val l = latest
        if (!l.isNullOrEmpty()) {
            Text("Latest videos", color = com.dew.ytclone.ui.theme.YT.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 14.dp, top = 22.dp, bottom = 12.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(l, key = { it.id }) { v -> LatestCard(v, c) }
            }
        }
    }
}

@Composable
private fun LatestCard(v: VideoItem, c: com.dew.ytclone.data.model.ChannelItem) {
    val nav = LocalNavigator.current
    Column(Modifier.width(280.dp).pressable(0.97f) { nav.video(v) }) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(com.dew.ytclone.ui.theme.YT.Chip)) {
            coil3.compose.AsyncImage(v.thumbnail, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            v.duration?.let { com.dew.ytclone.ui.components.Badge(it, Modifier.align(Alignment.BottomEnd).padding(8.dp)) }
            com.dew.ytclone.ui.components.watched(v)?.let { com.dew.ytclone.ui.components.ProgressLine(it, Modifier.align(Alignment.BottomStart)) }
        }
        Row(Modifier.padding(top = 10.dp)) {
            Avatar(v.channelAvatar ?: c.avatar, 36.dp, c.name)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(v.title, color = com.dew.ytclone.ui.theme.YT.Text, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(v.views?.replace(" views", "")?.let { "▷$it" }, v.published).joinToString("   "),
                    color = com.dew.ytclone.ui.theme.YT.TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
