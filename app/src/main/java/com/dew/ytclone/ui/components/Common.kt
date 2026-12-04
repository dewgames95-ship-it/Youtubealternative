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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.pointerInput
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

/**
 * 2026 YouTube feed card: rounded tile tinted with the thumbnail's colour, title under the thumbnail,
 * then avatar + channel / views and quick actions (like, comments, save, more).
 */
@Composable
fun VideoCard(v: VideoItem, onMore: (() -> Unit)? = null) {
    val nav = LocalNavigator.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val view = androidx.compose.ui.platform.LocalView.current
    var menu by remember { mutableStateOf(false) }
    var liked by remember(v.id) { mutableStateOf(false) }
    val thumb = remember { arrayOfNulls<androidx.compose.ui.geometry.Rect>(1) }
    var tint by remember(v.thumbnail) { mutableStateOf(CardBase) }
    LaunchedEffect(v.thumbnail) {
        com.dew.ytclone.player.Ambient.color(ctx, v.thumbnail)?.let { tint = androidx.compose.ui.graphics.lerp(CardBase, Color(it), 0.13f) }
    }
    val bg by androidx.compose.animation.animateColorAsState(tint, androidx.compose.animation.core.tween(400), label = "card")
    fun toast(s: String) = android.widget.Toast.makeText(ctx, s, android.widget.Toast.LENGTH_SHORT).show()

    Column(
        Modifier.fillMaxWidth().padding(bottom = 14.dp).clip(RoundedCornerShape(16.dp))
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(bg, CardBase)))
            .warmOnTouch(v.id)
            .pressable(0.985f, onLongClick = { menu = true }) { nav.video(v, thumb[0]) }
    ) {
        if (menu) VideoMenuSheet(v) { menu = false }
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(YT.Chip)
            .onGloballyPositioned { thumb[0] = it.boundsInWindow() }) {
            AsyncImage(v.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            when {
                v.isLive -> LiveBadge(Modifier.align(Alignment.BottomEnd).padding(10.dp))
                v.duration != null -> Badge(v.duration, Modifier.align(Alignment.BottomEnd).padding(10.dp))
            }
            watched(v)?.let { ProgressLine(it, Modifier.align(Alignment.BottomStart)) }
        }
        Text(v.title, fontSize = 16.sp, lineHeight = 22.sp, color = YT.Text, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(v.channelAvatar, 36.dp, v.channelName,
                Modifier.clip(CircleShape).clickable(enabled = v.channelId != null) { v.channelId?.let { nav.channel(it) } })
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (v.channelName.isNotBlank()) Text(v.channelName, fontSize = 12.sp, color = YT.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = if (v.isLive) v.views?.replace(" views", " watching") ?: "Live" else v.meta.replace(" views", "").let { if (it.isNotBlank() && it.first().isDigit()) "▷ $it" else it }
                if (meta.isNotBlank()) Text(meta, fontSize = 12.sp, lineHeight = 16.sp, color = YT.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            CardAction(if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, "Like") {
                if (!com.dew.ytclone.data.auth.AuthStore.loggedIn.value) { toast("Sign in to like videos"); return@CardAction }
                val t = !liked; liked = t; Haptics.confirm(view)
                scope.launch { if (!(if (t) Repository.like(v.id) else Repository.removeLike(v.id))) liked = !t }
            }
            var showComments by remember(v.id) { mutableStateOf(false) }
            CardAction(Icons.AutoMirrored.Outlined.Chat, "Comments") { showComments = true }
            if (showComments) {
                val cs = remember(v.id) { PagedState<com.dew.ytclone.data.model.CommentItem> { n -> Repository.comments(v.id, n) } }
                com.dew.ytclone.player.CommentsSheet(v.id, cs) { showComments = false }
            }
            var saved by remember(v.id) { mutableStateOf(false) }
            CardAction(if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, "Save") {
                if (!com.dew.ytclone.data.auth.AuthStore.loggedIn.value) { toast("Sign in to save videos"); return@CardAction }
                val t = !saved; saved = t; Haptics.confirm(view)
                scope.launch {
                    val ok = if (t) Repository.addToWatchLater(v.id) else Repository.removeFromWatchLater(v.id)
                    if (!ok) saved = !t
                    toast(if (!ok) "Couldn't update" else if (t) "Saved to Watch later" else "Removed from Watch later")
                }
            }
            MoreButton(v, onMore)
        }
    }
}

private val CardBase = Color(0xFF212121)

@Composable
private fun CardAction(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, onClick: () -> Unit) {
    Box(Modifier.size(42.dp).clip(CircleShape).pressable(0.8f, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = YT.Text, modifier = Modifier.size(24.dp))
    }
}

/** Red "((•)) LIVE" pill. */
@Composable
fun LiveBadge(modifier: Modifier = Modifier) {
    Row(modifier.clip(RoundedCornerShape(50)).background(Color(0xFFCC0000)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Sensors, null, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("LIVE", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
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
    Row(Modifier.fillMaxWidth().warmOnTouch(v.id).pressable(0.98f, onLongClick = { menu = true }) { nav.video(v, thumb[0]) }.padding(start = 14.dp, end = 2.dp, top = 6.dp, bottom = 6.dp)) {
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
        MoreButton(v, onMore)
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
    Box {
        IconButton(onClick = { onMore?.invoke() ?: run { open = true } }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Filled.MoreHoriz, null, tint = YT.Text, modifier = Modifier.size(22.dp))
        }
        if (open) VideoMenuSheet(v) { open = false }
    }
}
/** Vertical Shorts card with title overlay (search grid / channel). */
@Composable
fun ShortCard(v: VideoItem, modifier: Modifier = Modifier, rounded: Boolean = true, ratio: Float = 9f / 16f) {
    val nav = LocalNavigator.current
    var menu by remember { mutableStateOf(false) }
    Box(modifier.pressable(0.96f, onLongClick = { menu = true }) { nav.shorts(v.id) }.aspectRatio(ratio)
        .then(if (rounded) Modifier.clip(RoundedCornerShape(12.dp)) else Modifier).background(YT.Chip)) {
        if (menu) VideoMenuSheet(v) { menu = false }
        AsyncImage(v.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (isNew(v)) Text("New", color = Color(0xFF0F0F0F), fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1,
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(6.dp)).background(Color.White)
                .padding(horizontal = 6.dp, vertical = 2.dp))
        Icon(Icons.Filled.MoreHoriz, null, tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(22.dp))
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth()
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3000000))))
            .padding(start = 10.dp, end = 10.dp, top = 24.dp, bottom = 10.dp)) {
            Text(v.title, color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0x99000000), blurRadius = 6f)))
        }
    }
}

/** "New" badge for uploads from the last couple of days. */
private fun isNew(v: VideoItem): Boolean = v.published?.let { p ->
    listOf("second", "minute", "hour", "1 day").any { p.contains(it, ignoreCase = true) }
} ?: false

/** Home "Shorts" section: rounded tile with a 2x2 grid of tall cards (2026 app). */
@Composable
fun ShortsShelfRow(title: String, shorts: List<VideoItem>) {
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp).clip(RoundedCornerShape(16.dp)).background(CardBase)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 10.dp)) {
            Text(title.ifBlank { "Shorts" }, color = YT.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(Icons.Filled.MoreHoriz, null, tint = YT.Text, modifier = Modifier.padding(10.dp).size(22.dp))
        }
        shorts.take(4).chunked(2).forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth().padding(bottom = if (r == 0) 3.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                row.forEach { ShortCard(it, Modifier.weight(1f), rounded = false, ratio = 0.66f) }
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
    if (item is FeedItem.Video && (item.video.id in HiddenVideos.ids || item.video.channelId in HiddenVideos.channels)) return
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
    var onFirst: ((List<T>) -> Unit)? = null
    val loaded get() = started

    suspend fun loadMore() {
        if (loading || ended) return
        loading = true; error = null
        runCatching { loader(if (started) next else null) }
            .onSuccess { p ->
                if (!started) onFirst?.invoke(p.items)
                items = if (started) items + p.items else p.items
                started = true; next = p.next; ended = p.next == null
            }
            .onFailure { error = it.message ?: it.javaClass.simpleName }
        loading = false
    }

    /** Show cached items instantly; the next loadMore() replaces them with fresh data. */
    fun seed(list: List<T>) { if (items.isEmpty()) items = list }

    /** Insert an item at the top (e.g. a comment the user just posted). */
    fun prepend(item: T) { items = listOf(item) + items }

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

/** Begin fetching the video's streams on finger down (doesn't consume the touch). */
fun Modifier.warmOnTouch(id: String): Modifier = this.pointerInput(id) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
        // only a still finger (tap / hold), not a scroll
        val slop = viewConfiguration.touchSlop
        val t0 = System.currentTimeMillis()
        while (true) {
            val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
            if ((ch.position - down.position).getDistance() > slop) break
            if (!ch.pressed || System.currentTimeMillis() - t0 > 90) { Repository.warm(id); break }
        }
    }
}

/** Classic full-width card (watch page "up next" list): edge-to-edge thumbnail, avatar, title, channel · views · date, ⋯. */
@Composable
fun FlatVideoCard(v: VideoItem) {
    val nav = LocalNavigator.current
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().warmOnTouch(v.id).pressable(0.99f, onLongClick = { menu = true }) { nav.video(v) }.padding(bottom = 18.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF1A1A1A))) {
            AsyncImage(v.thumbnail, v.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            when {
                v.isLive -> LiveBadge(Modifier.align(Alignment.BottomEnd).padding(8.dp))
                v.duration != null -> Badge(v.duration, Modifier.align(Alignment.BottomEnd).padding(8.dp))
            }
            watched(v)?.let { ProgressLine(it, Modifier.align(Alignment.BottomStart)) }
        }
        Row(Modifier.padding(start = 12.dp, top = 10.dp)) {
            Avatar(v.channelAvatar, 36.dp, v.channelName, Modifier.clickable(enabled = v.channelId != null) { v.channelId?.let { nav.channel(it) } })
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(v.title, color = YT.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 20.sp)
                Text(listOfNotNull(v.channelName.ifBlank { null }, v.views?.let { "▷ " + it.removeSuffix(" views") }, v.published).joinToString("  "),
                    color = YT.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            }
            Box { IconButton({ menu = true }) { Icon(androidx.compose.material.icons.Icons.Filled.MoreHoriz, "More", tint = YT.Text, modifier = Modifier.size(20.dp)) }
                if (menu) VideoMenuSheet(v) { menu = false } }
        }
    }
}
