package com.dew.ytclone.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.data.model.FeedItem
import com.dew.ytclone.data.model.PlaylistItem
import com.dew.ytclone.data.model.VideoItem
import com.dew.ytclone.ui.LocalNavigator
import com.dew.ytclone.ui.Session
import com.dew.ytclone.ui.components.Avatar
import com.dew.ytclone.ui.components.Badge
import com.dew.ytclone.ui.components.MoreButton
import com.dew.ytclone.ui.components.ProgressLine
import com.dew.ytclone.ui.screens.you.PillButton
import com.dew.ytclone.ui.theme.YT
import com.dew.ytclone.ui.components.pressable
import kotlinx.coroutines.launch

private val GradTop = Color(0xFF1B3A1B)
private val HandleGreen = Color(0xFF8BC34A)

private class LibraryData(
    val history: List<VideoItem> = emptyList(),
    val watchLater: VideoItem? = null,
    val liked: VideoItem? = null,
    val playlists: List<PlaylistItem> = emptyList(),
    val historyFailed: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YouScreen() {
    val nav = LocalNavigator.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val loggedIn by AuthStore.loggedIn.collectAsState()
    val account by Session.account.collectAsState()
    var data by remember { mutableStateOf<LibraryData?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var sheet by remember { mutableStateOf(false) }

    LaunchedEffect(loggedIn, reload) {
        data = null
        if (!loggedIn) return@LaunchedEffect
        val hist = runCatching { Repository.history() }
        val wl = runCatching { Repository.watchLater() }.getOrNull()
        val ll = runCatching { Repository.likedVideos() }.getOrNull()
        val pl = runCatching { Repository.libraryPlaylists() }.getOrNull()
        fun first(p: com.dew.ytclone.data.model.Paged<FeedItem>?) =
            p?.items?.filterIsInstance<FeedItem.Video>()?.firstOrNull()?.video
        data = LibraryData(
            history = hist.getOrNull()?.items?.filterIsInstance<FeedItem.Video>()?.map { it.video }
                ?.takeIf { it.isNotEmpty() } ?: com.dew.ytclone.player.LocalHistory.all(),
            watchLater = first(wl), liked = first(ll),
            playlists = pl?.items?.filterIsInstance<FeedItem.Playlist>()?.map { it.playlist }
                ?.filter { it.id != "WL" && it.id != "LL" }.orEmpty(),
            historyFailed = hist.isFailure,
        )
    }

    fun handleOrToast(): String? {
        val h = account?.handle?.takeIf { it.isNotBlank() }
        if (h == null) Toast.makeText(ctx, "Channel not available", Toast.LENGTH_SHORT).show()
        return h?.let { if (it.startsWith("@")) it else "@$it" }
    }

    LazyColumn(Modifier.fillMaxSize().background(YT.Bg), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(GradTop, YT.Bg)))
                    .statusBarsPadding().padding(bottom = 16.dp)
            ) {
                // top row
                Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(Color(0x33FFFFFF)).clickable { sheet = true }
                            .padding(start = 14.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Accounts", color = YT.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Icon(Icons.Filled.KeyboardArrowDown, null, tint = YT.Text, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton({ nav.notifications() }) { Icon(Icons.Outlined.Notifications, "Notifications", tint = YT.Text) }
                    IconButton({ nav.search() }) { Icon(Icons.Outlined.Search, "Search", tint = YT.Text) }
                    IconButton({ nav.settings() }) { Icon(Icons.Outlined.Settings, "Settings", tint = YT.Text) }
                }
                if (loggedIn) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(account?.avatar, 96.dp, account?.name ?: "")
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(account?.name ?: "Your account", color = YT.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold,
                                maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 32.sp)
                            account?.handle?.takeIf { it.isNotBlank() }?.let {
                                Text(if (it.startsWith("@")) it else "@$it", color = HandleGreen, fontSize = 15.sp)
                            }
                        }
                    }
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("View channel", Color(0xFFD7F5C8), Color(0xFF0F0F0F)) { handleOrToast()?.let { nav.channel(it) } }
                        PillButton("Switch account", YT.Chip, YT.Text) { sheet = true }
                    }
                } else {
                    Column(
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp)).background(Color(0x33000000)).padding(20.dp),
                    ) {
                        Text("Sign in to see your history, playlists and more", color = YT.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(16.dp))
                        PillButton("Sign in", Color.White, Color(0xFF0F0F0F)) { nav.login() }
                    }
                }
            }
        }

        if (!loggedIn) {
            val local = com.dew.ytclone.player.LocalHistory.all()
            if (local.isNotEmpty()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().clickable { nav.playlist("HISTORY") }.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("History", color = YT.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Icon(Icons.Filled.ChevronRight, null, tint = YT.Text, modifier = Modifier.size(28.dp))
                    }
                }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(local.take(20), key = { it.id }) { HistoryCard(it) }
                    }
                }
            }
        }
        if (loggedIn) {
            val d = data
            // ---- History
            item {
                Row(
                    Modifier.fillMaxWidth().clickable { nav.playlist("HISTORY") }.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("History", color = YT.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Icon(Icons.Filled.ChevronRight, null, tint = YT.Text, modifier = Modifier.size(28.dp))
                }
            }
            item {
                when {
                    d == null -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = YT.Red, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                    }
                    d.history.isEmpty() -> Text(
                        if (d.historyFailed) "Couldn't load history. Tap to retry." else "Videos you watch will show up here",
                        color = YT.TextSecondary, fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            .clickable(enabled = d.historyFailed) { reload++ },
                    )
                    else -> LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(d.history.take(20), key = { it.id }) { HistoryCard(it) }
                    }
                }
            }
            // ---- Library
            item {
                Text("Library", color = YT.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp))
            }
            item {
                LibraryRow("Watch Later", "Private", d?.watchLater?.thumbnail, Icons.Filled.AccessTime) { nav.playlist("WL") }
            }
            item {
                LibraryRow("Liked videos", "Private", d?.liked?.thumbnail, Icons.Filled.ThumbUp) { nav.playlist("LL") }
            }
            d?.playlists?.let { pls ->
                items(pls, key = { it.id }) { p ->
                    LibraryRow(p.title, p.subtitle ?: p.videoCount ?: "Playlist", p.thumbnail, null) { nav.playlist(p.id) }
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                SimpleRow(Icons.Outlined.PlayCircleOutline, "Your videos") { handleOrToast()?.let { nav.channel(it) } }
            }
        }
        item {
            SimpleRow(Icons.Outlined.Download, "Downloads") { Toast.makeText(ctx, "Coming soon", Toast.LENGTH_SHORT).show() }
            SimpleRow(Icons.Outlined.Settings, "Settings") { nav.settings() }
        }
    }

    if (sheet) ModalBottomSheet(onDismissRequest = { sheet = false }, containerColor = YT.Surface) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text("Accounts", color = YT.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            if (loggedIn) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(account?.avatar, 44.dp, account?.name ?: "")
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(account?.name ?: "Signed in", color = YT.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        account?.handle?.let { Text(it, color = YT.TextSecondary, fontSize = 13.sp) }
                    }
                }
                SheetRow("Sign out") {
                    sheet = false
                    AuthStore.logout()
                    scope.launch { Session.refresh() }
                }
            }
            SheetRow("Add account") { sheet = false; nav.login() }
        }
    }
}

@Composable
private fun SheetRow(text: String, onClick: () -> Unit) {
    Text(text, color = YT.Text, fontSize = 16.sp, modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 16.dp))
}

@Composable
private fun HistoryCard(v: VideoItem) {
    val nav = LocalNavigator.current
    Column(Modifier.width(170.dp).pressable(0.96f) { nav.video(v) }) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(YT.Chip)) {
            AsyncImage(v.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            v.duration?.let { Badge(it, Modifier.align(Alignment.BottomEnd).padding(6.dp)) }
            com.dew.ytclone.ui.components.watched(v)?.let { ProgressLine(it, Modifier.align(Alignment.BottomStart)) }
        }
        Row(Modifier.padding(top = 8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(v.title, color = YT.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp)
                Text(v.channelName, color = YT.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
            MoreButton(v)
        }
    }
}

@Composable
private fun LibraryRow(title: String, subtitle: String, thumb: String?, overlay: ImageVector?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.width(170.dp)) {
            // "card behind" bar for the stacked look
            Box(Modifier.padding(horizontal = 12.dp).fillMaxWidth().height(6.dp)
                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)).background(Color(0xFF555555)))
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(YT.Chip)) {
                if (thumb != null) AsyncImage(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (overlay != null) Box(
                    Modifier.align(Alignment.BottomEnd).padding(6.dp).size(26.dp).clip(CircleShape).background(Color(0xCC000000)),
                    contentAlignment = Alignment.Center,
                ) { Icon(overlay, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                else Icon(Icons.AutoMirrored.Outlined.PlaylistPlay, null, tint = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).size(24.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(top = 10.dp)) {
            Text(title, color = YT.Text, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 24.sp)
            Text(subtitle, color = YT.TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
        }
        Icon(Icons.Filled.MoreVert, null, tint = YT.Text, modifier = Modifier.padding(top = 10.dp).size(24.dp))
    }
}

@Composable
private fun SimpleRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = YT.Text, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(24.dp))
        Text(title, color = YT.Text, fontSize = 16.sp)
    }
}
