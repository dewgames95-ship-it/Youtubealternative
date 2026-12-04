package com.dew.ytclone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.model.FeedItem
import com.dew.ytclone.data.model.PlaylistItem
import com.dew.ytclone.ui.LocalNavigator
import com.dew.ytclone.ui.components.CompactVideoCard
import com.dew.ytclone.ui.components.FeedItemView
import com.dew.ytclone.ui.components.PagedColumn
import com.dew.ytclone.ui.components.rememberPaged
import com.dew.ytclone.ui.screens.you.BackTopBar
import com.dew.ytclone.ui.screens.you.PillButton
import com.dew.ytclone.ui.theme.YT

@Composable
fun PlaylistScreen(playlistId: String) {
    val nav = LocalNavigator.current
    var meta by remember(playlistId) { mutableStateOf<PlaylistItem?>(null) }
    val state = rememberPaged<FeedItem>(playlistId) { next ->
        if (playlistId == "HISTORY") {
            // YouTube history when signed in, otherwise (or if it fails) videos watched in this app
            val local = { com.dew.ytclone.data.model.Paged(if (next == null) com.dew.ytclone.player.LocalHistory.all().map { FeedItem.Video(it) } else emptyList<FeedItem>()) }
            if (!com.dew.ytclone.data.auth.AuthStore.loggedIn.value) local()
            else runCatching { Repository.history(next) }.getOrNull()?.takeIf { it.items.isNotEmpty() || next != null } ?: local()
        }
        else {
            val (pi, page) = Repository.playlist(playlistId, next)
            if (next == null || pi.title.isNotEmpty()) meta = pi
            page
        }
    }
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }

    val title = if (playlistId == "HISTORY") "History" else meta?.title.orEmpty()
    val videos = state.items.filterIsInstance<FeedItem.Video>().map { it.video }
    val cover = meta?.thumbnail ?: videos.firstOrNull()?.thumbnail
    val isPrivate = playlistId == "HISTORY" || playlistId == "WL" || playlistId == "LL"

    Box(Modifier.fillMaxSize().background(YT.Bg)) {
        PagedColumn(
            state, Modifier.fillMaxSize(), listState = listState,
            emptyText = "This playlist has no videos",
            header = {
                item {
                    Box(Modifier.fillMaxWidth()) {
                        if (cover != null) AsyncImage(
                            cover, null, Modifier.matchParentSize().blur(40.dp), contentScale = ContentScale.Crop, alpha = 0.55f,
                        )
                        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0x66000000), YT.Bg))))
                        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 56.dp, start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(YT.Chip)) {
                                if (cover != null) AsyncImage(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            }
                            Spacer(Modifier.height(16.dp))
                            Text(title.ifEmpty { "Playlist" }, color = YT.Text, fontSize = 32.sp, fontWeight = FontWeight.Bold,
                                maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 38.sp)
                            val owner = meta?.channelName ?: if (isPrivate) "Private" else null
                            val count = meta?.videoCount ?: if (state.items.isNotEmpty()) "${videos.size}${if (state.ended) "" else "+"} videos" else null
                            val sub = listOfNotNull(owner, if (owner != "Private" && isPrivate) "Private" else null, count).joinToString(" · ")
                            if (sub.isNotEmpty()) Text(sub, color = YT.TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                            Spacer(Modifier.height(16.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PillButton("Play all", Color.White, Color(0xFF0F0F0F), Modifier.weight(1f),
                                    leading = { Icon(Icons.Filled.PlayArrow, null, tint = Color(0xFF0F0F0F), modifier = Modifier.size(20.dp)) }) {
                                    videos.firstOrNull()?.let { nav.video(it) }
                                }
                                PillButton("Shuffle", YT.Chip, YT.Text, Modifier.weight(1f),
                                    leading = { Icon(Icons.Filled.Shuffle, null, tint = YT.Text, modifier = Modifier.size(20.dp)) }) {
                                    videos.randomOrNull()?.let { nav.video(it) }
                                }
                            }
                        }
                    }
                }
            },
        ) { item ->
            if (item is FeedItem.Video) { if (playlistId != "WL" || item.video.id in Repository.watchLaterIds) CompactVideoCard(item.video) }
            else FeedItemView(item, compact = true)
        }
        BackTopBar(
            title = if (scrolled) title else "", onBack = { nav.back() },
            modifier = Modifier.align(Alignment.TopStart),
            background = if (scrolled) YT.Bg else Color.Transparent,
        )
    }
}
