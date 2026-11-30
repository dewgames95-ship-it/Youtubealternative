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

private val TAB_ORDER = listOf("videos" to "Videos", "shorts" to "Shorts", "livestreams" to "Live", "playlists" to "Playlists")
private val SORTS = listOf("Latest", "Popular", "Oldest")

/** "1.2M views" -> 1_200_000 (0 when unknown). */
private fun parseViews(s: String?): Double {
    val m = Regex("([0-9][0-9,.]*)\\s*([KMB])?", RegexOption.IGNORE_CASE).find(s ?: return 0.0) ?: return 0.0
    val n = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return 0.0
    return n * when (m.groupValues[2].uppercase()) { "K" -> 1e3; "M" -> 1e6; "B" -> 1e9; else -> 1.0 }
}

@Composable
fun ChannelScreen(channelId: String) {
    val nav = LocalNavigator.current
    var details by remember(channelId) { mutableStateOf<ChannelDetails?>(null) }
    var error by remember(channelId) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    val ctx = LocalContext.current

    LaunchedEffect(channelId, attempt) {
        details = null; error = null
        runCatching { Repository.channel(channelId) }
            .onSuccess { details = it }
            .onFailure { error = it.message ?: it.javaClass.simpleName }
    }

    Column(Modifier.fillMaxSize().background(YT.Bg)) {
        BackTopBar(onBack = { nav.back() }, background = YT.Bg) {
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
                }
            }
        }
        val d = details
        when {
            d != null -> ChannelBody(d, channelId)
            error != null -> ErrorView(error!!, { attempt++ })
            else -> Loading(Modifier.fillMaxSize())
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ChannelBody(d: ChannelDetails, requested: String) {
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val loggedIn by AuthStore.loggedIn.collectAsState()
    val ctx = LocalContext.current

    val tabs = remember(d) { TAB_ORDER.filter { it.first in d.tabs.keys }.ifEmpty { listOf("videos" to "Videos") } }
    var tabIdx by remember(d) { mutableIntStateOf(0) }
    var sortIdx by remember(d) { mutableIntStateOf(0) }
    var expanded by remember(d) { mutableStateOf(false) }
    var subscribed by remember(d) { mutableStateOf(false) }
    var busy by remember(d) { mutableStateOf(false) }
    val key = tabs[tabIdx.coerceIn(tabs.indices)].first

    val state = rememberPaged<FeedItem>(d, key) { next ->
        when {
            key == "videos" && next == null -> d.videos
            else -> d.tabs[key]?.let { Repository.channelTab(it, next) } ?: Paged(emptyList())
        }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(state, listState) {
        snapshotFlow { listState.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) >= it.totalItemsCount - 4 } }
            .collect { if (it) state.loadMore() }
    }

    val handle = remember(d, requested) {
        Regex("@[A-Za-z0-9._-]+").find(requested)?.value ?: d.handle
    }
    val shown = remember(state.items, sortIdx, key) {
        val vids = state.items
        if (key != "videos") vids else when (sortIdx) {
            1 -> vids.sortedByDescending { (it as? FeedItem.Video)?.video?.let { v -> parseViews(v.views) } ?: 0.0 }
            2 -> vids.reversed()
            else -> vids
        }
    }

    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.fillMaxWidth()) {
                d.banner?.let {
                    AsyncImage(it, null, Modifier.padding(horizontal = 12.dp).fillMaxWidth().aspectRatio(16f / 6f)
                        .clip(RoundedCornerShape(12.dp)).background(YT.Chip), contentScale = ContentScale.Crop)
                    Spacer(Modifier.height(12.dp))
                }
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(d.avatar, 72.dp, d.name)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.name, color = YT.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 28.sp)
                        val sub = listOfNotNull(handle, d.subscribers).joinToString(" · ")
                        if (sub.isNotEmpty()) Text(sub, color = YT.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                }
                d.description?.takeIf { it.isNotBlank() }?.let { desc ->
                    Text(
                        if (!expanded && desc.length > 90) desc.take(90).trimEnd() + "...more" else desc,
                        color = YT.TextSecondary, fontSize = 14.sp,
                        maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).clickable { expanded = !expanded },
                    )
                }
                Box(
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(50))
                        .background(if (subscribed) YT.Chip else YT.SubscribeBg)
                        .clickable(enabled = !busy) {
                            if (!loggedIn) { nav.login(); return@clickable }
                            busy = true
                            scope.launch {
                                val ok = if (subscribed) Repository.unsubscribe(d.id) else Repository.subscribe(d.id)
                                if (ok) subscribed = !subscribed
                                else android.widget.Toast.makeText(ctx, "Action failed", android.widget.Toast.LENGTH_SHORT).show()
                                busy = false
                            }
                        }.padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (subscribed) "Subscribed" else "Subscribe", fontSize = 14.sp, fontWeight = FontWeight.Medium,
                        color = if (subscribed) YT.Text else YT.SubscribeText)
                }
                Spacer(Modifier.height(8.dp))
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
                        Tab(selected = i == tabIdx, onClick = { tabIdx = i },
                            selectedContentColor = YT.Text, unselectedContentColor = YT.TextSecondary,
                            text = { Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium) })
                    }
                }
            }
        }
        if (key == "videos") item { ChipRow(SORTS, sortIdx, { sortIdx = it }) }

        if (key == "shorts") {
            val rows = shown.chunked(3)
            itemsIndexed(rows) { _, row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { fi ->
                        val v = (fi as? FeedItem.Video)?.video
                        if (v != null) ShortCard(v, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        } else {
            itemsIndexed(shown) { _, fi -> FeedItemView(fi) }
        }
        item {
            val sc = rememberCoroutineScope()
            when {
                state.loading -> Loading()
                state.error != null -> ErrorView(state.error!!, { sc.launch { state.loadMore() } })
                state.items.isEmpty() && state.ended -> EmptyView("Nothing here yet")
            }
        }
    }
}
