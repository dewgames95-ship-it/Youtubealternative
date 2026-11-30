package com.dew.ytclone.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dew.ytclone.R
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.data.model.ChannelItem
import com.dew.ytclone.ui.LocalNavigator
import com.dew.ytclone.ui.components.Avatar
import com.dew.ytclone.ui.components.ChipRow
import com.dew.ytclone.ui.components.FeedItemView
import com.dew.ytclone.ui.components.PagedColumn
import com.dew.ytclone.ui.screens.home.HomeChips
import com.dew.ytclone.ui.screens.home.HomeStore
import com.dew.ytclone.ui.screens.home.HomeTabs
import com.dew.ytclone.ui.screens.home.SignInPrompt
import com.dew.ytclone.ui.theme.YT
import kotlin.math.roundToInt

private val TopBarHeight = 56.dp
private val TabSelectedBg = Color(0xFF30262A)

@Composable
fun HomeScreen() {
    val nav = LocalNavigator.current
    val loggedIn by AuthStore.loggedIn.collectAsState()

    // login state changed (login / logout) -> cached feeds are stale
    remember(loggedIn) {
        if (HomeStore.loggedInSeen != null && HomeStore.loggedInSeen != loggedIn) HomeStore.reset()
        HomeStore.loggedInSeen = loggedIn
    }

    val tab = HomeStore.tab
    val chip = HomeStore.chip

    // unread notification badge
    LaunchedEffect(loggedIn) {
        HomeStore.unread = if (!loggedIn) 0 else
            runCatching { Repository.notifications(null).items.count { it.unread } }.getOrDefault(HomeStore.unread)
    }

    // top bar hide-on-scroll
    val barMaxPx = with(LocalDensity.current) { TopBarHeight.toPx() }
    var barOffset by remember { mutableFloatStateOf(0f) }
    val connection = remember(barMaxPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val old = barOffset
                val new = (old + available.y).coerceIn(-barMaxPx, 0f)
                barOffset = new
                return Offset(0f, new - old)
            }
        }
    }
    LaunchedEffect(tab, chip) { barOffset = 0f }

    Column(Modifier.fillMaxSize().background(YT.Bg).nestedScroll(connection)) {
        Box(
            Modifier.fillMaxWidth().clipToBounds().layout { m, c ->
                val p = m.measure(c)
                val off = barOffset.coerceIn(-p.height.toFloat(), 0f)
                layout(p.width, (p.height + off).roundToInt().coerceAtLeast(0)) { p.placeRelative(0, off.roundToInt()) }
            }
        ) {
            HomeTopBar(
                unread = HomeStore.unread, loggedIn = loggedIn,
                onBell = { nav.notifications() }, onSearch = { nav.search() },
            )
        }
        HomeTabsRow(tab) { HomeStore.tab = it }
        if (tab == 0) ChipRow(HomeChips, chip, { HomeStore.chip = it })

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (tab == 1 && !loggedIn) {
                SignInPrompt("Sign in to see updates from your subscriptions", onSignIn = { nav.login() })
            } else {
                FeedPane(HomeStore.feedKey(tab, chip), isSubs = tab == 1)
            }
        }
    }
}

@Composable
private fun FeedPane(key: String, isSubs: Boolean) {
    val state = remember(key) { HomeStore.feed(key) }
    val listState = remember(key) { HomeStore.list(key) }
    LaunchedEffect(state) { if (state.items.isEmpty() || state.error != null) state.loadMore() }

    PagedColumn(
        state, Modifier.fillMaxSize(), listState = listState,
        emptyText = if (isSubs) "No new videos from your subscriptions" else "Nothing here yet",
        header = { if (isSubs) item(key = "subs-strip") { SubsStrip() } },
    ) { FeedItemView(it) }
}

@Composable
private fun HomeTopBar(unread: Int, loggedIn: Boolean, onBell: () -> Unit, onSearch: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(TopBarHeight).background(YT.Bg).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.ic_yt_logo), null, Modifier.size(width = 28.dp, height = 20.dp))
        Spacer(Modifier.width(4.dp))
        Text("YouTube", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.9).sp, maxLines = 1)
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onBell) {
            Box {
                Icon(Icons.Outlined.NotificationsNone, "Notifications", tint = YT.Text, modifier = Modifier.size(26.dp).align(Alignment.Center))
                if (loggedIn && unread > 0) {
                    Text(
                        if (unread > 9) "9+" else "$unread", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-4).dp)
                            .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                            .clip(RoundedCornerShape(8.dp)).background(YT.Red).padding(horizontal = 4.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
        IconButton(onClick = onSearch) { Icon(Icons.Outlined.Search, "Search", tint = YT.Text, modifier = Modifier.size(26.dp)) }
    }
}

@Composable
private fun HomeTabsRow(selected: Int, onSelect: (Int) -> Unit) {
    LazyRow(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(HomeTabs.size) { i ->
            val sel = i == selected
            Text(
                HomeTabs[i], color = if (sel) Color.White else YT.TextSecondary,
                fontSize = 16.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(if (sel) TabSelectedBg else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }
    }
}

/** Horizontal strip of subscribed channels on top of the Subs feed. */
@Composable
private fun SubsStrip() {
    val nav = LocalNavigator.current
    val loggedIn by AuthStore.loggedIn.collectAsState()
    LaunchedEffect(loggedIn) {
        if (loggedIn && HomeStore.subs.isEmpty()) HomeStore.subs = Repository.guideSubscriptions()
    }
    val subs = HomeStore.subs
    if (subs.isEmpty()) return
    LazyRow(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(subs, key = { it.id }) { c -> SubAvatar(c) { nav.channel(c.id) } }
        item(key = "all") {
            Box(Modifier.height(64.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                Text("All", color = YT.Blue, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun SubAvatar(c: ChannelItem, onClick: () -> Unit) {
    Column(Modifier.width(68.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp)) {
            Avatar(c.avatar, 64.dp, c.name)
            if (c.hasNew) Box(
                Modifier.align(Alignment.BottomEnd).size(14.dp).clip(CircleShape).background(YT.Bg).padding(2.dp)
                    .clip(CircleShape).background(YT.Blue)
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(c.name, color = YT.Text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
