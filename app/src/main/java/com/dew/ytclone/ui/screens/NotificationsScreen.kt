package com.dew.ytclone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.data.model.NotificationItem
import com.dew.ytclone.data.model.Paged
import com.dew.ytclone.ui.LocalNavigator
import com.dew.ytclone.ui.components.Avatar
import com.dew.ytclone.ui.components.ChipRow
import com.dew.ytclone.ui.components.PagedColumn
import com.dew.ytclone.ui.components.rememberPaged
import com.dew.ytclone.ui.screens.home.SignInPrompt
import com.dew.ytclone.ui.theme.YT

/** A notification plus the section header to print above it (if it starts a new section). */
private data class NotifRow(val n: NotificationItem, val header: String?)

private fun sectionOf(time: String): String {
    val t = time.lowercase()
    return when {
        "second" in t || "minute" in t || "hour" in t || "just now" in t -> "Today"
        "day" in t -> "This week"
        else -> "Older"
    }
}

/** Loader that tags rows with section headers; resets its running state on a fresh load (next == null). */
private class NotifLoader(private val mentionsOnly: Boolean) {
    private var important = 0
    private var last: String? = null

    suspend fun load(next: Any?): Paged<NotifRow> {
        if (next == null) { important = 0; last = null }
        val p = Repository.notifications(next)
        com.dew.ytclone.ui.screens.home.HomeStore.markSeen(p.items.map { it.id })
        val rows = ArrayList<NotifRow>()
        for (n in p.items) {
            if (mentionsOnly && !n.text.contains("mention", ignoreCase = true)) continue
            val section = if (important < 3 && n.unread) { important++; "Important" } else sectionOf(n.time)
            val header = if (section != last) section else null
            last = section
            rows += NotifRow(n, header)
        }
        return Paged(rows, p.next)
    }
}

@Composable
fun NotificationsScreen() {
    val nav = LocalNavigator.current
    val loggedIn by AuthStore.loggedIn.collectAsState()
    var chip by remember { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize().background(YT.Bg)) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = YT.Text) }
            Text("Notifications", color = YT.Text, fontSize = 22.sp, fontWeight = FontWeight.Normal, modifier = Modifier.weight(1f))
            IconButton(onClick = { nav.search() }) { Icon(Icons.Outlined.Search, "Search", tint = YT.Text) }
            IconButton(onClick = {}) { Icon(Icons.Outlined.MoreVert, "More", tint = YT.Text) }
        }
        if (!loggedIn) {
            SignInPrompt("Sign in to see your notifications", onSignIn = { nav.login() })
            return@Column
        }
        ChipRow(listOf("All", "Mentions"), chip, { chip = it })
        val loader = remember(chip) { NotifLoader(chip == 1) }
        val state = rememberPaged(chip) { next -> loader.load(next) }
        PagedColumn(state, Modifier.fillMaxSize(), emptyText = "No notifications") { row ->
            if (row.header != null) Text(
                row.header, color = YT.TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
            )
            NotificationRow(row.n)
        }
    }
}

@Composable
private fun NotificationRow(n: NotificationItem) {
    val nav = LocalNavigator.current
    Row(
        Modifier.fillMaxWidth().clickable(enabled = n.videoId != null) { n.videoId?.let { id -> nav.video(com.dew.ytclone.data.model.VideoItem(id = id, title = n.text.substringAfter(": ", n.text), thumbnail = n.thumbnail ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg")) } }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(16.dp), contentAlignment = Alignment.Center) {
            if (n.unread) Box(Modifier.size(8.dp).clip(CircleShape).background(YT.Blue))
        }
        Avatar(n.avatar, 48.dp, n.text)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(n.text, color = YT.Text, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (n.time.isNotBlank()) Text(n.time, color = YT.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
        }
        if (!n.thumbnail.isNullOrEmpty()) {
            Spacer(Modifier.width(8.dp))
            AsyncImage(
                n.thumbnail, null,
                Modifier.width(128.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(YT.Chip),
                contentScale = ContentScale.Crop,
            )
        }
        IconButton(onClick = {}, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Outlined.MoreVert, null, tint = YT.Text, modifier = Modifier.size(20.dp))
        }
    }
}
