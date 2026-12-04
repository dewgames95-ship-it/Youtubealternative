package com.dew.ytclone.player

import androidx.compose.foundation.border

import coil3.toBitmap

import androidx.compose.ui.graphics.asImageBitmap

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SlowMotionVideo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.dew.ytclone.ui.components.Loading
import com.dew.ytclone.ui.theme.YT
import kotlinx.coroutines.delay

/** The video surface bound to the shared ExoPlayer (no controls). */
@Composable
fun VideoSurface(modifier: Modifier = Modifier, resizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT, scale: Float = 1f) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                setKeepContentOnPlayerReset(true)
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                this.resizeMode = resizeMode
                player = PlayerController.player
            }
        },
        update = {
            it.resizeMode = resizeMode
            // View scale (works with the SurfaceView, unlike a Compose graphicsLayer)
            it.scaleX = scale; it.scaleY = scale
            if (it.player !== PlayerController.player) it.player = PlayerController.player
        },
        onRelease = { it.player = null },
    )
}

@Composable
fun Scrubber(
    position: Long, duration: Long, buffered: Long,
    onScrub: (Long?) -> Unit, onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier, thumb: Boolean = true, chapters: List<Long> = emptyList(),
    storyboard: com.dew.ytclone.data.model.Storyboard? = null,
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val frac = drag ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val bufFrac = if (duration > 0) (buffered.toFloat() / duration).coerceIn(0f, 1f) else 0f
    BoxWithConstraints(
        modifier.height(24.dp)
            .pointerInput(duration) {
                detectTapGestures { o ->
                    if (duration > 0) onSeek((o.x / size.width).coerceIn(0f, 1f).times(duration).toLong())
                }
            }
            .pointerInput(duration) {
                detectHorizontalDragGestures(
                    onDragStart = { o ->
                        drag = (o.x / size.width).coerceIn(0f, 1f); onScrub((drag!! * duration).toLong())
                    },
                    onDragEnd = { drag?.let { onSeek((it * duration).toLong()) }; drag = null; onScrub(null) },
                    onDragCancel = { drag = null; onScrub(null) },
                    onHorizontalDrag = { c, _ ->
                        c.consume()
                        val f = (c.position.x / size.width).coerceIn(0f, 1f)
                        drag = f; onScrub((f * duration).toLong())
                    },
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val h = 3.dp.toPx()
            val y = size.height / 2 - h / 2
            drawRect(Color(0x4DFFFFFF), Offset(0f, y), Size(size.width, h))
            drawRect(Color(0x80FFFFFF), Offset(0f, y), Size(size.width * bufFrac, h))
            drawRect(YT.Red, Offset(0f, y), Size(size.width * frac, h))
            // chapter gaps like the YouTube seek bar
            if (duration > 0) chapters.forEach { c ->
                if (c > 0) drawRect(Color.Black, Offset(size.width * c / duration - 1.5f, y), Size(3f, h))
            }
            if (thumb) {
                val r = (if (drag != null) 10.dp else 7.dp).toPx()
                drawCircle(YT.Red, r, Offset((size.width * frac).coerceIn(r, size.width - r), size.height / 2))
            }
        }
        // seek preview: storyboard frame + time above the finger (like the YouTube app)
        val d = drag
        if (d != null && duration > 0) {
            val posMs = (d * duration).toLong()
            val pw = 160.dp; val ph = 90.dp
            val x = (maxWidth * d - pw / 2).coerceIn(0.dp, (maxWidth - pw).coerceAtLeast(0.dp))
            Column(
                Modifier.wrapContentSize(unbounded = true, align = Alignment.TopStart)
                    .offset(x = x, y = -(ph + 34.dp)),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val frame = storyboard?.frameAt(posMs)
                if (frame != null) StoryboardFrame(storyboard, frame, Modifier.size(pw, ph))
                Text(formatTime(posMs), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).background(Color(0x99000000))
                        .padding(horizontal = 8.dp, vertical = 2.dp))
            }
        }
    }
}

/** Sprite sheets already downloaded for seek previews (url -> bitmap). */
private val sheetCache = object : LinkedHashMap<String, androidx.compose.ui.graphics.ImageBitmap>(8, 0.75f, true) {
    override fun removeEldestEntry(e: MutableMap.MutableEntry<String, androidx.compose.ui.graphics.ImageBitmap>?) = size > 12
}

@Composable
private fun StoryboardFrame(sb: com.dew.ytclone.data.model.Storyboard, frame: Triple<String, Int, Int>, modifier: Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var sheet by remember(frame.first) { mutableStateOf(sheetCache[frame.first]) }
    LaunchedEffect(frame.first) {
        if (sheet != null) return@LaunchedEffect
        val req = coil3.request.ImageRequest.Builder(ctx).data(frame.first).size(coil3.size.Size.ORIGINAL).build()
        val img = (coil3.SingletonImageLoader.get(ctx).execute(req) as? coil3.request.SuccessResult)?.image ?: return@LaunchedEffect
        val bmp = img.toBitmap().asImageBitmap()
        sheetCache[frame.first] = bmp; sheet = bmp
    }
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(Color.Black).border(1.5.dp, Color.White, RoundedCornerShape(8.dp))) {
        val bmp = sheet ?: return@Box
        Canvas(Modifier.fillMaxSize()) {
            // loaded at original size, so frame coords map 1:1 (the last sheet may be smaller)
            val sx = 1f; val sy = 1f
            val ox = (frame.second * sx).toInt(); val oy = (frame.third * sy).toInt()
            val fw = (sb.frameW * sx).toInt().coerceAtMost(bmp.width - ox); val fh = (sb.frameH * sy).toInt().coerceAtMost(bmp.height - oy)
            if (fw <= 0 || fh <= 0) return@Canvas
            drawImage(
                bmp,
                srcOffset = androidx.compose.ui.unit.IntOffset(ox, oy),
                srcSize = androidx.compose.ui.unit.IntSize(fw, fh),
                dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()),
            )
        }
    }
}

/** Round translucent button used on the player (YouTube 2025 style). */
@Composable
private fun CircleBtn(
    icon: ImageVector, desc: String?, size: Dp, iconSize: Dp, enabled: Boolean = true, onClick: () -> Unit,
) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Color(0x47000000))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = if (enabled) Color.White else Color(0x66FFFFFF), modifier = Modifier.size(iconSize))
    }
}

@Composable
private fun TopIcon(icon: ImageVector, desc: String, size: Dp, onClick: () -> Unit) {
    Box(Modifier.size(size + 20.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(size))
    }
}

/**
 * Overlay on top of the video, laid out like the current YouTube app:
 * top: minimize | CC, settings, close; centre: previous, -10, play/pause, +10, next;
 * bottom: time pill | mute, fullscreen; red seek bar on the bottom edge.
 * Gestures: tap = show/hide, double tap = ±10s, hold = 2x, fullscreen: left/right vertical swipe =
 * brightness/volume with %, pinch = zoom to fill.
 */
@Composable
fun PlayerControls(
    fullscreen: Boolean,
    onMinimize: () -> Unit,
    onSettings: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onDragDown: ((Float) -> Unit)? = null,
    onDragEnd: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    fullscreenBar: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isPlaying by PlayerController.isPlaying.collectAsState()
    val buffering by PlayerController.buffering.collectAsState()
    val loading by PlayerController.loading.collectAsState()
    val position by PlayerController.position.collectAsState()
    val duration by PlayerController.duration.collectAsState()
    val buffered by PlayerController.buffered.collectAsState()
    val details by PlayerController.details.collectAsState()
    val captions by PlayerController.captions.collectAsState()
    val caption by PlayerController.caption.collectAsState()
    val cues by PlayerController.cues.collectAsState()
    val hasPrev by Watch.hasPrevious.collectAsState()
    val chapters = details?.chapters.orEmpty()
    val sbMsg by PlayerController.message.collectAsState()
    var pinching by remember { mutableStateOf(false) }

    var visible by remember { mutableStateOf(true) }
    var tick by remember { mutableIntStateOf(0) }
    var scrub by remember { mutableStateOf<Long?>(null) }
    var seekSide by remember { mutableIntStateOf(0) }
    var seekTotal by remember { mutableIntStateOf(0) }
    var muted by remember { mutableStateOf(PlayerController.player.volume == 0f) }
    var fast by remember { mutableStateOf(false) }
    var toastMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(visible, isPlaying, tick, scrub) {
        if (visible && isPlaying && scrub == null) { delay(3000); visible = false }
    }
    LaunchedEffect(seekTotal, seekSide) { if (seekSide != 0) { delay(800); seekSide = 0; seekTotal = 0 } }
    LaunchedEffect(toastMsg) { if (toastMsg != null) { delay(1200); toastMsg = null } }

    val ctx = LocalContext.current
    var hudKind by remember { mutableIntStateOf(0) } // 0 none, 1 brightness, 2 volume
    var hudValue by remember { mutableFloatStateOf(0f) }
    var hudTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(hudTick) { if (hudTick > 0) { delay(700); hudKind = 0 } }
    DisposableEffect(fullscreen) { onDispose { if (fullscreen) { resetBrightness(ctx); PlayerUiState.zoomScale.value = 1f } } }
    LaunchedEffect(sbMsg) { sbMsg?.let { toastMsg = it; PlayerController.message.value = null } }
    val hapticView = androidx.compose.ui.platform.LocalView.current
    val ended = duration > 0 && position >= duration - 300 && !isPlaying && !buffering
    val live = details?.isLive == true

    // sizes: bigger in fullscreen and kept away from the rounded corners / camera cutout
    val padH = if (fullscreen) 40.dp else 4.dp
    val padTop = if (fullscreen) 16.dp else 0.dp
    val topIcon = if (fullscreen) 28.dp else 24.dp
    val side = if (fullscreen) 60.dp else 50.dp
    val main = if (fullscreen) 76.dp else 64.dp

    Box(
        modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { visible = !visible; tick++ },
                    onDoubleTap = { o ->
                        val s = if (o.x < size.width / 2) -1 else 1
                        seekTotal = if (seekSide == s) seekTotal + 10 else 10
                        seekSide = s
                        com.dew.ytclone.ui.components.Haptics.tick(hapticView)
                        PlayerController.seekBy(s * 10_000L)
                    },
                    onPress = {
                        // hold anywhere = 2x speed while pressed
                        val job = scope.launch { delay(450); if (!pinching) { fast = true; com.dew.ytclone.ui.components.Haptics.long(hapticView); PlayerController.player.setPlaybackSpeed(2f) } }
                        tryAwaitRelease()
                        job.cancel()
                        if (fast) { fast = false; PlayerController.player.setPlaybackSpeed(PlayerController.speed.value) }
                    },
                )
            }
            .then(
                if (fullscreen) Modifier.pointerInput(Unit) {
                    awaitEachGesture {
                        val first = awaitFirstDown(requireUnconsumed = false)
                        var kind = 0       // 1 brightness, 2 volume, 3 pinch
                        var value = 0f
                        var startDist = 0f
                        var startScale = 1f
                        var total = Offset.Zero
                        while (true) {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                val d = (pressed[0].position - pressed[1].position).getDistance()
                                if (kind != 3) {
                                    kind = 3; startDist = d; startScale = PlayerUiState.zoomScale.value; hudKind = 0; pinching = true
                                    if (fast) { fast = false; PlayerController.player.setPlaybackSpeed(PlayerController.speed.value) }
                                } else if (startDist > 0f) {
                                    PlayerUiState.zoomScale.value = (startScale * d / startDist).coerceIn(1f, 3f)
                                }
                                ev.changes.forEach { it.consume() }
                                continue
                            }
                            if (kind == 3) continue
                            val c = pressed[0]
                            total += c.positionChange()
                            if (kind == 0 && kotlin.math.abs(total.y) > viewConfiguration.touchSlop && kotlin.math.abs(total.y) > kotlin.math.abs(total.x)) {
                                kind = if (first.position.x < size.width / 2) 1 else 2
                                value = if (kind == 1) currentBrightness(ctx) else currentVolume(ctx)
                            }
                            if (kind == 1 || kind == 2) {
                                value = (value - c.positionChange().y / size.height * 1.4f).coerceIn(0f, 1f)
                                if (kind == 1) setBrightness(ctx, value) else setVolume(ctx, value)
                                hudKind = kind; hudValue = value
                                c.consume()
                            }
                        }
                        if (kind == 1 || kind == 2) hudTick++
                        if (kind == 3) {
                            pinching = false
                            // snap like the YouTube app: original or "zoomed to fill"
                            val vs = PlayerController.player.videoSize
                            val vAr = if (vs.width > 0 && vs.height > 0) vs.width * vs.pixelWidthHeightRatio / vs.height else 16f / 9f
                            val bAr = size.width.toFloat() / size.height.coerceAtLeast(1)
                            val fill = if (bAr > vAr) bAr / vAr else vAr / bAr
                            val sc = PlayerUiState.zoomScale.value
                            com.dew.ytclone.ui.components.Haptics.confirm(hapticView)
                            when {
                                sc < 1.08f -> { PlayerUiState.zoomScale.value = 1f; toastMsg = "Original" }
                                kotlin.math.abs(sc - fill) < 0.12f * fill -> { PlayerUiState.zoomScale.value = fill; toastMsg = "Zoomed to fill" }
                                else -> toastMsg = "${(sc * 100).roundToInt()}%"
                            }
                        }
                    }
                } else if (onDragDown != null) Modifier.pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = { onDragEnd?.invoke() },
                        onDragCancel = { onDragEnd?.invoke() },
                        onVerticalDrag = { c, dy -> c.consume(); onDragDown(dy) },
                    )
                } else Modifier
            )
    ) {
        // captions (off by default)
        val cue = if (caption != null) Captions.at(cues, position) else null
        if (cue != null) {
            Text(
                cue, color = Color.White, fontSize = if (fullscreen) 19.sp else 14.sp, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = if (visible) (if (fullscreen) 96.dp else 58.dp) else (if (fullscreen) 32.dp else 14.dp), start = 24.dp, end = 24.dp)
                    .background(Color(0xBF080808)).padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        // creator's end screen + info cards
        VideoExtrasOverlay(details?.id, position, visible)

        AnimatedVisibility(visible && !fast, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color(0x80000000))) {
                // top bar
                Row(
                    Modifier.align(Alignment.TopStart).fillMaxWidth().padding(start = padH, end = padH, top = padTop),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TopIcon(Icons.Rounded.KeyboardArrowDown, "Minimize", topIcon + 6.dp, onMinimize)
                    if (fullscreen) {
                        Column(Modifier.weight(1f).padding(start = 6.dp, end = 16.dp)) {
                            Text(details?.title.orEmpty(), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            details?.channelName?.takeIf { it.isNotBlank() }?.let {
                                Text("@" + it.replace(" ", ""), color = Color(0xCCFFFFFF), fontSize = 14.sp, maxLines = 1)
                            }
                        }
                    } else Spacer(Modifier.weight(1f))
                    if (captions.isNotEmpty()) TopIcon(
                        if (caption != null) Icons.Filled.ClosedCaption else Icons.Outlined.ClosedCaption, "Captions", topIcon
                    ) {
                        if (caption != null) { PlayerController.setCaption(null); toastMsg = "Captions off" }
                        else {
                            val c = captions.first() // list is sorted: English first
                            PlayerController.setCaption(c); toastMsg = c.name
                        }
                        tick++
                    }
                    TopIcon(Icons.Outlined.Settings, "Settings", topIcon, onSettings)
                    TopIcon(Icons.Rounded.Close, "Minimize", topIcon) { com.dew.ytclone.ui.components.Haptics.click(hapticView); onMinimize() }
                }
                // centre row
                Row(
                    Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = if (fullscreen) 120.dp else 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                ) {
                    CircleBtn(Icons.Rounded.SkipPrevious, "Previous", side, side * 0.55f, enabled = hasPrev) { Watch.previous() }
                    CircleBtn(Icons.Rounded.Replay10, "Back 10 seconds", side, side * 0.6f) {
                        PlayerController.seekBy(-10_000); com.dew.ytclone.ui.components.Haptics.tick(hapticView)
                        seekTotal = if (seekSide == -1) seekTotal + 10 else 10; seekSide = -1; tick++
                    }
                    if (loading || buffering) Box(Modifier.size(main), contentAlignment = Alignment.Center) { Loading(Modifier.size(main * 0.7f)) }
                    else CircleBtn(
                        when { ended -> Icons.Rounded.Replay; isPlaying -> Icons.Rounded.Pause; else -> Icons.Rounded.PlayArrow },
                        "Play/Pause", main, main * 0.68f
                    ) { PlayerController.togglePlay(); tick++ }
                    CircleBtn(Icons.Rounded.Forward10, "Forward 10 seconds", side, side * 0.6f) {
                        PlayerController.seekBy(10_000); com.dew.ytclone.ui.components.Haptics.tick(hapticView)
                        seekTotal = if (seekSide == 1) seekTotal + 10 else 10; seekSide = 1; tick++
                    }
                    CircleBtn(Icons.Rounded.SkipNext, "Next", side, side * 0.55f) { Watch.next() }
                }
                // bottom row
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(bottom = if (fullscreen) 10.dp else 0.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = padH + 10.dp, end = padH + 6.dp, bottom = if (fullscreen) 4.dp else 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (live) {
                            Text("LIVE", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(YT.Red).padding(horizontal = 8.dp, vertical = 3.dp))
                        } else {
                            Text(
                                formatTime(scrub ?: position) + " / " + formatTime(duration),
                                color = Color.White, fontSize = if (fullscreen) 15.sp else 13.sp, fontWeight = FontWeight.Medium,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x66000000))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        val ch = chapters.lastOrNull { it.first * 1000L <= (scrub ?: position) }
                        if (ch != null && !live) {
                            Spacer(Modifier.width(8.dp))
                            Row(
                                Modifier.weight(1f, fill = false).widthIn(max = 150.dp).clip(RoundedCornerShape(50)).background(Color(0x66000000))
                                    .clickable {
                                        // jump to the next chapter
                                        chapters.firstOrNull { it.first * 1000L > position + 1000 }?.let { PlayerController.seekTo(it.first * 1000L) }
                                        tick++
                                    }
                                    .padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(ch.second, color = Color.White, fontSize = if (fullscreen) 15.sp else 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false))
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        CircleBtn(
                            if (muted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                            "Mute", if (fullscreen) 50.dp else 42.dp, if (fullscreen) 28.dp else 24.dp
                        ) {
                            muted = !muted; PlayerController.player.volume = if (muted) 0f else 1f; tick++
                        }
                        Spacer(Modifier.width(12.dp))
                        CircleBtn(
                            if (fullscreen) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                            "Fullscreen", if (fullscreen) 50.dp else 42.dp, if (fullscreen) 26.dp else 22.dp, onClick = onToggleFullscreen
                        )
                    }
                    if (!live) Scrubber(
                        position, duration, buffered, onScrub = { scrub = it }, chapters = chapters.map { it.first * 1000L },
                        storyboard = details?.storyboard,
                        onSeek = { PlayerController.seekTo(it); tick++ },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = if (fullscreen) padH else 0.dp)
                            .offset(y = if (fullscreen) 0.dp else 12.dp)
                    )
                    if (fullscreen && fullscreenBar != null) Box(Modifier.fillMaxWidth().padding(horizontal = padH, vertical = 4.dp)) { fullscreenBar() }
                }
            }
        }

        // double tap feedback (YouTube style arc + "10 seconds")
        if (seekSide != 0) {
            Box(
                Modifier.align(if (seekSide < 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .fillMaxHeight().fillMaxWidth(0.38f)
                    .clip(if (seekSide < 0) RoundedCornerShape(topEndPercent = 100, bottomEndPercent = 100) else RoundedCornerShape(topStartPercent = 100, bottomStartPercent = 100))
                    .background(Color(0x33FFFFFF)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(if (seekSide < 0) Icons.Rounded.FastRewind else Icons.Rounded.FastForward, null, tint = Color.White, modifier = Modifier.size(30.dp))
                    Text("$seekTotal seconds", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // hold = 2x
        if (fast) Row(
            Modifier.align(Alignment.TopCenter).padding(top = if (fullscreen) 28.dp else 12.dp)
                .clip(RoundedCornerShape(50)).background(Color(0x99000000)).padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("2x", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.FastForward, null, tint = Color.White, modifier = Modifier.size(18.dp))
        }

        // brightness / volume HUD with percentage
        if (fullscreen && hudKind != 0) {
            Row(
                Modifier.align(Alignment.TopCenter).padding(top = 28.dp).width(220.dp).clip(RoundedCornerShape(50))
                    .background(Color(0xB3000000)).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    when {
                        hudKind == 1 -> Icons.Rounded.LightMode
                        hudValue <= 0f -> Icons.AutoMirrored.Rounded.VolumeOff
                        else -> Icons.AutoMirrored.Rounded.VolumeUp
                    },
                    null, tint = Color.White, modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(Color(0x55FFFFFF))) {
                    Box(Modifier.fillMaxWidth(hudValue.coerceIn(0f, 1f)).fillMaxHeight().background(Color.White))
                }
                Spacer(Modifier.width(12.dp))
                Text("${(hudValue * 100).roundToInt()}%", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.width(44.dp), textAlign = TextAlign.End)
            }
        }

        toastMsg?.let {
            Text(it, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = if (fullscreen) 48.dp else 40.dp)
                    .clip(RoundedCornerShape(8.dp)).background(Color(0xCC1A1A1A))
                    .padding(horizontal = 18.dp, vertical = 10.dp))
        }

        if (!visible && (loading || buffering)) Box(Modifier.align(Alignment.Center)) { Loading(Modifier.size(48.dp)) }

        // thin progress when controls are hidden
        // (draggable like the real app: slide along it to seek without opening the controls)
        if ((!visible || fast) && duration > 0 && !live) Scrubber(
            position, duration, buffered, onScrub = { scrub = it }, chapters = chapters.map { it.first * 1000L },
            storyboard = details?.storyboard, thumb = false,
            onSeek = { PlayerController.seekTo(it) },
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().offset(y = if (fullscreen) 0.dp else 12.dp)
        )
    }
}

private fun currentBrightness(ctx: android.content.Context): Float {
    val act = ctx.findActivity() ?: return 0.5f
    val b = act.window.attributes.screenBrightness
    if (b >= 0f) return b
    return runCatching {
        android.provider.Settings.System.getInt(ctx.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f
    }.getOrDefault(0.5f).coerceIn(0.01f, 1f)
}

private fun setBrightness(ctx: android.content.Context, v: Float) {
    val act = ctx.findActivity() ?: return
    val lp = act.window.attributes
    lp.screenBrightness = v.coerceIn(0.01f, 1f)
    act.window.attributes = lp
}

/** Back to the system brightness (undo the per-window override). */
fun resetBrightness(ctx: android.content.Context) {
    val act = ctx.findActivity() ?: return
    val lp = act.window.attributes
    if (lp.screenBrightness != android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
        lp.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        act.window.attributes = lp
    }
}

private fun audio(ctx: android.content.Context) = ctx.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager

private fun currentVolume(ctx: android.content.Context): Float {
    val am = audio(ctx)
    val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    return am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / max
}

private fun setVolume(ctx: android.content.Context, v: Float) {
    val am = audio(ctx)
    val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
    am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, Math.round(v * max), 0)
}

private val speedPresets = listOf(1f, 1.25f, 1.5f, 2f, 3f)

private fun speedLabel(s: Float): String {
    val t = if (s % 1f == 0f) s.toInt().toString() else ("%.2f".format(s).trimEnd('0').trimEnd('.'))
    return t + "x"
}

private fun modeLabel(mode: String) = when (mode) {
    "auto" -> "Auto (720p+)"; "saver" -> "Data saver"; "fixed" -> "Advanced"; else -> "Higher picture quality"
}

/** Floating rounded sheet like the YouTube app's player menus. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FloatingSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = state,
        containerColor = Color(0xFF212121), scrimColor = Color(0x99000000),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.padding(horizontal = 10.dp).navigationBarsPadding().padding(bottom = 10.dp),
        contentWindowInsets = { WindowInsets(0) },
        dragHandle = {
            Box(Modifier.padding(top = 10.dp, bottom = 6.dp).size(width = 40.dp, height = 4.dp).clip(CircleShape).background(Color(0xFF5F5F5F)))
        },
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(bottom = 8.dp), content = content)
    }
}

/** Player settings: Quality, Playback speed, Captions, Audio track (real app layout). */
@Composable
fun PlayerSettingsSheet(onDismiss: () -> Unit) {
    val qualities by PlayerController.qualities.collectAsState()
    val quality by PlayerController.quality.collectAsState()
    val mode by PlayerController.qualityMode.collectAsState()
    val speed by PlayerController.speed.collectAsState()
    val captions by PlayerController.captions.collectAsState()
    val caption by PlayerController.caption.collectAsState()
    val tracks by PlayerController.audioTracks.collectAsState()
    val track by PlayerController.audioTrack.collectAsState()
    var page by remember { mutableIntStateOf(0) } // 0 main, 1 quality, 2 advanced, 3 speed, 4 captions, 5 audio
    val q = if (quality > 0) " (${quality}p)" else ""

    FloatingSheet(onDismiss) {
        when (page) {
            0 -> {
                MenuRow(Icons.Rounded.Tune, "Quality", if (quality <= 0) modeLabel(mode) else if (mode == "auto") "Auto (${quality}p)" else "${quality}p") { page = 1 }
                MenuRow(Icons.Outlined.SlowMotionVideo, "Playback speed", speedLabel(speed)) { page = 3 }
                MenuRow(Icons.Outlined.ClosedCaption, "Captions", if (captions.isEmpty()) "Unavailable" else caption?.name ?: "Off", chevron = captions.isNotEmpty()) {
                    if (captions.isNotEmpty()) page = 4
                }
                if (tracks.size > 1) MenuRow(Icons.Outlined.RecordVoiceOver, "Audio track", tracks.firstOrNull { it.first == track }?.second ?: "Original") { page = 5 }
            }
            1 -> {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Quality for current video", fontSize = 17.sp, color = YT.Text)
                    if (quality > 0) Text("  •  ${quality}p", fontSize = 17.sp, color = YT.TextSecondary)
                }
                CheckRow("Auto (recommended)", "720p to 1080p and higher, adjusts to your network speed", mode == "auto") { PlayerController.setQualityMode("auto"); onDismiss() }
                CheckRow("Higher picture quality", "Uses more data", mode == "high") { PlayerController.setQualityMode("high"); onDismiss() }
                CheckRow("Data saver", "Lower picture quality", mode == "saver") { PlayerController.setQualityMode("saver"); onDismiss() }
                CheckRow("Advanced", "Select a specific resolution", mode == "fixed") { page = 2 }
                HorizontalDivider(color = Color(0xFF3F3F3F), modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                Text(
                    "This selection only applies to the current video. For all videos, go to Settings > Video quality preferences.",
                    fontSize = 14.sp, color = YT.Text, lineHeight = 19.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }
            2 -> {
                SheetTitle("Advanced") { page = 1 }
                qualities.forEach { h ->
                    CheckRow("${h}p" + (if (h >= 2160) " 4K" else if (h >= 720) " HD" else ""), null, mode == "fixed" && h == quality) {
                        PlayerController.setQuality(h); onDismiss()
                    }
                }
            }
            3 -> {
                // real app: big "1.00x", round −/+ , thin slider, preset pills with "Normal" under 1.0
                val view = androidx.compose.ui.platform.LocalView.current
                fun set(v: Float) { val n = ((v * 20).roundToInt() / 20f).coerceIn(0.25f, 4f); if (n != speed) com.dew.ytclone.ui.components.Haptics.tick(view); PlayerController.setSpeed(n) }
                Text("%.2fx".format(speed), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = YT.Text,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp, bottom = 14.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircleBtnSmall(Icons.Rounded.Remove) { set(speed - 0.05f) }
                    ThinSlider(speed, 0.25f..4f, Modifier.weight(1f).padding(horizontal = 14.dp)) { set(it) }
                    CircleBtnSmall(Icons.Rounded.Add) { set(speed + 0.05f) }
                }
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    speedPresets.forEach { s ->
                        val sel = kotlin.math.abs(s - speed) < 0.01f
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(50))
                                    .background(if (sel) Color(0xFF5A5A5A) else Color(0xFF333333))
                                    .clickable { set(s) },
                                contentAlignment = Alignment.Center
                            ) { Text(if (s % 1f == 0f) "%.1f".format(s) else speedLabel(s).dropLast(1), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = YT.Text) }
                            if (s == 1f) Text("Normal", fontSize = 12.sp, color = YT.TextSecondary, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
            }
            4 -> {
                SheetTitle("Captions") { page = 0 }
                CheckRow("Off", null, caption == null) { PlayerController.setCaption(null); onDismiss() }
                captions.forEach { c -> CheckRow(c.name, null, caption?.url == c.url) { PlayerController.setCaption(c); onDismiss() } }
            }
            else -> {
                tracks.forEach { (id, name) -> CheckRow(name, null, id == track) { PlayerController.setAudioTrack(id); onDismiss() } }
                HorizontalDivider(color = Color(0xFF3F3F3F), modifier = Modifier.padding(vertical = 6.dp))
                Text("Dubbed tracks may be AI-generated by YouTube", fontSize = 14.sp, color = YT.TextSecondary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
            }
        }
    }
}

@Composable
private fun ThinSlider(value: Float, range: ClosedFloatingPointRange<Float>, modifier: Modifier, onChange: (Float) -> Unit) {
    var w by remember { mutableIntStateOf(1) }
    val f = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    fun at(x: Float) = range.start + (x / w).coerceIn(0f, 1f) * (range.endInclusive - range.start)
    BoxWithConstraints(
        modifier.height(36.dp).onSizeChanged { w = it.width.coerceAtLeast(1) }
            .pointerInput(range) { detectTapGestures { onChange(at(it.x)) } }
            .pointerInput(range) { detectHorizontalDragGestures { ch, _ -> onChange(at(ch.position.x)) } },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color(0xFF5F5F5F)))
        Box(Modifier.fillMaxWidth(f).height(3.dp).clip(CircleShape).background(Color.White))
        Box(Modifier.offset(x = maxWidth * f - 10.dp).size(20.dp).clip(CircleShape).background(Color.White))
    }
}

@Composable
private fun CircleBtnSmall(icon: ImageVector, onClick: () -> Unit) {
    Box(Modifier.size(52.dp).clip(CircleShape).background(Color(0xFF3A3A3A)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = YT.Text, modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun SheetTitle(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onBack).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = YT.Text)
        Spacer(Modifier.width(16.dp))
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = YT.Text)
    }
}

@Composable
private fun MenuRow(icon: ImageVector, title: String, value: String?, chevron: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = YT.Text, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(20.dp))
        Text(title, fontSize = 17.sp, color = YT.Text)
        Spacer(Modifier.width(12.dp))
        Text(value ?: "", fontSize = 15.sp, color = YT.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        if (chevron) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = YT.TextSecondary, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun CheckRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(44.dp)) { if (selected) Icon(Icons.Rounded.Check, null, tint = YT.Text, modifier = Modifier.size(26.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, color = YT.Text)
            if (subtitle != null) Text(subtitle, fontSize = 14.sp, color = YT.TextSecondary, lineHeight = 18.sp)
        }
    }
}
