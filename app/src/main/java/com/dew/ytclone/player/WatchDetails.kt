package com.dew.ytclone.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.data.model.CommentItem
import com.dew.ytclone.data.model.StreamDetails
import com.dew.ytclone.data.model.VideoItem
import com.dew.ytclone.ui.LocalNavigator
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
    var loaded by mutableStateOf(false)
}

/** Title + "views date ...more" block. */
@Composable
fun TitleBlock(video: VideoItem, d: StreamDetails?, onMore: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onMore).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(
            d?.title?.ifBlank { null } ?: video.title,
            fontSize = 18.sp, fontWeight = FontWeight.Bold, color = YT.Text, lineHeight = 24.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        val views = d?.views?.takeIf { it >= 0 }?.let { "${Repository.compact(it)} views" } ?: video.views
        val date = d?.uploadDate ?: video.published
        Row {
            Text(
                listOfNotNull(views, date).joinToString("  "),
                fontSize = 12.sp, color = YT.TextSecondary, fontWeight = FontWeight.Medium,
            )
            Text("  ...more", fontSize = 12.sp, color = YT.Text, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun ChannelBar(video: VideoItem, d: StreamDetails?, acts: WatchActions) {
    val nav = LocalNavigator.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val loggedIn by AuthStore.loggedIn.collectAsState()
    val channelId = d?.channelId ?: video.channelId
    val name = d?.channelName?.ifBlank { null } ?: video.channelName
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clickable(enabled = channelId != null) { channelId?.let { nav.channel(it) } },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Avatar(d?.channelAvatar ?: video.channelAvatar, 36.dp, name)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f, fill = false)) {
                Text(name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = YT.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                d?.subscribers?.let { Text(it, fontSize = 12.sp, color = YT.TextSecondary, maxLines = 1) }
            }
        }
        Spacer(Modifier.width(8.dp))
        val subscribed = acts.subscribed
        Row(
            Modifier.height(36.dp).clip(RoundedCornerShape(50))
                .background(if (subscribed) YT.Chip else YT.SubscribeBg)
                .clickable(enabled = channelId != null) {
                    if (!loggedIn) { Watch.minimize(); nav.login(); return@clickable }
                    val id = channelId ?: return@clickable
                    val target = !acts.subscribed
                    acts.subscribed = target
                    scope.launch {
                        val ok = if (target) Repository.subscribe(id) else Repository.unsubscribe(id)
                        if (!ok) { acts.subscribed = !target; toast(ctx, "Something went wrong") }
                    }
                }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (subscribed) {
                Icon(Icons.Outlined.NotificationsNone, null, tint = YT.Text, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                if (subscribed) "Subscribed" else "Subscribe", fontSize = 14.sp, fontWeight = FontWeight.Medium,
                color = if (subscribed) YT.Text else YT.SubscribeText
            )
        }
    }
}

@Composable
private fun Pill(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.height(36.dp).clip(RoundedCornerShape(50)).background(YT.Chip)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically, content = content
    )
}

@Composable
private fun ActionPill(icon: ImageVector, label: String, onClick: () -> Unit) {
    Pill(onClick = onClick) {
        Spacer(Modifier.width(12.dp))
        Icon(icon, null, tint = YT.Text, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = YT.Text)
        Spacer(Modifier.width(14.dp))
    }
}

/** Like|Dislike, Share, Download, Save, Report pills. */
@Composable
fun ActionRow(video: VideoItem, d: StreamDetails?, acts: WatchActions) {
    val nav = LocalNavigator.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val loggedIn by AuthStore.loggedIn.collectAsState()
    val id = d?.id ?: video.id

    fun requireLogin(): Boolean {
        if (loggedIn) return true
        toast(ctx, "Sign in to continue"); Watch.minimize(); nav.login(); return false
    }

    val baseLikes = d?.likes?.takeIf { it >= 0 }
    val likeLabel = baseLikes?.let { Repository.compact(it + if (acts.liked) 1 else 0) } ?: "Like"

    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Pill {
                Row(
                    Modifier.fillMaxHeight().clickable {
                        if (!requireLogin()) return@clickable
                        val target = !acts.liked
                        acts.liked = target; if (target) acts.disliked = false
                        scope.launch {
                            val ok = if (target) Repository.like(id) else Repository.removeLike(id)
                            if (!ok) { acts.liked = !target; toast(ctx, "Something went wrong") }
                        }
                    }.padding(start = 12.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(if (acts.liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, null, tint = YT.Text, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(likeLabel, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = YT.Text)
                }
                Box(Modifier.width(1.dp).height(24.dp).background(YT.Divider))
                Box(
                    Modifier.fillMaxHeight().clickable {
                        if (!requireLogin()) return@clickable
                        val target = !acts.disliked
                        acts.disliked = target; if (target) acts.liked = false
                        scope.launch {
                            val ok = if (target) Repository.dislike(id) else Repository.removeLike(id)
                            if (!ok) { acts.disliked = !target; toast(ctx, "Something went wrong") }
                        }
                    }.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (acts.disliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown, null, tint = YT.Text, modifier = Modifier.size(20.dp))
                }
            }
        }
        item { ActionPill(Icons.Outlined.Share, "Share") { shareUrl(ctx, "https://www.youtube.com/watch?v=$id") } }
        item { ActionPill(Icons.Outlined.Download, "Download") { toast(ctx, "Coming soon") } }
        item {
            ActionPill(Icons.AutoMirrored.Outlined.PlaylistAdd, "Save") {
                if (!requireLogin()) return@ActionPill
                scope.launch {
                    val ok = Repository.addToWatchLater(id)
                    toast(ctx, if (ok) "Saved to Watch later" else "Couldn't save")
                }
            }
        }
        item { ActionPill(Icons.Outlined.Flag, "Report") { toast(ctx, "Coming soon") } }
    }
}

/** Rounded "Comments" card showing the first comment. */
@Composable
fun CommentsCard(d: StreamDetails?, comments: PagedState<CommentItem>, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(12.dp)).background(YT.Chip).clickable(onClick = onClick).padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Comments", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = YT.Text)
            val count = d?.commentsCount ?: -1
            if (count >= 0) Text("  " + Repository.compact(count), fontSize = 12.sp, color = YT.TextSecondary)
        }
        Spacer(Modifier.height(8.dp))
        val first = comments.items.firstOrNull()
        when {
            first != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(first.authorAvatar, 24.dp, first.author)
                Spacer(Modifier.width(10.dp))
                Text(first.text, fontSize = 13.sp, color = YT.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            comments.loading -> Text("Loading comments...", fontSize = 13.sp, color = YT.TextSecondary)
            comments.error != null -> Text("Comments unavailable", fontSize = 13.sp, color = YT.TextSecondary)
            else -> Text("Add a comment...", fontSize = 13.sp, color = YT.TextSecondary)
        }
    }
}

/** Description bottom sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DescriptionSheet(video: VideoItem, d: StreamDetails?, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = YT.Surface) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding()) {
            Text("Description", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = YT.Text)
            Spacer(Modifier.height(12.dp))
            Text(d?.title ?: video.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = YT.Text)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Stat(d?.likes?.takeIf { it >= 0 }?.let { Repository.compact(it) } ?: "-", "Likes")
                Stat(d?.views?.takeIf { it >= 0 }?.let { Repository.compact(it) } ?: (video.views?.substringBefore(" ") ?: "-"), "Views")
                Stat(d?.uploadDate ?: video.published ?: "-", "Date")
            }
            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = YT.Divider)
            Spacer(Modifier.height(12.dp))
            Text(d?.description?.ifBlank { null } ?: "No description", fontSize = 14.sp, color = YT.Text, lineHeight = 20.sp)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = YT.Text)
        Text(label, fontSize = 12.sp, color = YT.TextSecondary)
    }
}

/** Comments bottom sheet (also used by Shorts). [state] is owned by the caller so loaded pages are reused. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsSheet(videoId: String, state: PagedState<CommentItem>, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    LaunchedEffect(state) { if (state.items.isEmpty()) state.loadMore() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = YT.Surface, dragHandle = { BottomSheetDefaults.DragHandle() }) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f)) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Comments", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = YT.Text, modifier = Modifier.weight(1f))
                IconButton(onClick = { scope.launch { sheet.hide(); onDismiss() } }) { Icon(Icons.Outlined.Close, null, tint = YT.Text) }
            }
            HorizontalDivider(color = YT.Divider)
            LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
                items(state.items.size, key = { state.items[it].id + it }) { i ->
                    if (i >= state.items.size - 3) LaunchedEffect(state.items.size) { state.loadMore() }
                    CommentRow(videoId, state.items[i])
                }
                item {
                    when {
                        state.loading -> Loading()
                        state.error != null -> ErrorView(state.error!!, { scope.launch { state.loadMore() } })
                        state.items.isEmpty() && state.ended -> Text("No comments yet", color = YT.TextSecondary, modifier = Modifier.fillMaxWidth().padding(32.dp))
                    }
                }
            }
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

    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Avatar(c.authorAvatar, if (small) 24.dp else 36.dp, c.author)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (c.isPinned) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.PushPin, null, tint = YT.TextSecondary, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Pinned", fontSize = 11.sp, color = YT.TextSecondary)
                }
            }
            Text(
                buildString {
                    append(if (c.author.startsWith("@")) c.author else "@${c.author}")
                    if (c.published.isNotBlank()) append("  ·  ${c.published}")
                },
                fontSize = 12.sp, color = YT.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                c.text, fontSize = 14.sp, color = YT.Text, lineHeight = 19.sp,
                maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { expanded = !expanded }
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.ThumbUp, null, tint = YT.Text, modifier = Modifier.size(16.dp))
                if (c.likes.isNotBlank()) { Spacer(Modifier.width(6.dp)); Text(c.likes, fontSize = 12.sp, color = YT.TextSecondary) }
                Spacer(Modifier.width(20.dp))
                Icon(Icons.Outlined.ThumbDown, null, tint = YT.Text, modifier = Modifier.size(16.dp))
                if (c.isHearted) { Spacer(Modifier.width(20.dp)); Icon(Icons.Filled.Favorite, null, tint = YT.Red, modifier = Modifier.size(16.dp)) }
            }
            if (c.replyCount > 0 && c.repliesPage != null && !small) {
                Spacer(Modifier.height(6.dp))
                Text(
                    if (showReplies) "Hide replies" else "${c.replyCount} ${if (c.replyCount == 1) "reply" else "replies"}",
                    fontSize = 13.sp, fontWeight = FontWeight.Medium, color = YT.Blue,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable {
                        showReplies = !showReplies
                        if (showReplies && !started) loadReplies()
                    }.padding(vertical = 4.dp)
                )
                if (showReplies) {
                    replies.forEach { CommentRowSmall(videoId, it) }
                    if (repliesLoading) Loading(Modifier.fillMaxWidth().padding(12.dp))
                    if (repliesError) Text("Couldn't load replies. Tap to retry", fontSize = 12.sp, color = YT.Blue,
                        modifier = Modifier.clickable { loadReplies() }.padding(vertical = 4.dp))
                    if (started && repliesNext != null && !repliesLoading)
                        Text("Show more replies", fontSize = 13.sp, color = YT.Blue, fontWeight = FontWeight.Medium,
                            modifier = Modifier.clickable { loadReplies() }.padding(vertical = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun CommentRowSmall(videoId: String, c: CommentItem) {
    Box(Modifier.offset(x = (-6).dp)) { CommentRow(videoId, c, small = true) }
}
