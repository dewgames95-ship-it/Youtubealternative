package com.dew.ytclone.player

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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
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
fun VideoSurface(modifier: Modifier = Modifier, resizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT) {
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
            if (it.player !== PlayerController.player) it.player = PlayerController.player
        },
        onRelease = { it.player = null },
    )
}

@Composable
fun Scrubber(
    position: Long, duration: Long, buffered: Long,
    onScrub: (Long?) -> Unit, onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier, thumb: Boolean = true,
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
            drawRect(Color(0x66FFFFFF), Offset(0f, y), Size(size.width, h))
            drawRect(Color(0x99FFFFFF), Offset(0f, y), Size(size.width * bufFrac, h))
            drawRect(YT.Red, Offset(0f, y), Size(size.width * frac, h))
            if (thumb) {
                val r = (if (drag != null) 9.dp else 6.dp).toPx()
                drawCircle(Color.White, r, Offset((size.width * frac).coerceIn(r, size.width - r), size.height / 2))
            }
        }
    }
}

/**
 * Compose overlay on top of the video: tap toggles controls, double tap seeks ±10s, centre play/pause,
 * top bar (minimize / settings) and bottom bar (time, fullscreen, scrubber).
 */
@Composable
fun PlayerControls(
    fullscreen: Boolean,
    onMinimize: () -> Unit,
    onSettings: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onDragDown: ((Float) -> Unit)? = null,
    onDragEnd: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isPlaying by PlayerController.isPlaying.collectAsState()
    val buffering by PlayerController.buffering.collectAsState()
    val loading by PlayerController.loading.collectAsState()
    val position by PlayerController.position.collectAsState()
    val duration by PlayerController.duration.collectAsState()
    val buffered by PlayerController.buffered.collectAsState()
    val details by PlayerController.details.collectAsState()

    var visible by remember { mutableStateOf(true) }
    var tick by remember { mutableIntStateOf(0) }
    var scrub by remember { mutableStateOf<Long?>(null) }
    // double-tap seek feedback: side (-1/+1) and accumulated seconds
    var seekSide by remember { mutableIntStateOf(0) }
    var seekTotal by remember { mutableIntStateOf(0) }

    LaunchedEffect(visible, isPlaying, tick, scrub) {
        if (visible && isPlaying && scrub == null) { delay(3000); visible = false }
    }
    LaunchedEffect(seekTotal, seekSide) {
        if (seekSide != 0) { delay(700); seekSide = 0; seekTotal = 0 }
    }
    // fullscreen only: vertical drag left = brightness, right = volume
    val ctx = LocalContext.current
    var hudKind by remember { mutableIntStateOf(0) } // 0 none, 1 brightness, 2 volume
    var hudValue by remember { mutableFloatStateOf(0f) }
    var hudTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(hudTick) { if (hudTick > 0) { delay(600); hudKind = 0 } }
    DisposableEffect(fullscreen) { onDispose { if (fullscreen) resetBrightness(ctx) } }
    val ended = duration > 0 && position >= duration - 300 && !isPlaying && !buffering
    val live = details?.isLive == true

    Box(
        modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { visible = !visible; tick++ },
                    onDoubleTap = { o ->
                        val side = if (o.x < size.width / 2) -1 else 1
                        seekTotal = if (seekSide == side) seekTotal + 10 else 10
                        seekSide = side
                        PlayerController.seekBy(side * 10_000L)
                    },
                )
            }
            .then(
                if (fullscreen) Modifier.pointerInput(Unit) {
                    var kind = 0
                    var value = 0f
                    detectVerticalDragGestures(
                        onDragStart = { o ->
                            kind = if (o.x < size.width / 2) 1 else 2
                            value = if (kind == 1) currentBrightness(ctx) else currentVolume(ctx)
                            hudKind = kind; hudValue = value
                        },
                        onDragEnd = { hudTick++ },
                        onDragCancel = { hudTick++ },
                        onVerticalDrag = { c, dy ->
                            c.consume()
                            value = (value - dy / size.height * 1.3f).coerceIn(if (kind == 1) 0.01f else 0f, 1f)
                            if (kind == 1) setBrightness(ctx, value) else setVolume(ctx, value)
                            hudKind = kind; hudValue = value
                        },
                    )
                } else if (onDragDown != null) Modifier.pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = { onDragEnd?.invoke() },
                        onDragCancel = { onDragEnd?.invoke() },
                        onVerticalDrag = { c, dy -> c.consume(); onDragDown(dy) },
                    )
                } else Modifier
            )
    ) {
        AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color(0x66000000))) {
                // top bar
                Row(
                    Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onMinimize) {
                        Icon(
                            if (fullscreen) Icons.AutoMirrored.Filled.ArrowBack else Icons.Filled.KeyboardArrowDown,
                            "Minimize", tint = Color.White, modifier = Modifier.size(30.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Outlined.Settings, "Settings", tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
                // centre
                if (!loading && !buffering) {
                    Box(
                        Modifier.align(Alignment.Center).size(60.dp).clip(CircleShape).background(Color(0x66000000))
                            .clickable { PlayerController.togglePlay(); tick++ },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            when { ended -> Icons.Filled.Replay; isPlaying -> Icons.Filled.Pause; else -> Icons.Filled.PlayArrow },
                            null, tint = Color.White, modifier = Modifier.size(40.dp)
                        )
                    }
                }
                // bottom
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
                    Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (live) {
                            Text("LIVE", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp)).background(YT.Red).padding(horizontal = 6.dp, vertical = 2.dp))
                        } else {
                            Text(
                                formatTime(scrub ?: position) + " / " + formatTime(duration),
                                color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(40.dp)) {
                            Icon(if (fullscreen) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen, "Fullscreen", tint = Color.White)
                        }
                    }
                    Scrubber(
                        position, duration, buffered, onScrub = { scrub = it },
                        onSeek = { PlayerController.seekTo(it); tick++ },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                    )
                    if (!fullscreen) Spacer(Modifier.height(2.dp))
                }
            }
        }

        // seek feedback
        if (seekSide != 0) {
            Box(
                Modifier.align(if (seekSide < 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .fillMaxHeight().fillMaxWidth(0.4f)
                    .background(Color(0x33FFFFFF), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        if (seekSide < 0) Icons.Filled.FastRewind else Icons.Filled.FastForward,
                        null, tint = Color.White, modifier = Modifier.size(32.dp)
                    )
                    Text("$seekTotal seconds", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        if (fullscreen && hudKind != 0) {
            Column(
                Modifier.align(Alignment.Center).width(150.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                    .background(Color(0xCC1F1F1F)).padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    if (hudKind == 1) Icons.Filled.BrightnessMedium else if (hudValue <= 0f) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                    null, tint = Color.White, modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0x55FFFFFF))) {
                    Box(Modifier.fillMaxWidth(hudValue.coerceIn(0f, 1f)).fillMaxHeight().background(Color.White))
                }
            }
        }

        if (loading || buffering) Box(Modifier.align(Alignment.Center)) { Loading(Modifier.size(48.dp)) }

        // thin progress when controls are hidden
        if (!visible && duration > 0 && !live) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp).background(Color(0x55FFFFFF))) {
                Box(Modifier.fillMaxWidth((position.toFloat() / duration).coerceIn(0f, 1f)).fillMaxHeight().background(YT.Red))
            }
        }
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

private val speeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

private fun speedLabel(s: Float) = if (s == 1f) "Normal" else (if (s % 1f == 0f) "${s.toInt()}" else "$s") + "x"

/** Bottom sheet with Quality and Playback speed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerSettingsSheet(onDismiss: () -> Unit) {
    val qualities by PlayerController.qualities.collectAsState()
    val quality by PlayerController.quality.collectAsState()
    val speed by PlayerController.speed.collectAsState()
    var page by remember { mutableIntStateOf(0) } // 0 main, 1 quality, 2 speed
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = YT.Surface) {
        Column(Modifier.padding(bottom = 24.dp).navigationBarsPadding()) {
            when (page) {
                0 -> {
                    SheetRow("Quality", "${quality}p") { page = 1 }
                    SheetRow("Playback speed", speedLabel(speed)) { page = 2 }
                }
                1 -> {
                    SheetHeader("Quality") { page = 0 }
                    qualities.forEach { h ->
                        SheetRow("${h}p", null, selected = h == quality) { PlayerController.setQuality(h); onDismiss() }
                    }
                }
                else -> {
                    SheetHeader("Playback speed") { page = 0 }
                    speeds.forEach { s ->
                        SheetRow(speedLabel(s), null, selected = s == speed) { PlayerController.setSpeed(s); onDismiss() }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onBack).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = YT.Text)
        Spacer(Modifier.width(16.dp))
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = YT.Text)
    }
}

@Composable
private fun SheetRow(title: String, value: String?, selected: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(32.dp)) { if (selected) Icon(Icons.Filled.Check, null, tint = YT.Text) }
        Text(title, fontSize = 15.sp, color = YT.Text, modifier = Modifier.weight(1f))
        if (value != null) Text(value, fontSize = 14.sp, color = YT.TextSecondary)
    }
}
