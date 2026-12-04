package com.dew.ytclone.ui.screens

import androidx.compose.ui.graphics.graphicsLayer

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import com.dew.ytclone.ui.components.pressable
import com.dew.ytclone.ui.screens.home.HomeChips
import com.dew.ytclone.ui.screens.home.HomeStore
import com.dew.ytclone.ui.theme.YT
import kotlin.math.roundToInt

internal val TopBarHeight = 56.dp

@Composable
fun HomeScreen() {
    val nav = LocalNavigator.current
    val loggedIn by AuthStore.loggedIn.collectAsState()

    // login state changed (login / logout) -> cached feeds are stale
    remember(loggedIn) {
        if (HomeStore.loggedInSeen != null && HomeStore.loggedInSeen != loggedIn) HomeStore.reset()
        HomeStore.loggedInSeen = loggedIn
    }

    val tab = 0
    val chip = HomeStore.chip

    // unread notification badge
    UnreadEffect(loggedIn)

    CollapsingTopBar(resetKey = chip, bar = {
        HomeTopBar(
            unread = HomeStore.unread, loggedIn = loggedIn,
            onBell = { nav.notifications() }, onSearch = { nav.search() },
        )
    }) {
        GlowTabs(HomeChips, chip) { HomeStore.chip = it }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            FeedPane(HomeStore.feedKey(tab, chip), isSubs = false)
        }
    }
}

/**
 * Real-app top bar: slides away while scrolling down, comes back on any scroll up,
 * and snaps fully open/closed when the fling ends.
 */
@Composable
internal fun CollapsingTopBar(resetKey: Any?, bar: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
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
            override suspend fun onPostFling(consumed: androidx.compose.ui.unit.Velocity, available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                val target = if (barOffset < -barMaxPx / 2) -barMaxPx else 0f
                if (barOffset != target) androidx.compose.animation.core.animate(barOffset, target,
                    animationSpec = androidx.compose.animation.core.tween(180)) { v, _ -> barOffset = v }
                return androidx.compose.ui.unit.Velocity.Zero
            }
        }
    }
    LaunchedEffect(resetKey) { barOffset = 0f }

    Column(Modifier.fillMaxSize().background(YT.Bg).nestedScroll(connection)) {
        Box(
            Modifier.fillMaxWidth().clipToBounds().layout { m, c ->
                val p = m.measure(c)
                val off = barOffset.coerceIn(-p.height.toFloat(), 0f)
                layout(p.width, (p.height + off).roundToInt().coerceAtLeast(0)) { p.placeRelative(0, off.roundToInt()) }
            }
        ) { bar() }
        content()
    }
}

/** Loads the unread notification count (bell badge) into [HomeStore.unread]. */
@Composable
internal fun UnreadEffect(loggedIn: Boolean) {
    LaunchedEffect(loggedIn) {
        while (true) {
            HomeStore.unread = if (!loggedIn) 0 else
                runCatching { Repository.notifications(null).items.count { it.unread && it.id !in HomeStore.seenNotifs() } }.getOrDefault(HomeStore.unread)
            kotlinx.coroutines.delay(120_000)
        }
    }
}

@Composable
internal fun FeedPane(key: String, isSubs: Boolean) {
    val state = remember(key) { HomeStore.feed(key) }
    val listState = remember(key) { HomeStore.list(key) }
    LaunchedEffect(state) { if (!state.loaded || state.error != null) state.loadMore() }

    PagedColumn(
        state, Modifier.fillMaxSize(), listState = listState,
        emptyText = if (isSubs) "No new videos from your subscriptions" else "Nothing here yet",
        header = { if (isSubs) item(key = "subs-strip") { SubsStrip() } },
    ) { FeedItemView(it) }
}

@Composable
internal fun HomeTopBar(unread: Int, loggedIn: Boolean, onBell: () -> Unit, onSearch: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(TopBarHeight).background(YT.Bg).padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.ic_yt_logo), null, Modifier.size(width = 34.dp, height = 24.dp))
        Spacer(Modifier.width(4.dp))
        // YouTube Premium wordmark: tall condensed bold
        Text("Premium", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp, maxLines = 1,
            fontFamily = PremiumFont)
        Spacer(Modifier.weight(1f))
        // bell: badge drawn over an unclipped box so the "9+" is never cut
        Box(Modifier.size(48.dp)) {
            Box(Modifier.fillMaxSize().clip(CircleShape).pressable(0.9f, onClick = onBell), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.NotificationsNone, "Notifications", tint = YT.Text, modifier = Modifier.size(28.dp))
            }
            if (loggedIn && unread > 0) Text(
                if (unread > 9) "9+" else "$unread", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                lineHeight = 13.sp, maxLines = 1, softWrap = false,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = 4.dp)
                    .wrapContentSize(unbounded = true)
                    .defaultMinSize(minWidth = 20.dp, minHeight = 18.dp)
                    .clip(RoundedCornerShape(50)).background(YT.Red).padding(horizontal = 5.dp, vertical = 2.dp),
            )
        }
        Box(Modifier.size(48.dp).clip(CircleShape).pressable(0.9f, onClick = onSearch), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Search, "Search", tint = YT.Text, modifier = Modifier.size(28.dp))
        }
    }
}

/** Condensed bold system font, close to the YouTube Premium wordmark. */
/** Rounded condensed grotesk (Barlow Semi Condensed, OFL) - close to the Premium wordmark. */
internal val PremiumFont = androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(com.dew.ytclone.R.font.premium_semibold, FontWeight.SemiBold))

/** Horizontal strip of subscribed channels on top of the Subs feed. */
@Composable
internal fun SubsStrip(onAll: () -> Unit = {}, selected: String? = null, onSelect: ((ChannelItem?) -> Unit)? = null) {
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
        items(subs, key = { it.id }) { c ->
            Box(Modifier.graphicsLayer { alpha = if (selected == null || selected == c.id) 1f else 0.4f }) {
                SubAvatar(c) { if (onSelect != null) onSelect(if (selected == c.id) null else c) else nav.channel(c.id) }
            }
        }
        item(key = "all") {
            Box(Modifier.height(72.dp).clickable(onClick = onAll).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                Text("All", color = YT.Blue, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun SubAvatar(c: ChannelItem, onClick: () -> Unit) {
    Column(Modifier.width(76.dp).pressable(0.93f, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp)) {
            Avatar(c.avatar, 72.dp, c.name)
            if (c.hasNew) Box(
                Modifier.align(Alignment.BottomEnd).size(18.dp).clip(CircleShape).background(YT.Bg).padding(3.dp)
                    .clip(CircleShape).background(YT.Blue)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(c.name, color = YT.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}


/** 2025+ YouTube top tabs: plain text, the selected one in a dark pill with a soft red glow border. */
@Composable
internal fun GlowTabs(tabs: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    LazyRow(
        Modifier.fillMaxWidth().background(YT.Bg),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(tabs.size) { i ->
            val sel = i == selected
            Box(
                Modifier.height(40.dp).clip(RoundedCornerShape(50))
                    .then(
                        if (sel) Modifier
                            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF3A2424), Color(0xFF231A1A))))
                            .border(1.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0x99FF4E45), Color(0x33FF4E45))), RoundedCornerShape(50))
                        else Modifier
                    )
                    .then(Modifier.pressable(0.94f) { onSelect(i) }).padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(tabs[i], color = YT.Text, fontSize = 17.sp, fontWeight = if (sel) FontWeight.Medium else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}
