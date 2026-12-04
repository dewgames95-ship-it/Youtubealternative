package com.dew.ytclone.ui.components

import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Share
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.ui.unit.sp
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.dew.ytclone.App
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.data.model.VideoItem
import com.dew.ytclone.ui.LocalNavigator
import com.dew.ytclone.ui.theme.YT
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- touch feel

/** Short vibration like the real app (like, long-press, seek, snap). */
object Haptics {
    fun tick(v: View) { v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    fun click(v: View) { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
    fun long(v: View) { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
    fun confirm(v: View) {
        v.performHapticFeedback(if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
    }
}

/**
 * Native-feeling tap: ripple + slight shrink while pressed (springs back), optional long press with haptic.
 * Use instead of `clickable` on cards, chips and icons.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.pressable(
    pressedScale: Float = 0.97f,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) pressedScale else 1f,
        if (pressed) tween(90) else spring(dampingRatio = 0.55f, stiffness = 600f), label = "press")
    val view = LocalView.current
    this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .combinedClickable(
            interactionSource = source, indication = ripple(color = Color.White),
            enabled = enabled,
            onLongClick = onLongClick?.let { l -> { Haptics.long(view); l() } },
            onClick = onClick,
        )
}

// ---------------------------------------------------------------- skeleton loading

/** Moving grey highlight used by skeleton placeholders. */
@Composable
fun shimmerBrush(): Brush {
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(-600f, 1600f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "x")
    return Brush.linearGradient(
        listOf(Color(0xFF222222), Color(0xFF323232), Color(0xFF222222)),
        start = androidx.compose.ui.geometry.Offset(x, 0f), end = androidx.compose.ui.geometry.Offset(x + 500f, 200f),
    )
}

/** Placeholder for a full-width video card while the feed loads. */
@Composable
fun SkeletonVideoCard(brush: Brush = shimmerBrush()) {
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF1A1A1A)).padding(bottom = 16.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(brush))
        Row(Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(brush))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Box(Modifier.fillMaxWidth(0.92f).height(16.dp).clip(RoundedCornerShape(4.dp)).background(brush))
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth(0.6f).height(16.dp).clip(RoundedCornerShape(4.dp)).background(brush))
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth(0.45f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(brush))
            }
        }
    }
}

/** Placeholder for a compact (thumbnail left) row. */
@Composable
fun SkeletonCompactRow(brush: Brush = shimmerBrush()) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
        Box(Modifier.width(172.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(brush))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(top = 2.dp)) {
            Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(4.dp)).background(brush))
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth(0.7f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(brush))
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth(0.5f).height(11.dp).clip(RoundedCornerShape(4.dp)).background(brush))
        }
    }
}

@Composable
fun SkeletonFeed(count: Int = 4, compact: Boolean = false) {
    val brush = shimmerBrush()
    Column { repeat(count) { if (compact) SkeletonCompactRow(brush) else SkeletonVideoCard(brush) } }
}

// ---------------------------------------------------------------- "Not interested"

/** Videos hidden with "Not interested" (kept locally). */
object HiddenVideos {
    private val sp by lazy { App.instance.getSharedPreferences("hidden", Context.MODE_PRIVATE) }
    var ids by mutableStateOf(runCatching { sp.getStringSet("ids", emptySet())!!.toSet() }.getOrDefault(emptySet()))
        private set
    fun hide(id: String) { ids = ids + id; sp.edit().putStringSet("ids", ids.toList().takeLast(500).toSet()).apply() }
    fun undo(id: String) { ids = ids - id; sp.edit().putStringSet("ids", ids).apply() }

    /** "Don't recommend channel" */
    var channels by mutableStateOf(runCatching { sp.getStringSet("channels", emptySet())!!.toSet() }.getOrDefault(emptySet()))
        private set
    fun hideChannel(id: String) { channels = channels + id; sp.edit().putStringSet("channels", channels).apply() }
}

// ---------------------------------------------------------------- video menu (3-dot / long press)

/** Rounded popup menu with the real app's video actions (3-dot / long press). */
@Composable
fun VideoMenuSheet(v: VideoItem, onDismiss: () -> Unit) {
    val nav = LocalNavigator.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val loggedIn by AuthStore.loggedIn.collectAsState()
    fun toast(s: String) = android.widget.Toast.makeText(ctx, s, android.widget.Toast.LENGTH_SHORT).show()
    androidx.compose.material3.DropdownMenu(
        expanded = true, onDismissRequest = onDismiss,
        shape = RoundedCornerShape(18.dp), containerColor = Color(0xFF282828),
        offset = androidx.compose.ui.unit.DpOffset((-8).dp, 0.dp),
        modifier = Modifier.widthIn(min = 260.dp),
    ) {
        val inWl = v.id in Repository.watchLaterIds
        MenuItem(Icons.Outlined.Schedule, if (inWl) "Remove from Watch Later" else "Save to Watch Later") {
            onDismiss()
            if (!loggedIn) { toast("Sign in to save videos"); return@MenuItem }
            scope.launch {
                if (inWl) toast(if (Repository.removeFromWatchLater(v.id)) "Removed from Watch later" else "Couldn't remove")
                else toast(if (Repository.addToWatchLater(v.id)) "Saved to Watch later" else "Couldn't save")
            }
        }
        MenuItem(Icons.Outlined.BookmarkBorder, "Save to playlist") {
            if (!loggedIn) { onDismiss(); toast("Sign in to save videos"); return@MenuItem }
            PlaylistPicker.open(v.id)
            onDismiss()
        }
        MenuItem(Icons.Outlined.Download, "Download") {
            onDismiss()
            scope.launch { runCatching { Repository.stream(v.id) }.onSuccess { PlaylistPicker.download.value = it }.onFailure { toast("Couldn't load video") } }
        }
        MenuItem(Icons.Outlined.Share, "Share") {
            onDismiss()
            ctx.startActivity(android.content.Intent.createChooser(
                android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, v.url), null))
        }
        MenuItem(Icons.Outlined.Block, "Not interested") { onDismiss(); HiddenVideos.hide(v.id); toast("Video removed") }
        if (v.channelId != null) MenuItem(Icons.Outlined.RemoveCircleOutline, "Don't recommend channel") {
            onDismiss(); HiddenVideos.hideChannel(v.channelId); toast("We won't recommend this channel")
        }
    }
}

@Composable
private fun MenuItem(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) {
    androidx.compose.material3.DropdownMenuItem(
        text = { androidx.compose.material3.Text(text, color = YT.Text, fontSize = 18.sp, maxLines = 1) },
        leadingIcon = { androidx.compose.material3.Icon(icon, null, tint = YT.Text, modifier = Modifier.size(26.dp)) },
        onClick = onClick,
        contentPadding = PaddingValues(start = 20.dp, end = 28.dp),
        modifier = Modifier.height(60.dp),
    )
}

/** App-wide "Save to playlist" and "Download" sheets (opened from any video menu). */
object PlaylistPicker {
    val videoId = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val download = kotlinx.coroutines.flow.MutableStateFlow<com.dew.ytclone.data.model.StreamDetails?>(null)
    fun open(id: String) { videoId.value = id }
}

@Composable
fun GlobalVideoSheets() {
    val id by PlaylistPicker.videoId.collectAsState()
    val dl by PlaylistPicker.download.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    dl?.let { com.dew.ytclone.player.DownloadSheet(it) { PlaylistPicker.download.value = null } }
    val vid = id ?: return
    var lists by remember(vid) { mutableStateOf<List<Triple<String, String, Boolean>>?>(null) }
    LaunchedEffect(vid) { lists = Repository.playlistsFor(vid) }
    com.dew.ytclone.player.FloatingSheet({ PlaylistPicker.videoId.value = null }) {
        androidx.compose.material3.Text("Save video to…", color = YT.Text, fontSize = 17.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
        val l = lists
        when {
            l == null -> Loading(Modifier.fillMaxWidth().padding(24.dp))
            l.isEmpty() -> androidx.compose.material3.Text("No playlists found", color = YT.TextSecondary, modifier = Modifier.padding(20.dp))
            else -> l.forEach { (pid, title, has) ->
                var checked by remember(pid) { mutableStateOf(has) }
                Row(Modifier.fillMaxWidth().clickable {
                    val t = !checked; checked = t
                    scope.launch {
                        val ok = Repository.editPlaylist(pid, vid, t)
                        if (!ok) checked = !t
                        android.widget.Toast.makeText(ctx, if (!ok) "Couldn't update" else if (t) "Saved to $title" else "Removed from $title", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked, null, colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = YT.Text, checkmarkColor = YT.Bg))
                    Spacer(Modifier.width(12.dp))
                    androidx.compose.material3.Text(title, color = YT.Text, fontSize = 16.sp)
                }
            }
        }
    }
}
