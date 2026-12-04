package com.dew.ytclone.player

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Reply
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.data.model.CommentItem
import com.dew.ytclone.data.model.StreamDetails
import com.dew.ytclone.data.model.VideoItem
import com.dew.ytclone.ui.LocalNavigator
import com.dew.ytclone.ui.components.pressable
import com.dew.ytclone.ui.components.Avatar
import com.dew.ytclone.ui.components.ErrorView
import com.dew.ytclone.ui.components.Loading
import com.dew.ytclone.ui.components.PagedState
import com.dew.ytclone.ui.theme.YT
import kotlinx.coroutines.launch

/** like / dislike / subscribe state of the signed-in user for one video. */
@Stable
class WatchActions(private val videoId: String) {
    var liked by mutableStateOf(false)
    var disliked by mutableStateOf(false)
    var subscribed by mutableStateOf(false)
    var saved by mutableStateOf(false)
    var loaded by mutableStateOf(false)
}

private val CardBg = Color(0xFF272727)

/** Title + "@channel  likes  views  date  more" line (tap = description panel). */
@Composable
fun TitleBlock(video: VideoItem, d: StreamDetails?, onMore: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onMore).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp)) {
        Text(
            d?.title?.ifBlank { null } ?: video.title,
            fontSize = 20.sp, fontWeight = FontWeight.Bold, color = YT.Text, lineHeight = 26.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        val channel = d?.channelName?.ifBlank { null } ?: video.channelName
        val dl by PlayerController.dislikes.collectAsState()
        val likes: String? = null // counts now sit under the like / dislike icons
        val views = d?.views?.takeIf { it >= 0 }?.let { "${Repository.compact(it)} views" } ?: video.views
        val date = d?.uploadDate ?: video.published
        Text(
            buildAnnotatedString {
                append(listOfNotNull(channel.takeIf { it.isNotBlank() }?.let { "@" + it.replace(" ", "").lowercase() }, likes, views, date).joinToString("   "))
                withStyle(SpanStyle(color = YT.Text, fontWeight = FontWeight.Medium)) { append("   more") }
            },
            fontSize = 13.sp, color = YT.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Avatar, Subscribe pill and the icon actions (like, dislike, share, Ask, more) in one row. */
@Composable
fun ChannelActionsRow(video: VideoItem, d: StreamDetails?, acts: WatchActions, onAsk: () -> Unit) {
    val nav = LocalNavigator.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val loggedIn by AuthStore.loggedIn.collectAsState()
    val channelId = d?.channelId ?: video.channelId
    val name = d?.channelName?.ifBlank { null } ?: video.channelName
    val id = d?.id ?: video.id
    var more by remember { mutableStateOf(false) }

    val hv = androidx.compose.ui.platform.LocalView.current
    fun requireLogin(): Boolean {
        if (loggedIn) return true
        toast(ctx, "Sign in to continue"); Watch.minimize(); nav.login(); return false
    }

    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(d?.channelAvatar ?: video.channelAvatar, 36.dp, name,
            Modifier.clickable(enabled = channelId != null) { channelId?.let { nav.channel(it) } })
        Spacer(Modifier.width(10.dp))
        val subscribed = acts.subscribed
        Row(
            Modifier.height(34.dp).clip(RoundedCornerShape(50))
                .background(if (subscribed) CardBg else YT.SubscribeBg)
                .clickable(enabled = channelId != null) {
                    if (!requireLogin()) return@clickable
                    val cid = channelId ?: return@clickable
                    val target = !acts.subscribed
                    acts.subscribed = target; com.dew.ytclone.ui.components.Haptics.confirm(hv)
                    scope.launch {
                        val ok = if (target) Repository.subscribe(cid) else Repository.unsubscribe(cid)
                        if (!ok) { acts.subscribed = !target; toast(ctx, "Something went wrong") }
                    }
                }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (subscribed) { Icon(Icons.Outlined.NotificationsNone, null, tint = YT.Text, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)) }
            Text(if (subscribed) "Subscribed" else "Subscribe", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                color = if (subscribed) YT.Text else YT.SubscribeText)
            val subs = d?.subscribers?.substringBefore(" ")?.takeIf { it.isNotBlank() && it.any(Char::isDigit) }
            if (subs != null) {
                Text(" $subs", fontSize = 12.sp,
                    color = (if (subscribed) YT.Text else YT.SubscribeText).copy(alpha = 0.7f))
            }
        }
        Spacer(Modifier.width(4.dp))
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        val dl by PlayerController.dislikes.collectAsState()
        val likeN = d?.likes?.takeIf { it >= 0 }?.let { Repository.compact(it + if (acts.liked) 1 else 0) }
        val dislikeN = dl?.let { Repository.compact(it + if (acts.disliked) 1 else 0) }
        ActionIcon(if (acts.liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, "Like", box = 44.dp, under = likeN ?: "Like") {
            if (!requireLogin()) return@ActionIcon
            val target = !acts.liked
            acts.liked = target; if (target) acts.disliked = false; com.dew.ytclone.ui.components.Haptics.confirm(hv)
            scope.launch {
                val ok = if (target) Repository.like(id) else Repository.removeLike(id)
                if (!ok) { acts.liked = !target; toast(ctx, "Something went wrong") }
            }
        }
        ActionIcon(if (acts.disliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown, "Dislike", box = 44.dp, under = dislikeN ?: "Dislike") {
            if (!requireLogin()) return@ActionIcon
            val target = !acts.disliked
            acts.disliked = target; if (target) acts.liked = false; com.dew.ytclone.ui.components.Haptics.click(hv)
            scope.launch {
                val ok = if (target) Repository.dislike(id) else Repository.removeLike(id)
                if (!ok) { acts.disliked = !target; toast(ctx, "Something went wrong") }
            }
        }
        ActionIcon(Icons.Outlined.AutoAwesome, "Ask", box = 44.dp, under = "Ask", onClick = onAsk)
        ActionIcon(if (acts.saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, "Save to Watch later", box = 44.dp, under = if (acts.saved) "Saved" else "Save") {
            if (!requireLogin()) return@ActionIcon
            val t = !acts.saved; acts.saved = t; com.dew.ytclone.ui.components.Haptics.confirm(hv)
            scope.launch {
                val ok = if (t) Repository.addToWatchLater(id) else Repository.removeFromWatchLater(id)
                if (!ok) acts.saved = !t
                toast(ctx, if (!ok) "Couldn't update" else if (t) "Saved to Watch later" else "Removed from Watch later")
            }
        }
        ActionIcon(Icons.Rounded.MoreHoriz, "More", box = 44.dp, under = "More") { more = true }
        }
    }

    if (more) FloatingSheet({ more = false }) {
        SheetItem(Icons.AutoMirrored.Outlined.PlaylistAdd, "Save to Watch later") {
            more = false
            if (!requireLogin()) return@SheetItem
            scope.launch { toast(ctx, if (Repository.addToWatchLater(id)) "Saved to Watch later" else "Couldn't save") }
        }
        SheetItem(Icons.Outlined.AutoAwesome, "Ask about this video") { more = false; onAsk() }
        SheetItem(ShareIcon, "Share") { more = false; shareUrl(ctx, "https://www.youtube.com/watch?v=$id") }
    }
}

/** Share arrow (Material "Reply" mirrored looks like YouTube's share icon). */
private val ShareIcon: ImageVector get() = Icons.Rounded.Reply

@Composable
internal fun ActionIcon(icon: ImageVector, desc: String, label: String? = null, box: androidx.compose.ui.unit.Dp = 46.dp, under: String? = null, onClick: () -> Unit) {
    val mirror = icon == Icons.Rounded.Reply
    if (under != null) {
        // icon with its count / name underneath (like, dislike, save …)
        Column(Modifier.widthIn(min = box).clip(RoundedCornerShape(12.dp)).pressable(0.85f, onClick = onClick).padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, desc, tint = YT.Text, modifier = Modifier.size(23.dp).then(if (mirror) Modifier.graphicsMirror() else Modifier))
            Spacer(Modifier.height(2.dp))
            Text(under, color = YT.Text, fontSize = 11.sp, maxLines = 1)
        }
        return
    }
    if (label != null) {
        Row(Modifier.height(46.dp).clip(RoundedCornerShape(50)).clickable(onClick = onClick).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, desc, tint = YT.Text, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(5.dp))
            Text(label, color = YT.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
        return
    }
    Box(Modifier.size(box).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = YT.Text, modifier = Modifier.size(if (box < 46.dp) 24.dp else 26.dp).then(if (mirror) Modifier.graphicsMirror() else Modifier))
    }
}

private fun Modifier.graphicsMirror() = this.graphicsLayer { scaleX = -1f }

@Composable
fun SheetItem(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = YT.Text, modifier = Modifier.size(26.dp).then(if (icon == Icons.Rounded.Reply) Modifier.graphicsMirror() else Modifier))
        Spacer(Modifier.width(20.dp))
        Text(title, fontSize = 17.sp, color = YT.Text)
    }
}

/** Rounded "Comments 178" card with the top comment. */
@Composable
fun CommentsCard(d: StreamDetails?, comments: PagedState<CommentItem>, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp)).background(CardBg).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Comments", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = YT.Text)
            val count = d?.commentsCount ?: -1
            if (count >= 0) Text("  " + Repository.compact(count), fontSize = 14.sp, color = YT.TextSecondary)
        }
        Spacer(Modifier.height(10.dp))
        val first = comments.items.firstOrNull()
        when {
            first != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(first.authorAvatar, 28.dp, first.author)
                Spacer(Modifier.width(12.dp))
                Text(first.text, fontSize = 14.sp, color = YT.Text, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 19.sp)
            }
            comments.loading -> Text("Loading comments…", fontSize = 14.sp, color = YT.TextSecondary)
            comments.error != null -> Text("Comments are turned off or unavailable", fontSize = 14.sp, color = YT.TextSecondary)
            else -> Text("No comments yet", fontSize = 14.sp, color = YT.TextSecondary)
        }
    }
}

/** Panel header: title + close (panels slide up under the player like the real app). */
@Composable
fun PanelHeader(title: String, onClose: () -> Unit, extra: (@Composable () -> Unit)? = null) {
    Column {
        Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(width = 40.dp, height = 4.dp).clip(CircleShape).background(Color(0xFF5F5F5F)))
        }
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = YT.Text, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            extra?.invoke()
            IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "Close", tint = YT.Text, modifier = Modifier.size(28.dp)) }
        }
    }
}

/** Description panel: title, Likes / Views / Date, description box, channel, video details. */
@Composable
fun DescriptionPanel(video: VideoItem, d: StreamDetails?, acts: WatchActions, onClose: () -> Unit) {
    val nav = LocalNavigator.current
    var expanded by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
        item { PanelHeader(d?.title?.ifBlank { null } ?: video.title, onClose) }
        item {
            val name = d?.channelName?.ifBlank { null } ?: video.channelName
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(d?.channelAvatar ?: video.channelAvatar, 32.dp, name)
                Spacer(Modifier.width(14.dp))
                Text(name, fontSize = 17.sp, color = YT.Text)
            }
        }
        item {
            val date = d?.publishDate
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                Stat(d?.likes?.takeIf { it >= 0 }?.let { Repository.compact(it) } ?: "—", "Likes")
                Stat(d?.views?.takeIf { it >= 0 }?.let { Repository.compact(it) } ?: (video.views?.substringBefore(" ") ?: "—"), "Views")
                Stat(date?.substringBeforeLast(" ") ?: (d?.uploadDate ?: "—"), date?.substringAfterLast(" ") ?: "")
            }
        }
        item {
            val text = d?.description?.ifBlank { null } ?: "No description"
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(14.dp))
                    .background(CardBg).padding(16.dp).animateContentSize()
            ) {
                Text(linkify(text), fontSize = 15.sp, color = YT.Text, lineHeight = 21.sp,
                    maxLines = if (expanded) Int.MAX_VALUE else 6, overflow = TextOverflow.Ellipsis)
                if (text.lines().size > 6 || text.length > 300) {
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(50)).border(1.dp, Color(0xFF5F5F5F), RoundedCornerShape(50))
                            .clickable { expanded = !expanded },
                        contentAlignment = Alignment.Center
                    ) { Text(if (expanded) "Show less" else "See more", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = YT.Text) }
                }
            }
        }
        item {
            val channelId = d?.channelId ?: video.channelId
            val name = d?.channelName?.ifBlank { null } ?: video.channelName
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 22.dp).clickable(enabled = channelId != null) {
                channelId?.let { onClose(); nav.channel(it) }
            }, verticalAlignment = Alignment.CenterVertically) {
                Avatar(d?.channelAvatar ?: video.channelAvatar, 44.dp, name)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, fontSize = 17.sp, color = YT.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    d?.subscribers?.let { Text(it, fontSize = 14.sp, color = YT.TextSecondary) }
                }
            }
        }
        item {
            Text("Video details", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = YT.Text, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            DetailRow(Icons.Outlined.CalendarToday, "Date", d?.publishDate ?: d?.uploadDate ?: "—")
            DetailRow(Icons.Outlined.OndemandVideo, "Views", d?.views?.takeIf { it >= 0 }?.let { "%,d".format(it) } ?: "—")
            DetailRow(Icons.Outlined.ThumbUp, "Likes", d?.likes?.takeIf { it >= 0 }?.let { "%,d".format(it) } ?: "—")
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun DetailRow(icon: ImageVector, label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = YT.TextSecondary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(18.dp))
        Text(label, fontSize = 17.sp, color = YT.TextSecondary, modifier = Modifier.weight(1f))
        Text(value, fontSize = 17.sp, color = YT.Text)
    }
}

private val urlRegex = Regex("https?://\\S+")
private val timeRegex = Regex("(?<![\\d:])(?:\\d{1,2}:)?\\d{1,2}:\\d{2}(?![\\d:])")

/** "1:02:03" -> ms */
private fun stampMs(t: String): Long = t.split(':').fold(0L) { acc, p -> acc * 60 + (p.toLongOrNull() ?: 0) } * 1000

/** Blue links: URLs open in the browser, timestamps (0:45, 1:02:03) seek the video. */
internal fun linkify(text: String) = buildAnnotatedString {
    val style = androidx.compose.ui.text.TextLinkStyles(SpanStyle(color = YT.Blue))
    val marks = (urlRegex.findAll(text).map { it to true } + timeRegex.findAll(text).map { it to false })
        .sortedBy { it.first.range.first }
    var last = 0
    for ((m, isUrl) in marks) {
        if (m.range.first < last) continue
        append(text.substring(last, m.range.first))
        val link = if (isUrl) androidx.compose.ui.text.LinkAnnotation.Url(m.value, style)
            else androidx.compose.ui.text.LinkAnnotation.Clickable("t" + m.value, style) {
                val ms = stampMs(m.value)
                if (ms <= PlayerController.duration.value.coerceAtLeast(ms)) { PlayerController.seekTo(ms); PlayerController.play() }
            }
        withLink(link) { append(m.value) }
        last = m.range.last + 1
    }
    append(text.substring(last))
}

@Composable
private fun Stat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = YT.Text)
        Text(label, fontSize = 14.sp, color = YT.TextSecondary)
    }
}

/** "3 days ago" -> seconds (for the Newest sort). */
private fun agoSeconds(s: String): Long {
    val m = Regex("(\\d+)\\s*(second|minute|hour|day|week|month|year)").find(s) ?: return 0
    val n = m.groupValues[1].toLong()
    return n * when (m.groupValues[2]) {
        "second" -> 1L; "minute" -> 60L; "hour" -> 3600L; "day" -> 86400L; "week" -> 604800L; "month" -> 2592000L; else -> 31536000L
    }
}

/** Comments panel content: header, Top / Newest chips, list, "Comment…" box. */
@Composable
fun CommentsPanel(videoId: String, state: PagedState<CommentItem>, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val listState = rememberLazyListState()
    var newest by remember { mutableStateOf(false) }
    LaunchedEffect(state) { if (state.items.isEmpty()) state.loadMore() }
    val items = if (newest) state.items.sortedBy { agoSeconds(it.published) } else state.items
    Column(Modifier.fillMaxSize()) {
        PanelHeader("Comments", onClose) {
            IconButton(onClick = { toast(ctx, "Comments are sorted by YouTube") }) { Icon(Icons.Outlined.Info, null, tint = YT.Text, modifier = Modifier.size(26.dp)) }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip("Top", !newest) { newest = false }
            Chip("Newest", newest) { newest = true }
        }
        HorizontalDivider(color = Color(0xFF3F3F3F), modifier = Modifier.padding(top = 8.dp))
        LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(bottom = 12.dp)) {
            items(items.size, key = { items[it].id + it }) { i ->
                if (i >= items.size - 3) LaunchedEffect(state.items.size) { state.loadMore() }
                CommentRow(videoId, items[i])
            }
            item {
                when {
                    state.loading -> Loading()
                    state.error != null -> ErrorView(state.error!!, { scope.launch { state.loadMore() } })
                    state.items.isEmpty() && state.ended -> Text("No comments yet", color = YT.TextSecondary, modifier = Modifier.fillMaxWidth().padding(32.dp))
                }
            }
        }
        HorizontalDivider(color = Color(0xFF3F3F3F))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            val acc by com.dew.ytclone.ui.Session.account.collectAsState()
            Avatar(acc?.avatar, 32.dp, acc?.name ?: "Y")
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(50)).background(CardBg)
                .clickable { toast(ctx, "Posting comments isn't supported yet") }.padding(horizontal = 18.dp),
                contentAlignment = Alignment.CenterStart) {
                Text("Comment…", fontSize = 16.sp, color = YT.TextSecondary)
            }
        }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(36.dp).clip(RoundedCornerShape(10.dp)).background(if (selected) YT.ChipSelected else CardBg)
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (selected) YT.Bg else YT.Text) }
}

/** Comments as a bottom sheet (used by Shorts). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsSheet(videoId: String, state: PagedState<CommentItem>, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = sheet, containerColor = YT.Bg, dragHandle = null,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
    ) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.72f)) {
            CommentsPanel(videoId, state) { scope.launch { sheet.hide(); onDismiss() } }
        }
    }
}

@Composable
private fun CommentRow(videoId: String, c: CommentItem, small: Boolean = false) {
    var expanded by remember { mutableStateOf(false) }
    var showReplies by remember { mutableStateOf(false) }
    var replies by remember { mutableStateOf<List<CommentItem>>(emptyList()) }
    var repliesNext by remember { mutableStateOf<Any?>(null) }
    var repliesLoading by remember { mutableStateOf(false) }
    var repliesError by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun loadReplies() {
        if (repliesLoading) return
        val handle = (if (started) repliesNext else c.repliesPage) ?: return
        repliesLoading = true; repliesError = false
        scope.launch {
            runCatching { Repository.replies(videoId, handle) }
                .onSuccess { p -> replies = replies + p.items; repliesNext = p.next; started = true }
                .onFailure { repliesError = true }
            repliesLoading = false
        }
    }

    Row(Modifier.fillMaxWidth().padding(start = if (small) 0.dp else 14.dp, end = 4.dp, top = 12.dp, bottom = 4.dp)) {
        Avatar(c.authorAvatar, if (small) 24.dp else 32.dp, c.author)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (c.isPinned) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.PushPin, null, tint = YT.TextSecondary, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(4.dp))
                Text("Pinned", fontSize = 12.sp, color = YT.TextSecondary)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    (if (c.author.startsWith("@")) c.author else "@${c.author}") + (if (c.published.isNotBlank()) " • ${c.published}" else ""),
                    fontSize = 13.sp, color = YT.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                Icon(Icons.Rounded.MoreHoriz, null, tint = YT.Text, modifier = Modifier.padding(horizontal = 8.dp).size(20.dp))
            }
            Spacer(Modifier.height(2.dp))
            val long = c.text.length > 180 || c.text.lines().size > 3
            Text(
                buildAnnotatedString {
                    if (!expanded && long) {
                        append(linkify(c.text.take(150).trimEnd() + "… "))
                        withStyle(SpanStyle(color = YT.TextSecondary)) { append("Read more") }
                    } else append(linkify(c.text))
                },
                fontSize = 15.sp, color = YT.Text, lineHeight = 21.sp,
                modifier = Modifier.clickable(enabled = long) { expanded = !expanded }
            )
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.ThumbUp, null, tint = YT.Text, modifier = Modifier.padding(vertical = 8.dp).size(19.dp))
                Text(c.likes.ifBlank { "" }, fontSize = 13.sp, color = YT.TextSecondary, modifier = Modifier.padding(start = 6.dp).widthIn(min = 28.dp))
                Spacer(Modifier.width(14.dp))
                Icon(Icons.Outlined.ThumbDown, null, tint = YT.Text, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(34.dp))
                Icon(Icons.AutoMirrored.Outlined.Comment, null, tint = YT.Text, modifier = Modifier.size(19.dp))
                if (c.isHearted) { Spacer(Modifier.width(24.dp)); Icon(Icons.Filled.Favorite, null, tint = YT.Red, modifier = Modifier.size(17.dp)) }
            }
            if (c.replyCount > 0 && c.repliesPage != null && !small) {
                Text(
                    if (showReplies) "Hide replies" else "${c.replyCount} ${if (c.replyCount == 1) "reply" else "replies"}",
                    fontSize = 14.sp, fontWeight = FontWeight.Medium, color = YT.Blue,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable {
                        showReplies = !showReplies
                        if (showReplies && !started) loadReplies()
                    }.padding(vertical = 6.dp)
                )
                if (showReplies) {
                    replies.forEach { CommentRow(videoId, it, small = true) }
                    if (repliesLoading) Loading(Modifier.fillMaxWidth().padding(12.dp))
                    if (repliesError) Text("Couldn't load replies. Tap to retry", fontSize = 13.sp, color = YT.Blue,
                        modifier = Modifier.clickable { loadReplies() }.padding(vertical = 4.dp))
                    if (started && repliesNext != null && !repliesLoading)
                        Text("Show more replies", fontSize = 14.sp, color = YT.Blue, fontWeight = FontWeight.Medium,
                            modifier = Modifier.clickable { loadReplies() }.padding(vertical = 6.dp))
                }
            }
        }
    }
}


/** Fullscreen bottom bar (real app): like, dislike, comments, save, share, Ask, more | More videos. */
@Composable
fun FullscreenActionBar(d: StreamDetails?, acts: WatchActions, onPanel: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val loggedIn by AuthStore.loggedIn.collectAsState()
    val id = d?.id ?: return
    val dislikes by PlayerController.dislikes.collectAsState()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Color(0x59000000)).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ActionIcon(if (acts.liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, "Like",
                label = d.likes.takeIf { it > 0 }?.let { Repository.compact(it + if (acts.liked) 1 else 0) }) {
                if (!loggedIn) { toast(ctx, "Sign in to like"); return@ActionIcon }
                val t = !acts.liked; acts.liked = t; if (t) acts.disliked = false
                scope.launch { if (!(if (t) Repository.like(id) else Repository.removeLike(id))) acts.liked = !t }
            }
            ActionIcon(if (acts.disliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown, "Dislike",
            label = dislikes?.takeIf { it > 0 }?.let { Repository.compact(it + if (acts.disliked) 1 else 0) }) {
                if (!loggedIn) { toast(ctx, "Sign in to dislike"); return@ActionIcon }
                val t = !acts.disliked; acts.disliked = t; if (t) acts.liked = false
                scope.launch { if (!(if (t) Repository.dislike(id) else Repository.removeLike(id))) acts.disliked = !t }
            }
            ActionIcon(Icons.AutoMirrored.Outlined.Comment, "Comments") { onPanel("comments") }
            ActionIcon(Icons.Outlined.BookmarkBorder, "Save") {
                if (!loggedIn) { toast(ctx, "Sign in to save"); return@ActionIcon }
                scope.launch { toast(ctx, if (Repository.addToWatchLater(id)) "Saved to Watch later" else "Couldn't save") }
            }
            ActionIcon(ShareIcon, "Share") { shareUrl(ctx, "https://www.youtube.com/watch?v=$id") }
            ActionIcon(Icons.Outlined.AutoAwesome, "Ask") { onPanel("ask") }
            ActionIcon(Icons.Rounded.MoreHoriz, "More") { onPanel("desc") }
        }
        Spacer(Modifier.weight(1f))
        val next = d.related.firstNotNullOfOrNull { (it as? com.dew.ytclone.data.model.FeedItem.Video)?.video?.takeIf { v -> !v.isShort } }
        if (next != null) Row(
            Modifier.clip(RoundedCornerShape(50)).background(Color(0x59000000)).clickable { Watch.open(next) }
                .padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("More videos", fontSize = 17.sp, color = Color.White)
            Spacer(Modifier.width(12.dp))
            coil3.compose.AsyncImage(next.thumbnail, null, Modifier.size(width = 72.dp, height = 42.dp).clip(RoundedCornerShape(10.dp)),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        }
    }
}
