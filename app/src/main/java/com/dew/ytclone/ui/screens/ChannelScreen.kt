package com.dew.ytclone.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.data.model.ChannelDetails
import com.dew.ytclone.data.model.FeedItem
import com.dew.ytclone.data.model.Paged
import com.dew.ytclone.ui.LocalNavigator
import com.dew.ytclone.ui.components.*
import com.dew.ytclone.ui.screens.you.BackTopBar
import com.dew.ytclone.ui.theme.YT
import kotlinx.coroutines.launch
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import com.dew.ytclone.data.model.VideoItem

// Home is built from the Videos/Shorts tabs; Posts opens on YouTube (not in the public API)
private val TAB_ORDER = listOf("home" to "Home", "videos" to "Videos", "shorts" to "Shorts", "livestreams" to "Live",
    "playlists" to "Playlists", "posts" to "Posts")
private val SORTS = listOf("Latest", "Popular", "Oldest")

/** "1.2M views" -> 1_200_000 (0 when unknown). */
private fun parseViews(s: String?): Double {
    val m = Regex("([0-9][0-9,.]*)\\s*([KMB])?", RegexOption.IGNORE_CASE).find(s ?: return 0.0) ?: return 0.0
    val n = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return 0.0
    return n * when (m.groupValues[2].uppercase()) { "K" -> 1e3; "M" -> 1e6; "B" -> 1e9; else -> 1.0 }
}

private fun sortItems(items: List<FeedItem>, sort: Int) = when (sort) {
    1 -> items.sortedByDescending { (it as? FeedItem.Video)?.video?.let { v -> parseViews(v.views) } ?: 0.0 }
    2 -> items.reversed()
    else -> items
}

private fun openUrl(ctx: android.content.Context, url: String) = runCatching {
    ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
fun ChannelScreen(channelId: String) {
    val nav = LocalNavigator.current
    var details by remember(channelId) { mutableStateOf<ChannelDetails?>(null) }
    var error by remember(channelId) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val listState = rememberLazyListState()
    val collapsed by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }

    LaunchedEffect(channelId, attempt) {
        details = null; error = null
        runCatching { Repository.channel(channelId) }
            .onSuccess { details = it }
            .onFailure { error = it.message ?: it.javaClass.simpleName }
    }

    Column(Modifier.fillMaxSize().background(YT.Bg)) {
        // channel name appears in the bar once the header scrolls away
        BackTopBar(title = if (collapsed) details?.name.orEmpty() else "", onBack = { nav.back() }, background = YT.Bg) {
            IconButton({ nav.search() }) { Icon(Icons.Outlined.Search, "Search", tint = YT.Text) }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "More", tint = YT.Text) }
                DropdownMenu(menu, { menu = false }, containerColor = YT.Surface) {
                    DropdownMenuItem(text = { Text("Share") }, onClick = {
                        menu = false
                        val url = details?.let { "https://www.youtube.com/channel/${it.id}" } ?: channelId
                        runCatching {
                            ctx.startActivity(android.content.Intent.createChooser(
                                android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(android.content.Intent.EXTRA_TEXT, url), null))
                        }
                    })
                    DropdownMenuItem(text = { Text("Open in YouTube") }, onClick = {
                        menu = false; details?.let { openUrl(ctx, "https://www.youtube.com/channel/${it.id}") }
                    })
                }
            }
        }
        val d = details
        when {
            d != null -> ChannelBody(d, channelId, listState)
            error != null -> ErrorView(error!!, { attempt++ })
            else -> SkeletonFeed(5, compact = true)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ChannelBody(d: ChannelDetails, requested: String, listState: androidx.compose.foundation.lazy.LazyListState) {
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val loggedIn by AuthStore.loggedIn.collectAsState()
    val ctx = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current

    val tabs = remember(d) {
        TAB_ORDER.filter { it.first == "home" || it.first == "posts" || it.first in d.tabs.keys }
    }
    var tabIdx by remember(d) { mutableIntStateOf(0) }
    var sortIdx by remember(d) { mutableIntStateOf(0) }
    var sortSheet by remember { mutableStateOf(false) }
    var expanded by remember(d) { mutableStateOf(false) }
    var aboutOpen by remember { mutableStateOf(false) }
    if (aboutOpen) ChannelAboutSheet(d.id, d.name, d.description) { aboutOpen = false }
    val posts = remember(d) { mutableStateListOf<ChannelExtras.Post>() }
    var postsNext by remember(d) { mutableStateOf<String?>(null) }
    var postsState by remember(d) { mutableIntStateOf(0) } // 0 idle,1 loading,2 done
    var subscribed by remember(d) { mutableStateOf(false) }
    var busy by remember(d) { mutableStateOf(false) }
    val key = tabs[tabIdx.coerceIn(tabs.indices)].first

    // real subscribe state (from any of the channel's videos)
    LaunchedEffect(d, loggedIn) {
        if (!loggedIn) return@LaunchedEffect
        val vid = d.videos.items.firstNotNullOfOrNull { (it as? FeedItem.Video)?.video?.id } ?: return@LaunchedEffect
        subscribed = Repository.watchState(vid).second
    }

    val state = rememberPaged<FeedItem>(d, key) { next ->
        when {
            key == "home" || key == "posts" -> Paged(emptyList())
            key == "videos" && next == null -> d.videos
            else -> d.tabs[key]?.let { Repository.channelTab(it, next) } ?: Paged(emptyList())
        }
    }
    // Home: a few shorts next to the latest videos
    var homeShorts by remember(d) { mutableStateOf<List<VideoItem>>(emptyList()) }
    LaunchedEffect(d) {
        d.tabs["shorts"]?.let { t -> runCatching { Repository.channelTab(t) }.onSuccess { p -> homeShorts = p.items.mapNotNull { (it as? FeedItem.Video)?.video }.take(6) } }
    }
    LaunchedEffect(state, listState) {
        snapshotFlow { listState.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) >= it.totalItemsCount - 4 } }
            .collect { if (it && key != "home") state.loadMore() }
    }

    val handle = remember(d, requested) { Regex("@[A-Za-z0-9._-]+").find(requested)?.value ?: d.handle }
    val shown = remember(state.items, sortIdx, key) { if (key == "videos" || key == "shorts") sortItems(state.items, sortIdx) else state.items }
    val links = remember(d) { Regex("https?://[^\\s)]+").findAll(d.description.orEmpty()).map { it.value }.distinct().toList() }

    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.fillMaxWidth()) {
                d.banner?.let {
                    AsyncImage(it, null, Modifier.padding(horizontal = 12.dp).fillMaxWidth().aspectRatio(16f / 5f)
                        .clip(RoundedCornerShape(12.dp)).background(YT.Chip), contentScale = ContentScale.Crop)
                    Spacer(Modifier.height(14.dp))
                }
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(d.avatar, 80.dp, d.name)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.name, color = YT.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 30.sp)
                        handle?.let { Text(it, color = YT.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp)) }
                        d.subscribers?.let { Text(it, color = YT.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp)) }
                    }
                }
                d.description?.takeIf { it.isNotBlank() }?.let { desc ->
                    val flat = desc.replace("\n", " ")
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            if (!expanded && flat.length > 80) {
                                append(flat.take(80).trimEnd() + "… ")
                                pushStyle(androidx.compose.ui.text.SpanStyle(color = YT.Text, fontWeight = FontWeight.Medium)); append("more"); pop()
                            } else append(desc)
                        },
                        color = YT.TextSecondary, fontSize = 14.sp, lineHeight = 19.sp,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).clickable { aboutOpen = true },
                    )
                }
                if (links.isNotEmpty()) Row(
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp).clickable { aboutOpen = true },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Link, null, tint = YT.Text, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(links.first().removePrefix("https://").removePrefix("http://").removePrefix("www.").substringBefore('/'),
                        color = YT.Blue, fontSize = 14.sp, maxLines = 1)
                    if (links.size > 1) Text(" and ${links.size - 1} more link${if (links.size > 2) "s" else ""}", color = YT.TextSecondary, fontSize = 14.sp)
                }
                // Subscribe / Subscribed ▾ + Join + Community
                Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(50))
                            .background(if (subscribed) YT.Chip else YT.SubscribeBg)
                            .pressable(0.96f, enabled = !busy) {
                                if (!loggedIn) { nav.login(); return@pressable }
                                busy = true; Haptics.confirm(view)
                                scope.launch {
                                    val ok = if (subscribed) Repository.unsubscribe(d.id) else Repository.subscribe(d.id)
                                    if (ok) subscribed = !subscribed
                                    else android.widget.Toast.makeText(ctx, "Action failed", android.widget.Toast.LENGTH_SHORT).show()
                                    busy = false
                                }
                            },
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (subscribed) { Icon(Icons.Outlined.NotificationsNone, null, tint = YT.Text, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
                        Text(if (subscribed) "Subscribed" else "Subscribe", fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            color = if (subscribed) YT.Text else YT.SubscribeText)
                        if (subscribed) { Spacer(Modifier.width(4.dp)); Icon(Icons.Outlined.KeyboardArrowDown, null, tint = YT.Text, modifier = Modifier.size(18.dp)) }
                    }
                    OutlinePill("Join") { openUrl(ctx, "https://www.youtube.com/channel/${d.id}/join") }
                    OutlinePill("Community") { tabIdx = tabs.indexOfFirst { it.first == "posts" }.coerceAtLeast(0) }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
        stickyHeader {
            Column(Modifier.fillMaxWidth().background(YT.Bg)) {
                SecondaryScrollableTabRow(
                    selectedTabIndex = tabIdx.coerceIn(tabs.indices), containerColor = YT.Bg, contentColor = YT.Text,
                    edgePadding = 8.dp, divider = { HorizontalDivider(color = YT.Divider.copy(alpha = 0.5f), thickness = 0.5.dp) },
                    indicator = {
                        TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(tabIdx.coerceIn(tabs.indices)), height = 2.dp, color = YT.Text)
                    },
                ) {
                    tabs.forEachIndexed { i, (_, label) ->
                        Tab(selected = i == tabIdx, onClick = { tabIdx = i; sortIdx = 0; Haptics.tick(view) },
                            selectedContentColor = YT.Text, unselectedContentColor = YT.TextSecondary,
                            text = { Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium) })
                    }
                }
            }
        }

        when (key) {
            "home" -> {
                val vids = d.videos.items.mapNotNull { (it as? FeedItem.Video)?.video }
                item { SectionHeader("Videos") { tabIdx = tabs.indexOfFirst { it.first == "videos" }.coerceAtLeast(0) } }
                items(vids.take(5), key = { "h" + it.id }) { v -> CompactVideoCard(v) }
                if (homeShorts.isNotEmpty()) {
                    item { SectionHeader("Shorts") { tabIdx = tabs.indexOfFirst { it.first == "shorts" }.coerceAtLeast(0) } }
                    item {
                        androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(homeShorts, key = { "s" + it.id }) { v -> ShortTile(v, Modifier.width(150.dp)) }
                        }
                    }
                }
                if (vids.size > 5) {
                    item { SectionHeader("More videos") { tabIdx = tabs.indexOfFirst { it.first == "videos" }.coerceAtLeast(0) } }
                    items(vids.drop(5).take(10), key = { "m" + it.id }) { v -> CompactVideoCard(v) }
                }
            }
            "posts" -> {
                item {
                    LaunchedEffect(d.id) {
                        if (postsState == 0) { postsState = 1; val (l, n) = ChannelExtras.posts(d.id, null); posts += l; postsNext = n; postsState = 2 }
                    }
                }
                items(posts.size) { i ->
                    PostCard(posts[i]) { nav.video(VideoItem(id = it, title = "")) }
                    if (i == posts.size - 1 && postsNext != null && postsState == 2) LaunchedEffect(i) {
                        postsState = 1; val (l, n) = ChannelExtras.posts(d.id, postsNext); posts += l; postsNext = n; postsState = 2
                    }
                }
                if (postsState == 1) item { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), color = YT.Text) } }
                if (postsState == 2 && posts.isEmpty()) item {
                    Text("No posts", color = YT.TextSecondary, modifier = Modifier.fillMaxWidth().padding(32.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            "shorts" -> {
                item { SortChips(sortIdx) { sortIdx = it } }
                val rows = shown.mapNotNull { (it as? FeedItem.Video)?.video }.chunked(3)
                items(rows.size) { r ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 1.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        rows[r].forEach { v -> ShortTile(v, Modifier.weight(1f), rounded = false) }
                        repeat(3 - rows[r].size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            "videos" -> {
                item {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(
                            Modifier.clip(RoundedCornerShape(8.dp)).background(YT.Chip).pressable(0.94f) { sortSheet = true }
                                .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(SORTS[sortIdx], color = YT.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Icon(Icons.Outlined.KeyboardArrowDown, null, tint = YT.Text, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                items(shown.size) { i -> (shown[i] as? FeedItem.Video)?.video?.let { CompactVideoCard(it) } ?: FeedItemView(shown[i]) }
            }
            else -> items(shown.size) { i -> (shown[i] as? FeedItem.Video)?.video?.let { CompactVideoCard(it) } ?: FeedItemView(shown[i]) }
        }
        if (key != "home" && key != "posts") item {
            val sc = rememberCoroutineScope()
            when {
                state.loading -> SkeletonFeed(3, compact = true)
                state.error != null -> ErrorView(state.error!!, { sc.launch { state.loadMore() } })
                state.items.isEmpty() && state.ended -> EmptyView("Nothing here yet")
            }
        }
    }

    if (sortSheet) ModalBottomSheet(onDismissRequest = { sortSheet = false }, containerColor = Color(0xFF212121)) {
        Text("Sort by", color = YT.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        SORTS.forEachIndexed { i, label ->
            Row(
                Modifier.fillMaxWidth().clickable { sortIdx = i; sortSheet = false; Haptics.tick(view) }.padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (i == 0) "$label (default)" else label, color = YT.Text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                if (i == sortIdx) Icon(Icons.Rounded.Check, null, tint = YT.Text)
            }
        }
        Spacer(Modifier.navigationBarsPadding().height(12.dp))
    }
}

@Composable
private fun OutlinePill(text: String, onClick: () -> Unit) {
    Text(text, color = YT.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.height(38.dp).clip(RoundedCornerShape(50)).border(1.dp, Color(0xFF4A4A4A), RoundedCornerShape(50))
            .pressable(0.95f, onClick = onClick).wrapContentHeight(Alignment.CenterVertically).padding(horizontal = 16.dp))
}

@Composable
private fun SectionHeader(title: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = YT.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = YT.Text, modifier = Modifier.size(26.dp))
    }
}

@Composable
private fun SortChips(sel: Int, onSelect: (Int) -> Unit) = ChipRow(SORTS, sel, onSelect)

/** Short thumbnail with the view count over it (channel Shorts grid). */
@Composable
private fun ShortTile(v: VideoItem, modifier: Modifier, rounded: Boolean = true) {
    val nav = LocalNavigator.current
    Box(modifier.aspectRatio(9f / 16f).clip(RoundedCornerShape(if (rounded) 10.dp else 0.dp)).background(YT.Chip)
        .pressable(0.97f) { nav.shorts(v.id) }) {
        AsyncImage(v.thumbnail, v.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(70.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xAA000000)))))
        Text(v.views?.let { if (it.contains("view")) it else "$it views" } ?: v.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(shadow = Shadow(Color.Black, blurRadius = 6f)),
            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
    }
}
