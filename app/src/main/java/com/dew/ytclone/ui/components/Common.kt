package com.dew.ytclone.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.model.*
import com.dew.ytclone.player.Watch
import com.dew.ytclone.ui.LocalNavigator
import com.dew.ytclone.ui.theme.YT
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- basics

@Composable
fun Avatar(url: String?, size: Dp, name: String = "", modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(Color(0xFF2E7D32)), contentAlignment = Alignment.Center) {
        if (url.isNullOrEmpty()) Text(name.take(1).uppercase(), color = Color.White, fontSize = (size.value * 0.45f).sp)
        else AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
fun Badge(text: String, modifier: Modifier = Modifier, bg: Color = YT.Overlay) {
    Text(
        text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium,
        modifier = modifier.clip(RoundedCornerShape(6.dp)).background(if (bg == YT.Overlay) Color(0xB3000000) else bg)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
fun Loading(modifier: Modifier = Modifier.fillMaxWidth().padding(32.dp)) {
    Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator(color = YT.Red, strokeWidth = 3.dp, modifier = Modifier.size(32.dp)) }
}

@Composable
fun ErrorView(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Something went wrong", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(message, style = MaterialTheme.typography.bodySmall, maxLines = 3)
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onRetry, shape = RoundedCornerShape(50)) { Text("Retry", color = YT.Blue) }
    }
}

@Composable
fun EmptyView(title: String, subtitle: String = "", modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodySmall)
    }
}

/** YouTube style chip (filled white when selected). */
@Composable
fun YTChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        color = if (selected) YT.SubscribeText else YT.Text,
        fontSize = 14.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(8.dp))
            .background(if (selected) YT.ChipSelected else YT.Chip)
            .pressable(0.94f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    )
}

@Composable
fun ChipRow(chips: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    LazyRow(modifier, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(chips.size) { i -> YTChip(chips[i], i == selected) { onSelect(i) } }
    }
}

// ---------------------------------------------------------------- video cards

/** Full-width card used in Home / Subscriptions / Search (thumbnail edge to edge). */
@Composable
fun VideoCard(v: VideoItem, onMore: (() -> Unit)? = null) {
    val nav = LocalNavigator.current
    var menu by remember { mutableStateOf(false) }
    if (menu) VideoMenuSheet(v) { menu = false }
    val thumb = remember { arrayOfNulls<androidx.compose.ui.geometry.Rect>(1) }
    Column(Modifier.fillMaxWidth().pressable(0.98f, onLongClick = { menu = true }) { nav.video(v, thumb[0]) }.padding(bottom = 22.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(YT.Chip)
            .onGloballyPositioned { thumb[0] = it.boundsInWindow() }) {
            AsyncImage(v.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            when {
                v.isLive -> Badge("LIVE", Modifier.align(Alignment.BottomEnd).padding(10.dp), bg = YT.Red)
                v.duration != null -> Badge(v.duration, Modifier.align(Alignment.BottomEnd).padding(10.dp))
            }
            watched(v)?.let { ProgressLine(it, Modifier.align(Alignment.BottomStart)) }
        }
        Row(Modifier.padding(start = 14.dp, top = 12.dp, end = 4.dp)) {
            Avatar(v.channelAvatar, 40.dp, v.channelName,
                Modifier.clickable(enabled = v.channelId != null) { v.channelId?.let { nav.channel(it) } })
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(v.title, fontSize = 16.sp, lineHeight = 21.sp, color = YT.Text, fontWeight = FontWeight.Medium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text(listOf(v.channelName, v.meta.replace(" · ", "  ·  ")).filter { it.isNotBlank() }.joinToString("  ·  "),
                    fontSize = 13.sp, color = YT.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            MoreButton(v, onMore ?: { menu = true })
        }
    }
}

/** Watched fraction: YouTube's own (history) or this app's resume position. */
fun watched(v: VideoItem): Float? = v.progress ?: if (v.isLive) null else com.dew.ytclone.player.ResumeStore.fraction(v.id)

/** Horizontal compact card (thumbnail left) used in History lists, playlists, related on tablets. */
@Composable
fun CompactVideoCard(v: VideoItem, index: Int? = null, onMore: (() -> Unit)? = null) {
    val nav = LocalNavigator.current
    var menu by remember { mutableStateOf(false) }
    if (menu) VideoMenuSheet(v) { menu = false }
    val thumb = remember { arrayOfNulls<androidx.compose.ui.geometry.Rect>(1) }
    Row(Modifier.fillMaxWidth().pressable(0.98f, onLongClick = { menu = true }) { nav.video(v, thumb[0]) }.padding(start = 14.dp, end = 2.dp, top = 6.dp, bottom = 6.dp)) {
        index?.let { Text("$it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(20.dp).align(Alignment.CenterVertically)) }
        Box(Modifier.width(172.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(YT.Chip)
            .onGloballyPositioned { thumb[0] = it.boundsInWindow() }) {
            AsyncImage(v.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            v.duration?.let { Badge(it, Modifier.align(Alignment.BottomEnd).padding(6.dp)) }
            watched(v)?.let { ProgressLine(it, Modifier.align(Alignment.BottomStart)) }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(v.title, fontSize = 16.sp, lineHeight = 21.sp, color = YT.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(v.channelName, fontSize = 13.sp, color = YT.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (v.meta.isNotBlank()) Text(v.meta.replace(" views", "").replace(" · ", "   ").let { if (v.views != null) "▷$it" else it },
                fontSize = 13.sp, color = YT.TextSecondary, maxLines = 1)
        }
        MoreButton(v, onMore ?: { menu = true })
    }
}

@Composable
fun ProgressLine(f: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(3.dp).background(Color(0x66FFFFFF))) {
        Box(Modifier.fillMaxWidth(f.coerceIn(0f, 1f)).fillMaxHeight().background(YT.Red))
    }
}

/** 3-dot button; opens the video menu sheet (or [onMore]). */
@Composable
fun MoreButton(v: VideoItem, onMore: (() -> Unit)? = null) {
    var open by remember { mutableStateOf(false) }
    if (open) VideoMenuSheet(v) { open = false }
    IconButton(onClick = { onMore?.invoke() ?: run { open = true } }, modifier = Modifier.size(36.dp)) {
        Icon(Icons.Filled.MoreHoriz, null, tint = YT.Text, modifier = Modifier.size(22.dp))
    }
}
/** Vertical 9:16 Shorts card with title overlay (Home shelf / search grid). */
@Composable
fun ShortCard(v: VideoItem, modifier: Modifier = Modifier) {
    val nav = LocalNavigator.current
    Box(modifier.pressable(0.96f) { nav.shorts(v.id) }.aspectRatio(9f / 16f).clip(RoundedCornerShape(12.dp)).background(YT.Chip)) {
        AsyncImage(v.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Icon(Icons.Filled.MoreHoriz, null, tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp))
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth()
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
            .padding(8.dp)) {
            Column {
                Text(v.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                v.views?.let { Text(it, color = Color(0xFFDDDDDD), fontSize = 12.sp) }
            }
        }
    }
}

@Composable
fun ShortsShelfRow(title: String, shorts: List<VideoItem>) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Icon(androidx.compose.ui.res.painterResource(com.dew.ytclone.R.drawable.ic_shorts), null, tint = YT.Red, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            Text(title.ifBlank { "Shorts" }, style = MaterialTheme.typography.titleLarge)
        }
        // 2-column grid of tall cards
        shorts.take(4).chunked(2).forEach { row ->
            Row(Modifier.padding(horizontal = 12.dp).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { ShortCard(it, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun ChannelRow(c: ChannelItem) {
    val nav = LocalNavigator.current
    Row(Modifier.fillMaxWidth().pressable(0.98f) { nav.channel(c.id) }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(160.dp), contentAlignment = Alignment.Center) { Avatar(c.avatar, 88.dp, c.name) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(c.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            listOfNotNull(c.handle, c.subscribers).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
fun PlaylistRow(p: PlaylistItem) {
    val nav = LocalNavigator.current
    Row(Modifier.fillMaxWidth().pressable(0.98f) { nav.playlist(p.id) }.padding(horizontal = 12.dp, vertical = 6.dp)) {
        Box(Modifier.width(160.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(YT.Chip)) {
            AsyncImage(p.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            p.videoCount?.let { Badge(it, Modifier.align(Alignment.BottomEnd).padding(4.dp)) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            listOfNotNull(p.channelName, p.subtitle).forEach { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1) }
        }
    }
}

/** Renders any [FeedItem] in a full-width feed. */
@Composable
fun FeedItemView(item: FeedItem, compact: Boolean = false) {
    if (item is FeedItem.Video && item.video.id in HiddenVideos.ids) return
    when (item) {
        is FeedItem.Video -> if (compact) CompactVideoCard(item.video) else VideoCard(item.video)
        is FeedItem.ShortsShelf -> ShortsShelfRow(item.title, item.shorts)
        is FeedItem.Channel -> ChannelRow(item.channel)
        is FeedItem.Playlist -> PlaylistRow(item.playlist)
        is FeedItem.Header -> Text(item.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(12.dp))
    }
}

// ---------------------------------------------------------------- paging

/** Simple paged list state: call [loadMore] near the end; [refresh] to reload. */
class PagedState<T>(private val loader: suspend (next: Any?) -> Paged<T>) {
    var items by mutableStateOf<List<T>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var refreshing by mutableStateOf(false); private set
    private var next: Any? = null
    var ended by mutableStateOf(false); private set
    private var started = false

    suspend fun loadMore() {
        if (loading || ended) return
        loading = true; error = null
        runCatching { loader(if (started) next else null) }
            .onSuccess { p ->
                items = if (started) items + p.items else p.items
                started = true; next = p.next; ended = p.next == null
            }
            .onFailure { error = it.message ?: it.javaClass.simpleName }
        loading = false
    }

    suspend fun refresh() {
        refreshing = true
        started = false; ended = false; next = null; loading = false
        loadMore()
        refreshing = false
    }
}

@Composable
fun <T> rememberPaged(vararg keys: Any?, loader: suspend (next: Any?) -> Paged<T>): PagedState<T> {
    val st = remember(*keys) { PagedState(loader) }
    LaunchedEffect(st) { if (st.items.isEmpty()) st.loadMore() }
    return st
}

/**
 * LazyColumn showing a [PagedState] with infinite scroll, loading/error/empty states and pull-to-refresh.
 * [header] is rendered above the items.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> PagedColumn(
    state: PagedState<T>,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    emptyText: String = "Nothing here yet",
    compactSkeleton: Boolean = false,
    header: LazyListScope.() -> Unit = {},
    itemContent: @Composable (T) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val view = androidx.compose.ui.platform.LocalView.current
    val pull = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = { Haptics.tick(view); scope.launch { state.refresh() } },
        modifier = modifier, state = pull,
        indicator = {
            androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                state = pull, isRefreshing = state.refreshing, modifier = Modifier.align(Alignment.TopCenter),
                containerColor = YT.Surface, color = YT.Text,
            )
        },
    ) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = contentPadding) {
            header()
            items(state.items.size) { i ->
                if (i >= state.items.size - 4) LaunchedEffect(state.items.size) { state.loadMore() }
                itemContent(state.items[i])
            }
            item {
                when {
                    state.loading && state.items.isEmpty() -> SkeletonFeed(compact = compactSkeleton)
                    state.loading -> Loading()
                    state.error != null -> ErrorView(state.error!!, { scope.launch { state.loadMore() } })
                    state.items.isEmpty() && state.ended -> EmptyView(emptyText)
                }
            }
        }
    }
}
