package com.dew.ytclone.player

import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.dew.ytclone.App
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.model.StreamDetails
import com.dew.ytclone.data.model.StreamOption
import com.dew.ytclone.data.model.VideoItem
import com.dew.ytclone.data.net.Http
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * App-wide playback engine. A single ExoPlayer (wrapped by [PlaybackService]'s MediaSession for background
 * playback + notification) is shared by the watch page and the mini player.
 */
object PlayerController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val player: ExoPlayer by lazy {
        ExoPlayer.Builder(App.instance)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            // assume a good connection at start so Auto begins at ~1080p, then adapts to the measured speed
            .setBandwidthMeter(
                androidx.media3.exoplayer.upstream.DefaultBandwidthMeter.Builder(App.instance)
                    .setInitialBitrateEstimate(8_000_000L).build()
            )
            // start fast (1s buffered) but keep a big buffer ahead so the video doesn't stop
            .setLoadControl(
                androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .setBufferDurationsMs(20_000, 90_000, 1_000, 2_500)
                    .setPrioritizeTimeOverSizeThresholds(true)
                    .setBackBuffer(20_000, true)
                    .build()
            )
            .build().also { p ->
                p.addListener(listener)
                p.playbackParameters = PlaybackParameters(1f)
                scope.launch { // lightweight position ticker (+ SponsorBlock skip, resume save)
                    var n = 0
                    while (true) {
                        tick(); skipSponsors()
                        if (++n % 20 == 0 && p.isPlaying) _currentId.value?.let { ResumeStore.put(it, p.currentPosition, _duration.value) }
                        delay(250)
                    }
                }
            }
    }

    private val _details = MutableStateFlow<StreamDetails?>(null)
    val details: StateFlow<StreamDetails?> = _details
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying
    private val _buffering = MutableStateFlow(false)
    val buffering: StateFlow<Boolean> = _buffering
    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position
    private val _buffered = MutableStateFlow(0L)
    val buffered: StateFlow<Long> = _buffered
    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration
    /** "auto" | "high" | "saver" | "fixed" (YouTube's Quality sheet) */
    private val _qualityMode = MutableStateFlow(modeFromPrefs())
    val qualityMode: StateFlow<String> = _qualityMode
    private var fixedHeight = com.dew.ytclone.data.Prefs.defaultQuality.toIntOrNull() ?: 1080
    private fun modeFromPrefs(): String = com.dew.ytclone.data.Prefs.defaultQuality.let { if (it.toIntOrNull() != null) "fixed" else it }
    private fun wantedHeight(): Int = when (_qualityMode.value) {
        "auto" -> 1080; "saver" -> 480; "fixed" -> fixedHeight
        else -> {
            val dm = App.instance.resources.displayMetrics
            val short = minOf(dm.widthPixels, dm.heightPixels)
            val q = _qualities.value
            q.filter { it <= short * 1.15f }.maxOrNull() ?: q.minOrNull() ?: Int.MAX_VALUE
        }
    }
    /** audio tracks of the current video: id -> display name ("English original", "Hindi") */
    private val _audioTracks = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val audioTracks: StateFlow<List<Pair<String, String>>> = _audioTracks
    private val _audioTrack = MutableStateFlow<String?>(null)
    val audioTrack: StateFlow<String?> = _audioTrack
    /** caption tracks + selected one (null = off, the default) */
    private val _captions = MutableStateFlow<List<com.dew.ytclone.data.model.SubtitleOption>>(emptyList())
    val captions: StateFlow<List<com.dew.ytclone.data.model.SubtitleOption>> = _captions
    private val _caption = MutableStateFlow<com.dew.ytclone.data.model.SubtitleOption?>(null)
    val caption: StateFlow<com.dew.ytclone.data.model.SubtitleOption?> = _caption
    private val _cues = MutableStateFlow<List<Captions.Cue>>(emptyList())
    val cues: StateFlow<List<Captions.Cue>> = _cues
    private val _quality = MutableStateFlow(0)
    val quality: StateFlow<Int> = _quality
    private val _qualities = MutableStateFlow<List<Int>>(emptyList())
    val qualities: StateFlow<List<Int>> = _qualities
    private val _speed = MutableStateFlow(1f)
    val speed: StateFlow<Float> = _speed
    /** id of the video currently loaded/loading */
    private val _currentId = MutableStateFlow<String?>(null)
    val currentId: StateFlow<String?> = _currentId

    private var job: Job? = null
    private var prepJob: Job? = null
    /** SponsorBlock segments of the current video + one-shot message ("Skipped sponsor") */
    private var sponsors: List<SponsorBlock.Segment> = emptyList()
    private val skipped = HashSet<Long>()
    val message = MutableStateFlow<String?>(null)
    /** Return YouTube Dislike count */
    private val _dislikes = MutableStateFlow<Long?>(null)
    val dislikes: StateFlow<Long?> = _dislikes

    private fun skipSponsors() {
        if (sponsors.isEmpty() || !player.isPlaying) return
        val pos = player.currentPosition
        val seg = sponsors.firstOrNull { pos >= it.startMs && pos < it.endMs - 500 } ?: return
        if (!skipped.add(seg.startMs)) return
        player.seekTo(seg.endMs)
        message.value = "Skipped ${SponsorBlock.label(seg.category)}"
    }
    private var fallbackStep = 0   // 0 = video+audio merged, 1 = muxed, 2 = hls / audio only

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) { _isPlaying.value = isPlaying }
        // Auto (adaptive) quality: show the height that is actually playing
        override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
            if (_qualityMode.value == "auto" && videoSize.height > 0)
                _quality.value = minOf(videoSize.width, videoSize.height).let { s -> listOf(144, 240, 360, 480, 720, 1080, 1440, 2160, 4320).firstOrNull { it >= s - 8 } ?: s }
        }
        override fun onPlaybackStateChanged(state: Int) {
            _buffering.value = state == Player.STATE_BUFFERING
            tick()
            if (state == Player.STATE_ENDED) {
                _currentId.value?.let { ResumeStore.put(it, 0, 0) }
                // autoplay the next video like the YouTube app
                if (com.dew.ytclone.data.Prefs.autoplay && _details.value?.isLive != true) scope.launch { delay(600); Watch.next() }
            }
        }
        override fun onPlayerError(error: PlaybackException) {
            val d = _details.value
            if (d != null && adaptiveActive) {
                // adaptive source failed: retry the same video with a single fixed stream
                adaptiveOff = true; adaptiveActive = false
                runCatching { prepare(d, player.currentPosition, autoPlay = true) }.onFailure { _error.value = it.message ?: "Playback error" }
            } else if (d != null && fallbackStep < 2) {
                fallbackStep++
                val pos = player.currentPosition
                runCatching { prepare(d, pos, autoPlay = true) }
                    .onFailure { _error.value = it.message ?: "Playback error" }
            } else _error.value = error.message ?: "Playback error"
        }
    }

    private fun tick() {
        val p = player
        _position.value = p.currentPosition.coerceAtLeast(0)
        _buffered.value = p.bufferedPosition.coerceAtLeast(0)
        _duration.value = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: (_details.value?.durationSec?.times(1000) ?: 0L)
    }

    private fun ensureService() {
        runCatching {
            val ctx = App.instance
            ContextCompat.startForegroundService(ctx, Intent(ctx, PlaybackService::class.java))
        }
    }

    /** Load [video] and start playing. Reloading the same video keeps the current playback. */
    fun load(video: VideoItem) {
        if (_currentId.value == video.id && (_details.value != null || _loading.value) && _error.value == null) return
        job?.cancel(); prepJob?.cancel()
        _currentId.value?.let { if (player.duration > 0) ResumeStore.put(it, player.currentPosition, player.duration) }
        _currentId.value = video.id
        sponsors = emptyList(); skipped.clear(); _dislikes.value = null
        scope.launch { sponsors = SponsorBlock.segments(video.id) }
        scope.launch { _dislikes.value = Dislikes.count(video.id) }
        _details.value = null; _error.value = null; _loading.value = true
        _position.value = 0; _duration.value = 0; _buffered.value = 0
        fallbackStep = 0; adaptiveOff = false; adaptiveActive = false
        val p = player
        p.stop(); p.clearMediaItems()
        job = scope.launch {
            runCatching { Repository.stream(video.id) }
                .onSuccess { d ->
                    _details.value = d
                    if (!d.isLive) LocalHistory.add(video.copy(
                        title = d.title.ifBlank { video.title }, channelName = d.channelName.ifBlank { video.channelName },
                        channelId = d.channelId ?: video.channelId, channelAvatar = d.channelAvatar ?: video.channelAvatar,
                        duration = video.duration ?: d.durationSec.takeIf { it > 0 }?.let { formatTime(it * 1000) }))
                    _qualities.value = d.videoStreams.map { it.quality }.filter { it > 0 }.distinct().sortedDescending()
                    _audioTracks.value = d.audioStreams.mapNotNull { a ->
                        val id = a.audioTrackId ?: return@mapNotNull null
                        val n = a.audioTrackName ?: id
                        id to (if (a.isOriginalAudio && !n.contains("original", true)) "$n original" else n)
                    }.distinctBy { it.first }.sortedBy { it.second }
                    _audioTrack.value = d.audioStreams.firstOrNull { it.isOriginalAudio && it.audioTrackId != null }?.audioTrackId
                    // English first in the list; auto-on only if the user turned captions on before
                    _captions.value = d.subtitles.sortedBy { (if (it.languageTag.startsWith("en")) 0 else 1) * 2 + (if (it.autoGenerated) 1 else 0) }
                    _caption.value = null; _cues.value = emptyList()
                    // working caption links (iOS API) replace the web ones in the background
                    launch {
                        val tr = runCatching { Captions.tracks(video.id) }.getOrDefault(emptyList())
                        if (tr.isNotEmpty() && _currentId.value == video.id)
                            _captions.value = tr.sortedBy { (if (it.languageTag.startsWith("en")) 0 else 1) * 2 + (if (it.autoGenerated) 1 else 0) }
                        if (com.dew.ytclone.data.Prefs.captionsOn && _currentId.value == video.id && _caption.value == null)
                            _captions.value.firstOrNull { it.languageTag.startsWith("en") }?.let { applyCaption(it) }
                    }
                    val resume = ResumeStore.get(video.id).takeIf { !d.isLive && it < d.durationSec * 1000 - 20_000 } ?: 0L
                    runCatching { prepare(d, resume, autoPlay = true) }
                        .onFailure { _error.value = it.message ?: "Playback error" }
                    _loading.value = false
                    ensureService()
                    // warm up the next video so "next" / autoplay starts instantly
                    d.related.firstNotNullOfOrNull { (it as? com.dew.ytclone.data.model.FeedItem.Video)?.video?.takeIf { v -> !v.isShort } }
                        ?.let { nxt -> launch { delay(4000); Repository.prefetch(nxt.id) } }
                }
                .onFailure { if (it !is CancellationException) { _error.value = it.message ?: it.javaClass.simpleName; _loading.value = false } }
        }
    }

    fun retry() {
        val id = _currentId.value ?: return
        _currentId.value = null
        load(VideoItem(id = id, title = ""))
    }

    /** Stream URLs are bound to the InnerTube client that produced them; use that client's User-Agent (as NewPipe does). */
    private fun uaFor(url: String): String = runCatching {
        if (org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.isVisionOsStreamingUrl(url))
            org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.getVisionOsUserAgent(
                org.schabi.newpipe.extractor.localization.Localization("en", "IN"))
        else null
    }.getOrNull() ?: Http.UA

    private fun httpFactory(url: String = "") = DefaultHttpDataSource.Factory()
        .setUserAgent(uaFor(url)).setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(15_000).setReadTimeoutMs(20_000)

    private fun pickVideo(d: StreamDetails, wanted: Int, videoOnly: Boolean): StreamOption? {
        val list = d.videoStreams.filter { it.videoOnly == videoOnly && it.height > 0 }
        if (list.isEmpty()) return null
        val mp4 = list.filter { it.mime.contains("mp4") }.ifEmpty { list }
        val atMost = mp4.filter { it.quality <= wanted }
        val h = if (atMost.isNotEmpty()) atMost.maxOf { it.quality } else mp4.minOf { it.quality }
        return mp4.filter { it.quality == h }.maxWithOrNull(compareBy({ it.fps }, { it.bitrate }))
    }

    private fun pickAudio(d: StreamDetails): StreamOption? {
        val sel = _audioTrack.value
        val track = d.audioStreams.filter { sel != null && it.audioTrackId == sel }
            .ifEmpty { d.audioStreams.filter { it.isOriginalAudio } }.ifEmpty { d.audioStreams }
        val m4a = track.filter { it.mime.contains("mp4") }
        return (m4a.ifEmpty { track }).maxByOrNull { it.bitrate }
    }

    private fun mediaItem(d: StreamDetails, url: String) = MediaItem.Builder()
        .setUri(Uri.parse(url))
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(d.title).setArtist(d.channelName)
                .setArtworkUri(Uri.parse(d.thumbnail)).build()
        ).build()

    /** Result of [buildSource]: the source, the fallback step actually used and the video height (0 = unknown). */
    class Built(val source: MediaSource, val step: Int, val height: Int)

    /**
     * Builds a MediaSource for [d]. [startStep]: 0 = video-only + audio merged (or HLS when live),
     * 1 = muxed stream, 2 = HLS / audio only.
     */
    fun buildSource(d: StreamDetails, wanted: Int, startStep: Int = 0, dash: Boolean = false, adaptive: Boolean = true): Built? {
        val http = httpFactory()
        fun prog(url: String) = ProgressiveMediaSource.Factory(httpFactory(url))
        /**
         * Chunked DASH source built from the progressive stream (like NewPipe): the player fetches small byte
         * ranges instead of one long download, which YouTube throttles -> much faster start and fewer stalls.
         */
        fun src(o: StreamOption): MediaSource {
            if (dash && o.delivery == "PROGRESSIVE_HTTP") {
                val ii = o.itagItem as? org.schabi.newpipe.extractor.services.youtube.ItagItem
                if (ii != null) runCatching {
                    val mpd = org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeProgressiveDashManifestCreator
                        .fromProgressiveStreamingUrl(o.url, ii, d.durationSec)
                    val manifest = androidx.media3.exoplayer.dash.manifest.DashManifestParser()
                        .parse(Uri.parse(o.url), java.io.ByteArrayInputStream(mpd.toByteArray()))
                    return androidx.media3.exoplayer.dash.DashMediaSource.Factory(httpFactory(o.url)).createMediaSource(manifest, mediaItem(d, o.url))
                }
            }
            return prog(o.url).createMediaSource(mediaItem(d, o.url))
        }
        var step = startStep
        if (step == 0) {
            if (d.isLive && d.hlsUrl != null) {
                return Built(HlsMediaSource.Factory(http).createMediaSource(mediaItem(d, d.hlsUrl)), 0, 0)
            }
            val a = pickAudio(d)
            if (dash && adaptive && a != null && _qualityMode.value == "auto" && !adaptiveOff) {
                runCatching { adaptiveSource(d, a) }.onFailure { android.util.Log.w("Player", "adaptive failed", it) }
                    .getOrNull()?.let { return Built(it, 0, 0) }
            }
            val v = pickVideo(d, wanted, videoOnly = true)
            if (v != null && a != null) {
                return Built(MergingMediaSource(src(v), src(a)), 0, v.quality)
            }
            step = 1
        }
        if (step == 1) {
            val m = pickVideo(d, wanted, videoOnly = false)
            if (m != null) return Built(prog(m.url).createMediaSource(mediaItem(d, m.url)), 1, m.quality)
            step = 2
        }
        val hls = d.hlsUrl
        if (hls != null) return Built(HlsMediaSource.Factory(http).createMediaSource(mediaItem(d, hls)), 2, 0)
        return d.audioStreams.maxByOrNull { it.bitrate }?.let { Built(prog(it.url).createMediaSource(mediaItem(d, it.url)), 2, 0) }
    }

    /** Per-request User-Agent (visionOS urls need their own), so one source can mix stream urls. */
    private fun mixedFactory(): androidx.media3.datasource.DataSource.Factory =
        androidx.media3.datasource.ResolvingDataSource.Factory(
            DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(15_000).setReadTimeoutMs(20_000)
        ) { spec -> spec.withAdditionalHeaders(mapOf("User-Agent" to uaFor(spec.uri.toString()))) }

    private fun parseRep(d: StreamDetails, o: StreamOption): androidx.media3.exoplayer.dash.manifest.Representation? {
        val ii = o.itagItem as? org.schabi.newpipe.extractor.services.youtube.ItagItem ?: return null
        if (o.delivery != "PROGRESSIVE_HTTP") return null
        val mpd = org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeProgressiveDashManifestCreator
            .fromProgressiveStreamingUrl(o.url, ii, d.durationSec)
        val m = androidx.media3.exoplayer.dash.manifest.DashManifestParser()
            .parse(Uri.parse(o.url), java.io.ByteArrayInputStream(mpd.toByteArray()))
        return m.getPeriod(0).adaptationSets.firstOrNull()?.representations?.firstOrNull()
    }

    /**
     * Auto quality like the YouTube app: one DASH source holding every rendition of one codec from 720p up to
     * the best available. ExoPlayer starts around 1080p and moves up/down with the measured speed, never below 720p.
     */
    private fun adaptiveSource(d: StreamDetails, audio: StreamOption): MediaSource? {
        val all = d.videoStreams.filter { it.videoOnly && it.height > 0 && it.itagItem != null && it.delivery == "PROGRESSIVE_HTTP" }
        if (all.isEmpty()) return null
        fun family(o: StreamOption) = ((o.itagItem as? org.schabi.newpipe.extractor.services.youtube.ItagItem)?.codec ?: o.mime)
            .substringBefore('.').lowercase()
        // codec: the one that reaches the highest quality among those the phone decodes in hardware
        // (so 1440p/4K can be tried), else the same codec as the normal pick (avc1 / vp09 / av01)
        val ref = pickVideo(d, 1080, videoOnly = true) ?: return null
        val hwFams = all.map { family(it) }.distinct().filter { hwDecoder(it) }
        val chosen = hwFams.maxWithOrNull(compareBy({ f -> all.filter { family(it) == f }.maxOf { it.quality } }, { if (it == "avc1") 1 else 0 }))
            ?: family(ref)
        val fam = all.filter { family(it) == chosen }
        val best = fam.groupBy { it.quality }.mapValues { (_, l) -> l.maxWith(compareBy({ it.fps }, { it.bitrate })) }
        val picks = best.filterKeys { it >= 720 }.values.sortedBy { it.quality }.ifEmpty { listOf(ref) }
        if (picks.size < 2) return null // nothing to adapt between: use the single-stream path
        val videoReps = picks.mapNotNull { runCatching { parseRep(d, it) }.getOrNull() }
        val audioRep = parseRep(d, audio) ?: return null
        if (videoReps.size < 2) return null
        val sets = listOf(
            androidx.media3.exoplayer.dash.manifest.AdaptationSet(0, C.TRACK_TYPE_VIDEO, videoReps, emptyList(), emptyList(), emptyList()),
            androidx.media3.exoplayer.dash.manifest.AdaptationSet(1, C.TRACK_TYPE_AUDIO, listOf(audioRep), emptyList(), emptyList(), emptyList()),
        )
        val manifest = androidx.media3.exoplayer.dash.manifest.DashManifest(
            C.TIME_UNSET, d.durationSec * 1000, 1500, false, C.TIME_UNSET, C.TIME_UNSET, C.TIME_UNSET, C.TIME_UNSET,
            null, null, null, null, listOf(androidx.media3.exoplayer.dash.manifest.Period("0", 0, sets)),
        )
        return androidx.media3.exoplayer.dash.DashMediaSource.Factory(mixedFactory()).createMediaSource(manifest, mediaItem(d, picks.last().url))
    }

    private var adaptiveActive = false
    private var adaptiveOff = false

    private val hwCache = HashMap<String, Boolean>()
    /** true if a hardware decoder exists for this YouTube codec family */
    private fun hwDecoder(family: String): Boolean = hwCache.getOrPut(family) {
        val mime = when (family) { "avc1" -> "video/avc"; "vp9", "vp09" -> "video/x-vnd.on2.vp9"; "av01" -> "video/av01"; else -> return@getOrPut false }
        runCatching {
            android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.any { ci ->
                !ci.isEncoder && ci.supportedTypes.any { it.equals(mime, true) } &&
                    (android.os.Build.VERSION.SDK_INT < 29 || ci.isHardwareAccelerated)
            }
        }.getOrDefault(false)
    }

    private fun prepare(d: StreamDetails, startMs: Long, autoPlay: Boolean) {
        val wanted = wantedHeight()
        val step = fallbackStep
        prepJob?.cancel()
        prepJob = scope.launch {
            // manifests are built off the main thread
            val b = withContext(Dispatchers.IO) { runCatching { buildSource(d, wanted, step, dash = true) }.getOrNull() }
            if (b == null) { _error.value = "No playable stream found"; return@launch }
            fallbackStep = b.step
            adaptiveActive = b.step == 0 && b.height == 0 && !d.isLive
            if (b.height > 0) _quality.value = b.height
            val p = player
            if (d.isLive) p.setMediaSource(b.source) else p.setMediaSource(b.source, startMs)
            p.prepare()
            p.playWhenReady = autoPlay
            p.setPlaybackSpeed(_speed.value)
            _error.value = null
        }
    }

    // ---- controls
    fun play() { player.play() }
    fun pause() { player.pause() }
    fun togglePlay() {
        val p = player
        if (p.playbackState == Player.STATE_ENDED) { p.seekTo(0); p.play() }
        else if (p.playWhenReady) p.pause() else p.play()
    }
    fun seekTo(ms: Long) { player.seekTo(ms.coerceAtLeast(0)); _position.value = ms.coerceAtLeast(0); tick() }
    fun seekBy(deltaMs: Long) {
        val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: Long.MAX_VALUE
        seekTo((player.currentPosition + deltaMs).coerceIn(0, dur))
    }

    private fun reload() {
        val d = _details.value ?: return
        val pos = player.currentPosition
        val playing = player.playWhenReady
        fallbackStep = 0; adaptiveOff = false; adaptiveActive = false
        runCatching { prepare(d, pos, playing) }.onFailure { _error.value = it.message }
    }

    /** Advanced: a specific resolution for the current video. */
    fun setQuality(height: Int) { fixedHeight = height; _qualityMode.value = "fixed"; if (height != _quality.value) reload() }

    /** "auto" / "high" / "saver" for the current video. */
    fun setQualityMode(mode: String) { _qualityMode.value = mode; reload() }

    fun setAudioTrack(id: String) { if (id != _audioTrack.value) { _audioTrack.value = id; reload() } }

    /** User choice from the CC button / settings (remembered for the next videos). */
    fun setCaption(c: com.dew.ytclone.data.model.SubtitleOption?) {
        com.dew.ytclone.data.Prefs.captionsOn = c != null
        applyCaption(c)
    }

    private fun applyCaption(c: com.dew.ytclone.data.model.SubtitleOption?) {
        _caption.value = c; _cues.value = emptyList()
        if (c != null) scope.launch {
            val cues = runCatching { Captions.load(c) }.getOrDefault(emptyList())
            if (_caption.value == c) _cues.value = cues
        }
    }

    fun setSpeed(s: Float) { _speed.value = s; player.setPlaybackSpeed(s) }

    /** Stop playback and clear state (video closed). */
    fun stop() {
        job?.cancel(); prepJob?.cancel()
        _currentId.value?.let { if (player.duration > 0) ResumeStore.put(it, player.currentPosition, player.duration) }
        player.stop(); player.clearMediaItems()
        _currentId.value = null; _details.value = null; _error.value = null; _loading.value = false
        _caption.value = null; _cues.value = emptyList()
        _isPlaying.value = false; _position.value = 0; _duration.value = 0; _buffered.value = 0
        runCatching { App.instance.stopService(Intent(App.instance, PlaybackService::class.java)) }
    }
}
