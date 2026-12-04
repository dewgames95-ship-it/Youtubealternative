package com.dew.ytclone.ui.screens

import androidx.compose.foundation.border
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.filled.OpenInFull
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
                for (k in 1..2) items.getOrNull(pager.currentPage + k)?.let { n ->
                    if (n.id !in detailsCache) runCatching { Repository.stream(n.id) }.onSuccess { detailsCache[n.id] = it }
                }
            }
            VerticalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1,
                flingBehavior = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(pager, snapPositionalThreshold = 0.35f)) { page ->
                ShortPage(items[page], page == pager.currentPage, detailsCache)
            }
            if (loading) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)) {
                LinearProgressIndicator(color = YT.Red, trackColor = Color.Transparent, modifier = Modifier.fillMaxWidth().height(2.dp))
            }
        }
        // top bar icons
        val nav = LocalNavigator.current
        if (startId != null) IconButton(onClick = { nav.back() }, modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(start = 4.dp)) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = Color.White)
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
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
    var showAsk by remember { mutableStateOf(false) }
    var step by remember(video.id) { mutableIntStateOf(0) }
    var saved by remember(video.id) { mutableStateOf(false) }
    var dislikes by remember(video.id) { mutableStateOf<Long?>(null) }
    var hold2x by remember(video.id) { mutableStateOf(false) }   // finger held -> 2x
    var lock2x by remember(video.id) { mutableStateOf(false) }   // pulled down -> stays 2x
    val view = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(isCurrent, video.id) { if (isCurrent && dislikes == null) dislikes = com.dew.ytclone.player.Dislikes.count(video.id) }
    var progress by remember(video.id) { mutableFloatStateOf(0f) }
    var posMs by remember(video.id) { mutableLongStateOf(0L) }
    var durMs by remember(video.id) { mutableLongStateOf(0L) }
    var seeking by remember(video.id) { mutableStateOf(false) }
    var clear by remember(video.id) { mutableStateOf(false) }      // "Clear screen"
    var menu by remember { mutableStateOf(false) }
    var showDesc by remember { mutableStateOf(false) }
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
                    override fun onPlayerError(e: androidx.media3.common.PlaybackException) {
                        // try the next stream type before the web fallback
                        val nb = if (step < 2) runCatching { PlayerController.buildSource(d, 720, step + 1, dash = false) }.getOrNull() else null
                        if (nb != null) { step = nb.step.coerceAtLeast(step + 1); p.setMediaSource(nb.source); p.prepare(); p.playWhenReady = !paused }
                        else error = e.message ?: "Playback error"
                    }
                })
                // chunked DASH (fast start, no throttling), single quality - Shorts are short
                val b = runCatching { PlayerController.buildSource(d, 720, 0, dash = true, adaptive = false) }.getOrNull()
                if (b != null) {
                    p.setMediaSource(b.source)
                    // never restart from 0 if the page is rebuilt
                    lastPos[video.id]?.takeIf { it > 0 }?.let { p.seekTo(it) }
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
                    if (dur != C.TIME_UNSET && dur > 0) {
                        if (!seeking) progress = (p.currentPosition.toFloat() / dur).coerceIn(0f, 1f)
                        durMs = dur; posMs = p.currentPosition; lastPos[video.id] = p.currentPosition
                    }
                    delay(100)
                }
            }
            LaunchedEffect(paused, p) { p?.playWhenReady = !paused }
            LaunchedEffect(hold2x, lock2x, p) { p?.setPlaybackSpeed(if (hold2x || lock2x) 2f else 1f) }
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

        // tap = pause/resume; hold on the left/right edge = 2x (one haptic), + pull down = lock 2x
        if (error == null) Box(
            Modifier.fillMaxSize().pointerInput(video.id) {
                val pull = 70.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // true = finger lifted (tap), false = moved / taken by the pager (swipe), null = still held
                    val res = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        val up = waitForUpOrCancellation()
                        up != null
                    }
                    if (res == true) { if (lock2x) lock2x = false else paused = !paused; return@awaitEachGesture }
                    if (res == false || lock2x) return@awaitEachGesture
                    val edge = down.position.x < size.width * 0.28f || down.position.x > size.width * 0.72f
                    if (!edge) return@awaitEachGesture
                    hold2x = true
                    com.dew.ytclone.ui.components.Haptics.long(view)
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        ch.consume()
                        if (!lock2x && ch.position.y - down.position.y > pull) { lock2x = true; com.dew.ytclone.ui.components.Haptics.confirm(view) }
                        if (!ch.pressed) break
                    }
                    hold2x = false
                }
            },
            contentAlignment = Alignment.Center
        ) {
            if (paused) Box(Modifier.size(64.dp).clip(CircleShape).background(Color(0x66000000)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, "Play", tint = Color.White, modifier = Modifier.size(44.dp))
            }
        }

        if (isCurrent && d == null && error == null) Loading(Modifier.align(Alignment.Center))
        // native playback failed -> real YouTube page, video only
        if (isCurrent && error != null) WebFallbackPlayer(video.id, isShort = true, modifier = Modifier.fillMaxSize())

        // 2x indicators like the real app
        if (hold2x || lock2x) Row(
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 14.dp)
                .clip(RoundedCornerShape(50)).background(Color(0x99000000)).padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("2x", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Filled.FastForward, null, tint = Color.White, modifier = Modifier.size(20.dp))
            if (lock2x) { Spacer(Modifier.width(6.dp)); Icon(Icons.Filled.Lock, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
        }
        if (hold2x && !lock2x) Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 150.dp)
                .clip(RoundedCornerShape(50)).background(Color(0x99000000)).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.ArrowDownward, null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Pull down to lock 2x speed", color = Color.White, fontSize = 14.sp)
        }

        if (!clear) {
        // bottom scrim
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(220.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xAA000000))))
        )

        // bottom-left info
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth(0.80f).padding(start = 12.dp, bottom = 26.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(avatar, 32.dp, channel, Modifier.clickable(enabled = channelId != null) { channelId?.let { nav.channel(it) } })
                Spacer(Modifier.width(8.dp))
                Text(
                    if (channel.startsWith("@")) channel else "@" + channel.replace(" ", ""), color = Color.White, fontSize = 14.sp,
                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if (subscribed) "Subscribed" else "Subscribe", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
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
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            if (title.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(title, color = Color.White, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 20.sp)
            }
            val rel = d?.related?.firstNotNullOfOrNull { (it as? FeedItem.Video)?.video?.takeIf { r -> !r.isShort } }
            if (rel != null) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0x55000000))
                        .clickable { nav.video(rel) }.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(rel.title, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                }
            }
        }

        // right action column
        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ShortAction(
                if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                (d?.likes?.takeIf { it >= 0 }?.let { Repository.compact(it + if (liked) 1 else 0) } ?: "Like"),
                tint = if (liked) Color(0xFFFF2D55) else Color.White,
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
            ShortAction(if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, if (saved) "Saved" else "Save") {
                if (!loggedIn) { nav.login(); return@ShortAction }
                val t = !saved; saved = t
                scope.launch {
                    val ok = if (t) Repository.addToWatchLater(video.id) else Repository.removeFromWatchLater(video.id)
                    if (!ok) saved = !t
                    toast(ctx, if (!ok) "Couldn't update" else if (t) "Saved to Watch later" else "Removed from Watch later")
                }
            }
            ShortAction(Icons.AutoMirrored.Outlined.Reply, "Share", flip = true) { shareUrl(ctx, "https://www.youtube.com/shorts/${video.id}") }
            Box(Modifier.padding(top = 6.dp).clickable(enabled = channelId != null) { channelId?.let { nav.channel(it) } }) {
                SpinningAvatar(avatar, channel, spinning = isCurrent && !paused)
            }
        }

        }
        // English captions (when turned on)
        var capOn by remember { mutableStateOf(com.dew.ytclone.data.Prefs.captionsOn) }
        LaunchedEffect(menu) { capOn = com.dew.ytclone.data.Prefs.captionsOn }
        var cues by remember(video.id) { mutableStateOf<List<com.dew.ytclone.player.Captions.Cue>>(emptyList()) }
        LaunchedEffect(isCurrent, capOn) {
            if (isCurrent && capOn && cues.isEmpty()) runCatching {
                val t = com.dew.ytclone.player.Captions.tracks(video.id)
                t.firstOrNull { it.languageTag.startsWith("en") }?.let { cues = com.dew.ytclone.player.Captions.load(it) }
            }
        }
        if (capOn) com.dew.ytclone.player.Captions.at(cues, posMs)?.let { c ->
            Text(c, color = Color.White, fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(top = 260.dp, start = 40.dp, end = 70.dp)
                    .background(Color(0xBF080808)).padding(horizontal = 6.dp, vertical = 2.dp))
        }

        // seek bar: drag to scrub, time shown while dragging / paused
        if (isCurrent && durMs > 0) Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
            if (seeking || paused) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                Text(fmt((progress * durMs).toLong()), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                Text(fmt(durMs), color = Color(0xCCFFFFFF), fontSize = 12.sp)
            }
            Box(
                Modifier.fillMaxWidth().height(30.dp)
                    .pointerInput(durMs) {
                        detectTapGestures { o -> exo?.seekTo(((o.x / size.width).coerceIn(0f, 1f) * durMs).toLong()) }
                    }
                    .pointerInput(durMs) {
                        detectHorizontalDragGestures(
                            onDragStart = { o -> seeking = true; progress = (o.x / size.width).coerceIn(0f, 1f) },
                            onDragEnd = { exo?.seekTo((progress * durMs).toLong()); seeking = false },
                            onDragCancel = { seeking = false },
                        ) { ch, _ -> ch.consume(); progress = (ch.position.x / size.width).coerceIn(0f, 1f) }
                    },
                contentAlignment = Alignment.BottomStart
            ) {
                Box(Modifier.fillMaxWidth().height(if (seeking) 4.dp else 2.dp).background(Color(0x55FFFFFF)))
                Box(Modifier.fillMaxWidth(progress).height(if (seeking) 4.dp else 2.dp).background(if (seeking) YT.Red else Color.White))
                if (seeking || paused) BoxWithConstraints(Modifier.fillMaxWidth()) {
                    Box(Modifier.offset(x = maxWidth * progress - 6.dp, y = 4.dp).size(12.dp).clip(CircleShape).background(YT.Red))
                }
            }
        }

        // top bar: back, Ask, search, ⋯
        if (!clear) Row(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(end = 4.dp)) {
            IconButton(onClick = { showAsk = true }) { Icon(Icons.Outlined.AutoAwesome, "Ask", tint = Color.White) }
            IconButton(onClick = { nav.search() }) { Icon(Icons.Outlined.Search, "Search", tint = Color.White) }
            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More", tint = Color.White) }
        }
        if (clear) Box(Modifier.align(Alignment.BottomEnd).padding(16.dp).size(44.dp).clip(CircleShape).background(Color(0x66000000))
            .clickable { clear = false }, contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.OpenInFull, "Show buttons", tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }

    if (menu) com.dew.ytclone.player.FloatingSheet({ menu = false }) {
        ShortMenuRow(Icons.AutoMirrored.Outlined.Notes, "Description") { menu = false; showDesc = true }
        ShortMenuRow(Icons.Filled.OpenInFull, "Clear screen") { menu = false; clear = true }
        ShortMenuRow(Icons.Outlined.ClosedCaption, "Captions", if (com.dew.ytclone.data.Prefs.captionsOn) "English" else "Off") {
            menu = false; com.dew.ytclone.data.Prefs.captionsOn = !com.dew.ytclone.data.Prefs.captionsOn
            toast(ctx, if (com.dew.ytclone.data.Prefs.captionsOn) "Captions on (English)" else "Captions off")
        }
        ShortMenuRow(Icons.Outlined.Tune, "Quality", "Auto (recommended)") { menu = false; toast(ctx, "Shorts use Auto quality") }
        ShortMenuRow(Icons.Outlined.Block, "Not interested") {
            menu = false; com.dew.ytclone.ui.components.HiddenVideos.hide(video.id); toast(ctx, "We'll show fewer like this")
        }
        ShortMenuRow(Icons.Outlined.RemoveCircleOutline, "Don't recommend this channel") {
            menu = false; channelId?.let { com.dew.ytclone.ui.components.HiddenVideos.hideChannel(it) }; toast(ctx, "Channel won't be recommended")
        }
    }
    if (showDesc) com.dew.ytclone.player.FloatingSheet({ showDesc = false }) {
        Text(title, color = YT.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        Text(listOfNotNull(d?.likes?.takeIf { it >= 0 }?.let { "${Repository.compact(it)} likes" }, d?.views?.takeIf { it >= 0 }?.let { "${Repository.compact(it)} views" }, d?.uploadDate).joinToString("  ·  "),
            color = YT.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp))
        androidx.compose.foundation.text.selection.SelectionContainer {
            Text(d?.description?.ifBlank { null } ?: "No description", color = YT.Text, fontSize = 15.sp, lineHeight = 21.sp,
                modifier = Modifier.padding(20.dp))
        }
    }
    if (showAsk) {
        ModalBottomSheet(onDismissRequest = { showAsk = false }, containerColor = Color(0xFF212121), dragHandle = null,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(0.85f)) { com.dew.ytclone.player.AskPanel(video.id, d) { showAsk = false } }
        }
    }
    if (showComments) {
        val state = remember(video.id) { PagedState<CommentItem> { n -> Repository.comments(video.id, n) } }
        CommentsSheet(video.id, state) { showComments = false }
    }
}

@Composable
private fun ShortMenuRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, value: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = YT.Text, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(20.dp))
        Text(text, color = YT.Text, fontSize = 16.sp, modifier = Modifier.weight(1f))
        if (value != null) Text(value, color = YT.TextSecondary, fontSize = 13.sp)
    }
}

private fun fmt(ms: Long): String { val t = ms / 1000; return "%d:%02d".format(t / 60, t % 60) }

/** Last position per Short, so a rebuilt page continues instead of restarting. */
private val lastPos = HashMap<String, Long>()

@Composable
private fun ShortAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, flip: Boolean = false, tint: Color = Color.White, onClick: () -> Unit) {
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
            Icon(icon, label, tint = tint, modifier = Modifier.size(32.dp).graphicsLayer { if (flip) scaleX = -1f })
        }
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1,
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
