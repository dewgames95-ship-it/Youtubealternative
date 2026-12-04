package com.dew.ytclone.ui.screens

import androidx.compose.foundation.border
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.AudioAttributes
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.data.model.CommentItem
import com.dew.ytclone.data.model.FeedItem
import com.dew.ytclone.data.model.StreamDetails
import com.dew.ytclone.data.model.VideoItem
import com.dew.ytclone.player.CommentsSheet
import com.dew.ytclone.player.PlayerController
import com.dew.ytclone.player.PlayerUiState
import com.dew.ytclone.player.Watch
import com.dew.ytclone.player.shareUrl
import com.dew.ytclone.player.toast
import com.dew.ytclone.ui.LocalNavigator
import com.dew.ytclone.ui.components.Avatar
import com.dew.ytclone.ui.components.ErrorView
import com.dew.ytclone.player.WebFallbackPlayer
import com.dew.ytclone.ui.components.Loading
import com.dew.ytclone.ui.components.PagedState
import com.dew.ytclone.ui.theme.YT
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ShortsScreen(startId: String?) {
    val items = remember { mutableStateListOf<VideoItem>() }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var next by remember { mutableStateOf<Any?>(null) }
    var ended by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val detailsCache = remember { mutableStateMapOf<String, StreamDetails>() }

    // Shorts take over playback: pause the main player and hide the mini player
    DisposableEffect(Unit) {
        PlayerUiState.shortsActive.value = true
        onDispose { PlayerUiState.shortsActive.value = false }
    }
    LaunchedEffect(Unit) {
        PlayerController.pause()
        Watch.minimize()
    }

    suspend fun loadMore() {
        if (ended) return
        loading = true; error = null
        var tries = 0
        var added = 0
        while (added == 0 && !ended && tries < 4) {
            tries++
            val r = runCatching { Repository.search("#shorts", if (started) next else null) }
            val p = r.getOrNull()
            if (p == null) { error = r.exceptionOrNull()?.message ?: "Couldn't load Shorts"; break }
            started = true; next = p.next; if (p.next == null) ended = true
            val found = p.items.flatMap {
                when (it) {
                    is FeedItem.Video -> listOf(it.video)
                    is FeedItem.ShortsShelf -> it.shorts
                    else -> emptyList()
                }
            }.filter { it.isShort }
            for (s in found) if (items.none { x -> x.id == s.id }) { items.add(s); added++ }
        }
        loading = false
    }

    LaunchedEffect(startId) {
        if (startId != null && items.none { it.id == startId }) {
            items.add(0, VideoItem(id = startId, title = "", isShort = true))
        }
        loadMore()
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (items.isEmpty()) {
            when {
                error != null -> ErrorView(error ?: "", { scope.launch { loadMore() } }, Modifier.align(Alignment.Center))
                else -> Loading(Modifier.align(Alignment.Center))
            }
        } else {
            val pager = rememberPagerState { items.size }
            LaunchedEffect(pager.currentPage, items.size) {
                if (pager.currentPage >= items.size - 3 && !loading) loadMore()
                // prefetch details of the next short
                items.getOrNull(pager.currentPage + 1)?.let { n ->
                    if (n.id !in detailsCache) runCatching { Repository.stream(n.id) }.onSuccess { detailsCache[n.id] = it }
                }
            }
            VerticalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 0) { page ->
                ShortPage(items[page], page == pager.currentPage, detailsCache)
            }
            if (loading) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)) {
                LinearProgressIndicator(color = YT.Red, trackColor = Color.Transparent, modifier = Modifier.fillMaxWidth().height(2.dp))
            }
        }
        // top bar icons
        val nav = LocalNavigator.current
        Row(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(end = 4.dp)) {
            IconButton(onClick = { nav.search() }) { Icon(Icons.Outlined.Search, "Search", tint = Color.White) }
            IconButton(onClick = { }) { Icon(Icons.Outlined.MoreVert, "More", tint = Color.White) }
        }
    }
}

@Composable
private fun ShortPage(video: VideoItem, isCurrent: Boolean, cache: MutableMap<String, StreamDetails>) {
    val ctx = LocalContext.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val loggedIn by AuthStore.loggedIn.collectAsState()
    var details by remember(video.id) { mutableStateOf(cache[video.id]) }
    var error by remember(video.id) { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var paused by remember(video.id) { mutableStateOf(false) }
    var firstFrame by remember(video.id) { mutableStateOf(false) }
    var liked by remember(video.id) { mutableStateOf(false) }
    var disliked by remember(video.id) { mutableStateOf(false) }
    var subscribed by remember(video.id) { mutableStateOf(false) }
    var showComments by remember { mutableStateOf(false) }
    var progress by remember(video.id) { mutableFloatStateOf(0f) }
    var resize by remember(video.id) { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_ZOOM) }

    LaunchedEffect(isCurrent, video.id, retry) {
        if (isCurrent && details == null) {
            error = null
            runCatching { Repository.stream(video.id) }
                .onSuccess { details = it; cache[video.id] = it }
                .onFailure { error = it.message ?: "Couldn't load this Short" }
        }
    }
    LaunchedEffect(isCurrent, video.id, loggedIn) {
        if (isCurrent && loggedIn) {
            val (l, s) = Repository.watchState(video.id)
            liked = l; subscribed = s
        }
    }

    val d = details
    val title = d?.title?.ifBlank { null } ?: video.title
    val channel = d?.channelName?.ifBlank { null } ?: video.channelName
    val avatar = d?.channelAvatar ?: video.channelAvatar
    val channelId = d?.channelId ?: video.channelId

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AsyncImage(
            video.thumbnail.takeIf { it.isNotBlank() } ?: d?.thumbnail, null, Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit
        )

        var exo by remember { mutableStateOf<ExoPlayer?>(null) }
        if (isCurrent && d != null && error == null) {
            DisposableEffect(video.id) {
                val p = ExoPlayer.Builder(ctx)
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
                    .build()
                p.repeatMode = Player.REPEAT_MODE_ONE
                p.addListener(object : Player.Listener {
                    override fun onRenderedFirstFrame() { firstFrame = true }
                    override fun onVideoSizeChanged(size: VideoSize) {
                        if (size.width > 0 && size.height > 0) {
                            val ratio = size.width.toFloat() / size.height
                            resize = if (ratio < 0.8f) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    }
                    override fun onPlayerError(e: androidx.media3.common.PlaybackException) { error = e.message ?: "Playback error" }
                })
                val b = runCatching { PlayerController.buildSource(d, 720, 0) }.getOrNull()
                if (b != null) {
                    p.setMediaSource(b.source)
                    p.prepare()
                    p.playWhenReady = true
                } else error = "No playable stream found"
                exo = p
                onDispose { exo = null; p.release() }
            }
            val lifecycle = LocalLifecycleOwner.current.lifecycle
            DisposableEffect(lifecycle, exo) {
                val obs = LifecycleEventObserver { _, e ->
                    val p = exo ?: return@LifecycleEventObserver
                    if (e == Lifecycle.Event.ON_PAUSE && !PlayerUiState.inPip.value) p.pause()
                    if (e == Lifecycle.Event.ON_RESUME && !paused) p.play()
                }
                lifecycle.addObserver(obs)
                onDispose { lifecycle.removeObserver(obs) }
            }
            val p = exo
            LaunchedEffect(p) {
                while (p != null) {
                    val dur = p.duration
                    if (dur != C.TIME_UNSET && dur > 0) progress = (p.currentPosition.toFloat() / dur).coerceIn(0f, 1f)
                    delay(100)
                }
            }
            LaunchedEffect(paused, p) { p?.playWhenReady = !paused }
            if (p != null) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { c ->
                        PlayerView(c).apply {
                            useController = false
                            setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                            setKeepContentOnPlayerReset(true)
                            player = p
                        }
                    },
                    update = { it.resizeMode = resize; if (it.player !== p) it.player = p },
                    onRelease = { it.player = null },
                )
            }
        }

        // tap to pause / resume (native playback only)
        if (error == null) Box(
            Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { paused = !paused },
            contentAlignment = Alignment.Center
        ) {
            if (paused) Box(Modifier.size(64.dp).clip(CircleShape).background(Color(0x66000000)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, "Play", tint = Color.White, modifier = Modifier.size(44.dp))
            }
        }

        if (isCurrent && d == null && error == null) Loading(Modifier.align(Alignment.Center))
        // native playback failed -> real YouTube page, video only
        if (isCurrent && error != null) WebFallbackPlayer(video.id, isShort = true, modifier = Modifier.fillMaxSize())

        // bottom scrim
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(220.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xAA000000))))
        )

        // bottom-left info
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth(0.78f).padding(start = 12.dp, bottom = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(avatar, 40.dp, channel, Modifier.clickable(enabled = channelId != null) { channelId?.let { nav.channel(it) } })
                Spacer(Modifier.width(8.dp))
                Text(
                    if (channel.startsWith("@")) channel else "@" + channel.replace(" ", ""), color = Color.White, fontSize = 16.sp,
                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if (subscribed) "Subscribed" else "Subscribe", fontSize = 15.sp, fontWeight = FontWeight.Medium,
                    color = if (subscribed) Color.White else YT.SubscribeText,
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(if (subscribed) Color(0x55FFFFFF) else Color.White)
                        .clickable(enabled = channelId != null) {
                            if (!loggedIn) { nav.login(); return@clickable }
                            val id = channelId ?: return@clickable
                            val t = !subscribed; subscribed = t
                            scope.launch {
                                val ok = if (t) Repository.subscribe(id) else Repository.unsubscribe(id)
                                if (!ok) { subscribed = !t; toast(ctx, "Something went wrong") }
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            if (title.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(title, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = 21.sp)
            }
        }

        // right action column
        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ShortAction(
                if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                (d?.likes?.takeIf { it >= 0 }?.let { Repository.compact(it + if (liked) 1 else 0) } ?: "Like")
            ) {
                if (!loggedIn) { nav.login(); return@ShortAction }
                val t = !liked; liked = t; if (t) disliked = false
                scope.launch {
                    val ok = if (t) Repository.like(video.id) else Repository.removeLike(video.id)
                    if (!ok) { liked = !t; toast(ctx, "Something went wrong") }
                }
            }
            ShortAction(Icons.AutoMirrored.Outlined.Comment, d?.commentsCount?.takeIf { it >= 0 }?.let { Repository.compact(it) } ?: "Comments") {
                showComments = true
            }
            ShortAction(Icons.Outlined.BookmarkBorder, "Save") {
                if (!loggedIn) { nav.login(); return@ShortAction }
                scope.launch { toast(ctx, if (Repository.addToWatchLater(video.id)) "Saved to Watch later" else "Couldn't save") }
            }
            ShortAction(Icons.AutoMirrored.Outlined.Reply, "Share", flip = true) { shareUrl(ctx, "https://www.youtube.com/shorts/${video.id}") }
            ShortAction(Icons.Outlined.Autorenew, "Remix") { toast(ctx, "Coming soon") }
            SpinningAvatar(avatar, channel, spinning = isCurrent && !paused)
        }

        // thin progress bar at the very bottom
        if (isCurrent) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp).background(Color(0x44FFFFFF))) {
            Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Color.White))
        }
    }

    if (showComments) {
        val state = remember(video.id) { PagedState<CommentItem> { n -> Repository.comments(video.id, n) } }
        CommentsSheet(video.id, state) { showComments = false }
    }
}

@Composable
private fun ShortAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, flip: Boolean = false, onClick: () -> Unit) {
    // tap pop + haptic like the real Shorts buttons
    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
    val sc = rememberCoroutineScope()
    val hv = androidx.compose.ui.platform.LocalView.current
    Column(
        Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
            com.dew.ytclone.ui.components.Haptics.click(hv)
            sc.launch { pop.snapTo(0.75f); pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.4f, stiffness = 600f)) }
            onClick()
        },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(48.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }, contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = Color.White, modifier = Modifier.size(34.dp).graphicsLayer { if (flip) scaleX = -1f })
        }
        Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1,
            style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0x99000000), blurRadius = 6f)))
    }
}

@Composable
private fun SpinningAvatar(url: String?, name: String, spinning: Boolean) {
    val t = rememberInfiniteTransition(label = "spin")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Restart), label = "a")
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).border(2.dp, Color.White, RoundedCornerShape(10.dp))
            .background(Color(0xFF333333)),
        contentAlignment = Alignment.Center
    ) {
        if (url.isNullOrEmpty()) Text(name.take(1).uppercase(), color = Color.White)
        else AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}
