package com.dew.ytclone.player

import androidx.compose.ui.draw.drawBehind

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.data.model.VideoItem
import com.dew.ytclone.ui.components.ErrorView
import com.dew.ytclone.ui.components.FeedItemView
import com.dew.ytclone.ui.components.PagedState
import com.dew.ytclone.ui.theme.YT

/**
 * Overlay on top of the app scaffold: expanded watch page or mini player (same ExoPlayer instance).
 */
@Composable
fun WatchPanel(bottomBarHeight: Dp) {
    val current by Watch.current.collectAsState()
    val expanded by Watch.expanded.collectAsState()
    val inPip by PlayerUiState.inPip.collectAsState()
    val shortsActive by PlayerUiState.shortsActive.collectAsState()

    // load / stop the player whenever the video changes
    LaunchedEffect(current?.id) {
        val v = current
        if (v != null) PlayerController.load(v)
        else if (PlayerController.currentId.value != null) PlayerController.stop()
    }

    val v = current ?: return

    if (inPip) {
        Box(Modifier.fillMaxSize().background(Color.Black)) { VideoSurface(Modifier.fillMaxSize()) }
        return
    }

    val origin by Watch.origin.collectAsState()
    ExpandedPage(v, expanded, fromThumb = origin != null)
    if (!expanded && !shortsActive) MiniPlayer(v, bottomBarHeight)
    GrowFromThumbnail(v)
}

/**
 * Shared-element style open: the tapped thumbnail flies from the card into the player slot,
 * while the watch page fades in underneath (like the YouTube app).
 */
@Composable
private fun GrowFromThumbnail(v: VideoItem) {
    val from = Watch.origin.collectAsState().value ?: return
    val prog = remember(from) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(from) {
        prog.animateTo(1f, androidx.compose.animation.core.tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        Watch.origin.value = null
    }
    val density = LocalDensity.current
    val top = WindowInsets.statusBars.getTop(density).toFloat()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val to = androidx.compose.ui.geometry.Rect(0f, top, w, top + w * 9f / 16f)
        val p = prog.value
        val r = androidx.compose.ui.geometry.lerp(from, to, p)
        val alpha = if (p < 0.85f) 1f else (1f - (p - 0.85f) / 0.15f)
        with(density) {
            coil3.compose.AsyncImage(
                v.thumbnail, null,
                Modifier.offset { androidx.compose.ui.unit.IntOffset(r.left.toInt(), r.top.toInt()) }
                    .size(r.width.toDp(), r.height.toDp())
                    .graphicsLayer { this.alpha = alpha }
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape((12f * (1 - p)).dp))
                    .background(Color.Black),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
        }
    }
}

private fun setFullscreenWindow(ctx: android.content.Context, on: Boolean) {
    val act = ctx.findActivity() ?: return
    val ctrl = WindowCompat.getInsetsController(act.window, act.window.decorView)
    if (on) {
        act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctrl.hide(WindowInsetsCompat.Type.systemBars())
    } else {
        ctrl.show(WindowInsetsCompat.Type.systemBars())
        resetBrightness(ctx)
        act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        act.window.decorView.postDelayed({ act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }, 1200)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpandedPage(video: VideoItem, expanded: Boolean, fromThumb: Boolean = false) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    var fullscreenFlag by remember { mutableStateOf(false) }
    val fullscreen = fullscreenFlag && expanded
    var dragY by remember { mutableFloatStateOf(0f) }
    var showSettings by remember { mutableStateOf(false) }
    // panel under the player: "desc" | "comments" | "ask"
    var panel by remember(video.id) { mutableStateOf<String?>(null) }

    val details by PlayerController.details.collectAsState()
    val loading by PlayerController.loading.collectAsState()
    val error by PlayerController.error.collectAsState()
    val loggedIn by AuthStore.loggedIn.collectAsState()
    val d = details?.takeIf { it.id == video.id }
    // native playback failed for good (after its internal fallbacks): pause ExoPlayer, the web player takes over
    val webFallback = error != null && !loading
    LaunchedEffect(webFallback) { if (webFallback) PlayerController.pause() }

    LaunchedEffect(expanded) { if (expanded) dragY = 0f else fullscreenFlag = false }
    var wasFullscreen by remember { mutableStateOf(false) }
    LaunchedEffect(fullscreen) {
        if (fullscreen || wasFullscreen) setFullscreenWindow(ctx, fullscreen)
        wasFullscreen = fullscreen
    }
    DisposableEffect(Unit) { onDispose { if (wasFullscreen) setFullscreenWindow(ctx, false) } }

    BackHandler(enabled = expanded) { when { fullscreen -> fullscreenFlag = false; panel != null -> panel = null; else -> Watch.minimize() } }

    val acts = remember(video.id) { WatchActions(video.id) }
    LaunchedEffect(video.id, loggedIn) {
        acts.liked = false; acts.subscribed = false
        if (loggedIn) {
            val (l, s) = Repository.watchState(video.id)
            acts.liked = l; acts.subscribed = s
        }
    }
    val comments = remember(video.id) { PagedState { next -> Repository.comments(video.id, next) } }
    LaunchedEffect(d?.id) { if (d != null && comments.items.isEmpty()) comments.loadMore() }

    val landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
    val fillPlayer = fullscreen || (landscape && expanded)

    // ambient mode glow (colour of the thumbnail)
    var ambientTarget by remember(video.id) { mutableStateOf(Color.Transparent) }
    LaunchedEffect(video.id, d?.thumbnail) {
        val url = d?.thumbnail ?: video.thumbnail
        Ambient.color(ctx, url)?.let { ambientTarget = Color(it) }
    }
    val statusTop = WindowInsets.statusBars.getTop(density).toFloat()
    val ambient by androidx.compose.animation.animateColorAsState(ambientTarget, androidx.compose.animation.core.tween(700), label = "ambient")

    AnimatedVisibility(
        visible = expanded,
        enter = if (fromThumb) androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200, delayMillis = 30)) +
            androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(220), initialScale = 0.97f)
        else slideInVertically(androidx.compose.animation.core.tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { it } +
            androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200)),
        exit = slideOutVertically(androidx.compose.animation.core.tween(200, easing = androidx.compose.animation.core.FastOutLinearInEasing)) { it } +
            androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(180)),
    ) {
        Column(
            Modifier.fillMaxSize().background(YT.Bg)
                .graphicsLayer { translationY = dragY.coerceAtLeast(0f) }
                .drawBehind {
                    if (!fillPlayer && ambient.alpha > 0f) {
                        val playerBottom = size.width * 9f / 16f + statusTop
                        drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(
                            0f to ambient.copy(alpha = 0.30f),
                            (playerBottom / size.height) to ambient.copy(alpha = 0.24f),
                            ((playerBottom + 320.dp.toPx()) / size.height).coerceAtMost(1f) to Color.Transparent,
                        ))
                    }
                }
        ) {
            val controls: @Composable () -> Unit = {
                if (webFallback) {
                    Box(Modifier.fillMaxSize()) {
                        WebFallbackPlayer(video.id, isShort = false, modifier = Modifier.fillMaxSize())
                        // keep a way back out of the page
                        IconButton(onClick = { if (fullscreen) fullscreenFlag = false else Watch.minimize() }, modifier = Modifier.align(Alignment.TopStart)) {
                            Icon(if (fillPlayer) Icons.AutoMirrored.Filled.ArrowBack else Icons.Filled.KeyboardArrowDown, "Minimize", tint = Color.White)
                        }
                    }
                } else PlayerControls(
                    fullscreen = fillPlayer,
                    onMinimize = { if (fullscreen) fullscreenFlag = false else Watch.minimize() },
                    onSettings = { showSettings = true },
                    onToggleFullscreen = { fullscreenFlag = !fullscreen },
                    onClose = { PlayerController.stop(); Watch.close() },
                    fullscreenBar = { FullscreenActionBar(d, acts) { p -> fullscreenFlag = false; panel = p } },
                    onDragDown = if (fillPlayer) null else { dy -> dragY += dy },
                    onDragEnd = {
                        if (dragY > with(density) { 120.dp.toPx() }) Watch.minimize() else dragY = 0f
                    },
                )
            }

            if (fillPlayer) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    val zoom by PlayerUiState.zoomScale.collectAsState()
                    VideoSurface(Modifier.fillMaxSize(), scale = zoom)
                    controls()
                }
            } else {
                Box(Modifier.fillMaxWidth().statusBarsPadding()) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
                        VideoSurface(Modifier.fillMaxSize())
                        controls()
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    var relFilter by remember(video.id) { mutableIntStateOf(0) }
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
                        item { TitleBlock(video, d) { panel = "desc" } }
                        item { ChannelActionsRow(video, d, acts) { panel = "ask" } }
                        item { CommentsCard(d, comments) { panel = "comments" } }
                        item { Spacer(Modifier.height(12.dp)) }
                        when {
                            d != null -> {
                                item { com.dew.ytclone.ui.components.ChipRow(listOf("All", "Watched"), relFilter, { relFilter = it }) }
                                val rel = d.related.filter { relFilter == 0 || ((it as? com.dew.ytclone.data.model.FeedItem.Video)?.video?.let { v -> com.dew.ytclone.ui.components.watched(v) } != null) }
                                items(rel.size) { i ->
                                    val fi = rel[i]
                                    val v = (fi as? com.dew.ytclone.data.model.FeedItem.Video)?.video
                                    if (v != null && !v.isShort) com.dew.ytclone.ui.components.FlatVideoCard(v) else FeedItemView(fi)
                                }
                            }
                            error != null && !loading -> item { ErrorView(error ?: "", { PlayerController.retry() }) }
                            else -> item { com.dew.ytclone.ui.components.SkeletonFeed(3) }
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = panel != null,
                        enter = slideInVertically(androidx.compose.animation.core.tween(280)) { it },
                        exit = slideOutVertically(androidx.compose.animation.core.tween(220)) { it },
                    ) {
                        var shown by remember { mutableStateOf(panel) }
                        if (panel != null) shown = panel
                        Box(
                            Modifier.fillMaxSize()
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                                .background(YT.Bg)
                        ) {
                            when (shown) {
                                "desc" -> DescriptionPanel(video, d, acts) { panel = null }
                                "comments" -> CommentsPanel(video.id, comments) { panel = null }
                                "ask" -> AskPanel(video.id, d) { panel = null }
                            }
                        }
                    }
                }
            }
        }
    }

    if (expanded) {
        if (showSettings) PlayerSettingsSheet { showSettings = false }
    }
}

@Composable
private fun MiniPlayer(video: VideoItem, bottomBarHeight: Dp) {
    val details by PlayerController.details.collectAsState()
    val isPlaying by PlayerController.isPlaying.collectAsState()
    val loading by PlayerController.loading.collectAsState()
    val position by PlayerController.position.collectAsState()
    val duration by PlayerController.duration.collectAsState()
    val d = details?.takeIf { it.id == video.id }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = bottomBarHeight + navBottom)
                .fillMaxWidth().height(64.dp).background(YT.Surface)
                .clickable { Watch.expand() }
        ) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(114.dp).fillMaxHeight().background(Color.Black)) {
                    VideoSurface(Modifier.fillMaxSize())
                    if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = YT.Red, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                    }
                    Box(Modifier.fillMaxSize().clickable { Watch.expand() })
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(d?.title?.ifBlank { null } ?: video.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = YT.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(d?.channelName?.ifBlank { null } ?: video.channelName, fontSize = 12.sp, color = YT.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { PlayerController.togglePlay() }) {
                    Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play/Pause", tint = YT.Text, modifier = Modifier.size(28.dp))
                }
                IconButton(onClick = { PlayerController.stop(); Watch.close() }) {
                    Icon(Icons.Filled.Close, "Close", tint = YT.Text, modifier = Modifier.size(24.dp))
                }
            }
            if (duration > 0) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp).background(Color(0x33FFFFFF))) {
                Box(Modifier.fillMaxWidth((position.toFloat() / duration).coerceIn(0f, 1f)).fillMaxHeight().background(YT.Red))
            }
        }
    }
}
