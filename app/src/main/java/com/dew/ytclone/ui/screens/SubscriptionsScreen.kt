package com.dew.ytclone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dew.ytclone.data.model.FeedItem
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.ui.LocalNavigator
import com.dew.ytclone.ui.components.ChipRow
import com.dew.ytclone.ui.components.FeedItemView
import com.dew.ytclone.ui.components.PagedColumn
import com.dew.ytclone.ui.components.rememberPaged
import com.dew.ytclone.ui.screens.home.HomeStore
import com.dew.ytclone.ui.screens.home.SignInPrompt
import com.dew.ytclone.ui.screens.you.BackTopBar
import com.dew.ytclone.ui.theme.YT

private val SubsChips = listOf("All", "Today", "Videos", "Shorts", "Live", "Posts")
private const val SUBS_KEY = "tab:Subs"

@Composable
fun SubscriptionsScreen() {
    val nav = LocalNavigator.current
    val loggedIn by AuthStore.loggedIn.collectAsState()
    var chip by rememberSaveable { mutableIntStateOf(0) }
    var sel by remember { mutableStateOf<com.dew.ytclone.data.model.ChannelItem?>(null) }
    UnreadEffect(loggedIn)

    CollapsingTopBar(resetKey = chip, bar = {
        HomeTopBar(
            unread = HomeStore.unread, loggedIn = loggedIn,
            onBell = { nav.notifications() }, onSearch = { nav.search() },
        )
    }) {
        if (!loggedIn) {
            SignInPrompt("Sign in to see updates from your subscriptions", onSignIn = { nav.login() })
            return@CollapsingTopBar
        }
        val state = remember { HomeStore.feed(SUBS_KEY) }
        val listState = remember { HomeStore.list(SUBS_KEY) }
        LaunchedEffect(state) { if (state.items.isEmpty() || state.error != null) state.loadMore() }

        PagedColumn(
            state, Modifier.fillMaxSize(), listState = listState,
            emptyText = "No new videos from your subscriptions",
            header = {
                item(key = "subs-strip") { SubsStrip(onAll = { nav.nav.navigate("channels") }, selected = sel?.id, onSelect = { sel = it }) }
                sel?.let { c ->
                    item(key = "visit") {
                        androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            androidx.compose.material3.Text(c.name, color = YT.Text, fontSize = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                modifier = Modifier.weight(1f), maxLines = 1)
                            androidx.compose.material3.Text("Visit channel", color = YT.Blue, fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                                modifier = Modifier.clickable { nav.channel(c.id) }.padding(8.dp))
                        }
                    }
                }
                item(key = "subs-chips") { ChipRow(SubsChips, chip, { chip = it }) }
            },
        ) { item ->
            val show = when (chip) {
                2 -> item !is FeedItem.Video || !item.video.isShort
                3 -> item is FeedItem.Video && item.video.isShort || item is FeedItem.ShortsShelf
                4 -> item is FeedItem.Video && item.video.isLive
                else -> true
            }
            val c = sel
            val mine = c == null || (item is FeedItem.Video && (item.video.channelId == c.id || item.video.channelName == c.name))
            if (show && mine) FeedItemView(item)
        }
    }
}

/** Full list of subscribed channels (opened from the "All" button of the subscriptions strip). */
@Composable
fun SubscribedChannelsScreen() {
    val nav = LocalNavigator.current
    val state = rememberPaged<FeedItem>("channels") { next -> Repository.subscribedChannels(next) }
    Column(Modifier.fillMaxSize().background(YT.Bg)) {
        BackTopBar(title = "All subscriptions", onBack = { nav.back() })
        PagedColumn(state, Modifier.fillMaxSize(), emptyText = "No subscriptions yet") { FeedItemView(it) }
    }
}
