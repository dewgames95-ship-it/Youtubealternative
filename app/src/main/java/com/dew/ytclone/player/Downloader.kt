package com.dew.ytclone.player

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.dew.ytclone.App
import com.dew.ytclone.data.model.StreamDetails
import com.dew.ytclone.data.model.StreamOption
import com.dew.ytclone.data.net.Http
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.nio.ByteBuffer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.dp

/** Saves a video (no watermark) to the gallery: Movies/YouTube Premium. Video + audio are merged on the phone. */
object Downloader {
    data class Choice(val label: String, val video: StreamOption, val audio: StreamOption?, val bytes: Long)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val CHANNEL = "downloads"

    private fun size(o: StreamOption, durSec: Long): Long {
        val ii = o.itagItem as? org.schabi.newpipe.extractor.services.youtube.ItagItem
        val cl = ii?.contentLength ?: -1L
        return if (cl > 0) cl else o.bitrate.toLong().coerceAtLeast(0) * durSec / 8
    }

    /** mp4 qualities, best first, each with its size. */
    fun choices(d: StreamDetails): List<Choice> {
        val audio = d.audioStreams.filter { it.mime.contains("mp4") && it.isOriginalAudio }.maxByOrNull { it.bitrate }
        val vids = d.videoStreams.filter { it.mime.contains("mp4") && it.height > 0 && it.delivery == "PROGRESSIVE_HTTP" }
            .groupBy { it.height }.mapNotNull { (_, l) -> l.maxByOrNull { it.fps * 1000 + it.bitrate } }
            .sortedByDescending { it.height }
        return vids.mapNotNull { v ->
            if (v.videoOnly && audio == null) return@mapNotNull null
            val a = if (v.videoOnly) audio else null
            Choice(v.label.ifBlank { "${v.height}p" }, v, a, size(v, d.durationSec) + (a?.let { size(it, d.durationSec) } ?: 0))
        }
    }

    fun human(b: Long): String = when {
        b >= 1L shl 30 -> "%.2f GB".format(b / (1L shl 30).toDouble())
        b >= 1L shl 20 -> "%.1f MB".format(b / (1L shl 20).toDouble())
        b > 0 -> "%d KB".format(b / 1024)
        else -> "—"
    }

    fun start(ctx: Context, d: StreamDetails, c: Choice) {
        val nm = NotificationManagerCompat.from(ctx)
        if (Build.VERSION.SDK_INT >= 26) (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager)
            .createNotificationChannel(android.app.NotificationChannel(CHANNEL, "Downloads", android.app.NotificationManager.IMPORTANCE_LOW))
        val nid = d.id.hashCode()
        fun notify(text: String, pct: Int, done: Boolean = false) = runCatching {
            nm.notify(nid, NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(d.title).setContentText(text).setOnlyAlertOnce(true).setOngoing(!done)
                .apply { if (!done) setProgress(100, pct, pct < 0) else setSmallIcon(android.R.drawable.stat_sys_download_done) }.build())
        }
        toast(ctx, "Downloading ${c.label} (${human(c.bytes)})")
        scope.launch {
            val dir = File(App.instance.cacheDir, "dl").apply { mkdirs() }
            val vf = File(dir, "${d.id}_v.mp4"); val af = File(dir, "${d.id}_a.m4a"); val out = File(dir, "${d.id}.mp4")
            runCatching {
                val total = c.bytes.coerceAtLeast(1)
                var got = 0L
                fun fetch(o: StreamOption, f: File) {
                    f.outputStream().use { os ->
                        var pos = 0L
                        val chunk = 8L shl 20 // ranged chunks: YouTube throttles single long downloads
                        while (true) {
                            val req = Request.Builder().url(o.url).header("User-Agent", PlayerController.uaFor(o.url))
                                .header("Range", "bytes=$pos-${pos + chunk - 1}").build()
                            val n = Http.client.newCall(req).execute().use { r ->
                                if (r.code == 416) return@use 0L
                                if (!r.isSuccessful) error("HTTP ${r.code}")
                                val body = r.body ?: return@use 0L
                                var cnt = 0L
                                body.byteStream().use { ins ->
                                    val buf = ByteArray(64 * 1024)
                                    while (true) {
                                        val k = ins.read(buf); if (k < 0) break
                                        os.write(buf, 0, k); cnt += k; got += k
                                    }
                                }
                                notify("${human(got)} / ${human(total)}", (got * 100 / total).toInt().coerceIn(0, 99))
                                cnt
                            }
                            pos += n
                            if (n < chunk) break
                        }
                    }
                }
                fetch(c.video, vf)
                val final = if (c.audio != null) { fetch(c.audio, af); mux(vf, af, out); out } else vf
                notify("Saving to gallery…", 99)
                save(ctx, final, d.title)
                notify("Saved to gallery · Movies/YouTube Premium", 100, done = true)
                kotlinx.coroutines.withContext(Dispatchers.Main) { toast(ctx, "Saved to gallery") }
            }.onFailure {
                notify("Download failed: ${it.message}", 0, done = true)
                kotlinx.coroutines.withContext(Dispatchers.Main) { toast(ctx, "Download failed") }
            }
            vf.delete(); af.delete(); out.delete()
        }
    }

    private fun mux(video: File, audio: File, out: File) {
        val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val exs = listOf(video, audio).map { f -> MediaExtractor().apply { setDataSource(f.path) } }
        val tracks = exs.map { ex ->
            val i = (0 until ex.trackCount).first { t ->
                val m = ex.getTrackFormat(t).getString(android.media.MediaFormat.KEY_MIME).orEmpty()
                m.startsWith("video/") || m.startsWith("audio/")
            }
            ex.selectTrack(i); muxer.addTrack(ex.getTrackFormat(i))
        }
        muxer.start()
        val buf = ByteBuffer.allocate(4 shl 20)
        val info = MediaCodec.BufferInfo()
        exs.forEachIndexed { k, ex ->
            while (true) {
                val n = ex.readSampleData(buf, 0); if (n < 0) break
                info.set(0, n, ex.sampleTime, ex.sampleFlags)
                muxer.writeSampleData(tracks[k], buf, info); ex.advance()
            }
            ex.release()
        }
        muxer.stop(); muxer.release()
    }

    private fun save(ctx: Context, f: File, title: String) {
        val name = title.replace(Regex("[\\\\/:*?\"<>|]"), " ").take(80).trim().ifBlank { "video" } + ".mp4"
        if (Build.VERSION.SDK_INT >= 29) {
            val cv = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/YouTube Premium")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv) ?: error("Can't write to gallery")
            ctx.contentResolver.openOutputStream(uri)!!.use { os -> f.inputStream().use { it.copyTo(os) } }
            cv.clear(); cv.put(MediaStore.Video.Media.IS_PENDING, 0)
            ctx.contentResolver.update(uri, cv, null, null)
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "YouTube Premium").apply { mkdirs() }
            f.copyTo(File(dir, name), overwrite = true)
        }
    }
}

/** Quality picker with sizes (opens from "Download"). */
@androidx.compose.runtime.Composable
fun DownloadSheet(d: StreamDetails?, onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    FloatingSheet(onDismiss) {
        androidx.compose.material3.Text("Download quality", color = com.dew.ytclone.ui.theme.YT.Text, fontSize = androidx.compose.ui.unit.TextUnit(17f, androidx.compose.ui.unit.TextUnitType.Sp),
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            modifier = androidx.compose.ui.Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
        val list = d?.let { Downloader.choices(it) }.orEmpty()
        if (list.isEmpty()) androidx.compose.material3.Text("No downloadable streams for this video", color = com.dew.ytclone.ui.theme.YT.TextSecondary,
            modifier = androidx.compose.ui.Modifier.padding(20.dp))
        list.forEach { c ->
            androidx.compose.foundation.layout.Row(
                androidx.compose.ui.Modifier.fillMaxWidth().clickable { onDismiss(); Downloader.start(ctx, d!!, c) }.padding(horizontal = 20.dp, vertical = 15.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                androidx.compose.material3.Text(c.label, color = com.dew.ytclone.ui.theme.YT.Text, fontSize = androidx.compose.ui.unit.TextUnit(16f, androidx.compose.ui.unit.TextUnitType.Sp),
                    modifier = androidx.compose.ui.Modifier.weight(1f))
                androidx.compose.material3.Text(Downloader.human(c.bytes), color = com.dew.ytclone.ui.theme.YT.TextSecondary,
                    fontSize = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp))
            }
        }
    }
}
