package com.dew.ytclone.web

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.data.model.NotificationItem
import com.dew.ytclone.ui.theme.YT

/** YouTube-app style notifications page (the mobile site has none), opened from the injected bell. */
@Composable
fun NotificationsOverlay(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var items by remember { mutableStateOf<List<NotificationItem>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var next by remember { mutableStateOf<Any?>(null) }
    var loadingMore by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) {
        error = null
        runCatching { Repository.notifications(null) }
            .onSuccess { items = it.items; next = it.next; YouTubeWeb.setUnread(0) }
            .onFailure { error = it.message ?: "Couldn't load notifications" }
    }
    Column(Modifier.fillMaxSize().background(YT.Bg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = YT.Text) }
            Text("Notifications", fontSize = 21.sp, color = YT.Text, modifier = Modifier.padding(start = 8.dp))
        }
        val list = items
        when {
            !AuthStore.loggedIn.value -> Center("Sign in to see your notifications")
            error != null && list == null -> Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                Text(error!!, color = YT.TextSecondary); TextButton(onClick = { reload++ }) { Text("Retry", color = YT.Blue) }
            }
            list == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = YT.Red) }
            list.isEmpty() -> Center("No notifications yet")
            else -> LazyColumn(Modifier.fillMaxSize()) {
                val groups = list.groupBy { section(it.time) }
                listOf("Today", "This week", "Older").forEach { title ->
                    val g = groups[title] ?: return@forEach
                    item { Text(title, color = YT.Text, fontSize = 16.sp, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp)) }
                    items(g, key = { it.id + title }) { n -> NotificationRow(n) { n.videoId?.let { YouTubeWeb.open("https://m.youtube.com/watch?v=$it") }; onClose() } }
                }
                if (next != null) item {
                    LaunchedEffect(list.size) {
                        if (!loadingMore) {
                            loadingMore = true
                            runCatching { Repository.notifications(next) }.onSuccess { items = list + it.items; next = it.next }
                            loadingMore = false
                        }
                    }
                    Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { CircularProgressIndicator(color = YT.Red, modifier = Modifier.size(24.dp)) }
                }
            }
        }
    }
}

private fun section(t: String) = when {
    t.contains("second") || t.contains("minute") || t.contains("hour") || t.contains("now") -> "Today"
    t.contains("day") || (t.contains("1 week")) -> "This week"
    else -> "Older"
}

@Composable
private fun Center(text: String) = Box(Modifier.fillMaxSize(), Alignment.Center) { Text(text, color = YT.TextSecondary) }

@Composable
private fun NotificationRow(n: NotificationItem, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 6.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)) {
        Box(Modifier.width(10.dp).padding(top = 22.dp)) {
            if (n.unread) Box(Modifier.size(5.dp).clip(CircleShape).background(YT.Blue))
        }
        AsyncImage(n.avatar, null, Modifier.size(48.dp).clip(CircleShape).background(YT.Chip), contentScale = ContentScale.Crop)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(n.text, color = YT.Text, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(n.time, color = YT.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
        }
        if (n.thumbnail != null) {
            Spacer(Modifier.width(10.dp))
            AsyncImage(n.thumbnail, null, Modifier.width(120.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(YT.Chip), contentScale = ContentScale.Crop)
        }
    }
}
