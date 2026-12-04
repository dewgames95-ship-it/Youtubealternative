package com.dew.ytclone.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dew.ytclone.data.innertube.Parser
import com.dew.ytclone.data.model.VideoItem
import com.dew.ytclone.data.net.Http
import com.dew.ytclone.ui.LocalNavigator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/** End screen elements + info cards the creator attached to a video (from the watch page). */
object VideoExtras {
    /** kind: VIDEO / PLAYLIST / CHANNEL / WEBSITE; target: video id, playlist id, channel id or url. Positions are 0..1 of the player. */
    data class EndItem(val kind: String, val title: String, val image: String?, val target: String,
                       val left: Float, val top: Float, val width: Float, val ratio: Float, val startMs: Long, val endMs: Long)
    data class Card(val teaser: String, val title: String, val image: String?, val videoId: String?, val url: String?,
                    val startMs: Long, val teaserMs: Long)
    data class Extras(val end: List<EndItem>, val cards: List<Card>)

    private val cache = object : LinkedHashMap<String, Extras>(16, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Extras>?) = size > 20
    }

    suspend fun load(videoId: String): Extras = withContext(Dispatchers.IO) {
        synchronized(cache) { cache[videoId] }?.let { return@withContext it }
        val html = Http.client.newCall(Request.Builder().url("https://www.youtube.com/watch?v=$videoId&hl=en")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36")
            .header("Accept-Language", "en").build()).execute().use { it.body?.string().orEmpty() }
        val start = html.indexOf("ytInitialPlayerResponse = ").takeIf { it >= 0 } ?: return@withContext Extras(emptyList(), emptyList())
        val j = runCatching { JSONObject(org.json.JSONTokener(html.substring(start + "ytInitialPlayerResponse = ".length))) }.getOrNull()
            ?: return@withContext Extras(emptyList(), emptyList())
        val ex = Extras(parseEnd(j), parseCards(j))
        if (ex.end.isNotEmpty() || ex.cards.isNotEmpty()) synchronized(cache) { cache[videoId] = ex }
        ex
    }

    private fun target(ep: JSONObject?): Pair<String, String>? {
        ep ?: return null
        ep.optJSONObject("watchEndpoint")?.let { w ->
            w.optString("playlistId").takeIf { it.isNotBlank() && w.optString("videoId").isBlank() }?.let { return "PLAYLIST" to it }
            return "VIDEO" to w.optString("videoId")
        }
        ep.optJSONObject("browseEndpoint")?.optString("browseId")?.let { id ->
            return if (id.startsWith("VL")) "PLAYLIST" to id.removePrefix("VL") else "CHANNEL" to id
        }
        ep.optJSONObject("urlEndpoint")?.optString("url")?.let { u ->
            val real = Regex("[?&]q=([^&]+)").find(u)?.groupValues?.get(1)?.let { java.net.URLDecoder.decode(it, "UTF-8") } ?: u
            return "WEBSITE" to real
        }
        return null
    }

    private fun parseEnd(j: JSONObject): List<EndItem> {
        val els = j.optJSONObject("endscreen")?.optJSONObject("endscreenRenderer")?.optJSONArray("elements") ?: return emptyList()
        return (0 until els.length()).mapNotNull { i ->
            val e = els.optJSONObject(i)?.optJSONObject("endscreenElementRenderer") ?: return@mapNotNull null
            var (kind, t) = target(e.optJSONObject("endpoint")) ?: return@mapNotNull null
            if (e.optString("style") == "PLAYLIST") e.optJSONObject("endpoint")?.optJSONObject("watchEndpoint")?.optString("playlistId")
                ?.takeIf { it.isNotBlank() }?.let { kind = "PLAYLIST"; t = it }
            if (t.isBlank()) return@mapNotNull null
            EndItem(
                kind = kind,
                title = Parser.text(e.opt("title")), image = Parser.thumb(e.opt("image")), target = t,
                left = e.optDouble("left", 0.0).toFloat(), top = e.optDouble("top", 0.0).toFloat(),
                width = e.optDouble("width", 0.2).toFloat(), ratio = e.optDouble("aspectRatio", 16.0 / 9).toFloat(),
                startMs = e.optString("startMs").toLongOrNull() ?: 0, endMs = e.optString("endMs").toLongOrNull() ?: Long.MAX_VALUE,
            )
        }
    }

    private fun parseCards(j: JSONObject): List<Card> {
        val cards = j.optJSONObject("cards")?.optJSONObject("cardCollectionRenderer")?.optJSONArray("cards") ?: return emptyList()
        return (0 until cards.length()).mapNotNull { i ->
            val c = cards.optJSONObject(i)?.optJSONObject("cardRenderer") ?: return@mapNotNull null
            val content = c.optJSONObject("content") ?: return@mapNotNull null // "View corrections" etc. have no content
            val v = content.optJSONObject("videoInfoCardContentRenderer")
            val pl = content.optJSONObject("playlistInfoCardContentRenderer")
            val web = content.optJSONObject("simpleCardContentRenderer")
            val body = v ?: pl ?: web ?: return@mapNotNull null
            val ep = target(body.optJSONObject("action") ?: body.optJSONObject("command"))
            val cue = c.optJSONArray("cueRanges")?.optJSONObject(0)
            Card(
                teaser = Parser.text(c.optJSONObject("teaser")?.optJSONObject("simpleCardTeaserRenderer")?.opt("message")),
                title = Parser.text(body.opt("videoTitle") ?: body.opt("playlistTitle") ?: body.opt("title")),
                image = Parser.thumb(body.opt("videoThumbnail") ?: body.opt("playlistThumbnail") ?: body.opt("image")),
                videoId = ep?.takeIf { it.first == "VIDEO" }?.second, url = ep?.takeIf { it.first == "WEBSITE" }?.second,
                startMs = cue?.optString("startCardActiveMs")?.toLongOrNull() ?: 0,
                teaserMs = cue?.optString("teaserDurationMs")?.toLongOrNull() ?: 6000,
            )
        }
    }
}

/** Draws end-screen tiles and info-card teasers over the video. */
@Composable
fun BoxScope.VideoExtrasOverlay(videoId: String?, position: Long, controlsVisible: Boolean) {
    videoId ?: return
    val nav = LocalNavigator.current
    val ctx = LocalContext.current
    var ex by remember(videoId) { mutableStateOf<VideoExtras.Extras?>(null) }
    LaunchedEffect(videoId) { ex = runCatching { VideoExtras.load(videoId) }.getOrNull() }
    val e = ex ?: return
    fun open(kind: String, t: String) {
        when (kind) {
            "VIDEO" -> nav.video(VideoItem(id = t, title = ""))
            "PLAYLIST" -> nav.playlist(t)
            "CHANNEL" -> nav.channel(t)
            else -> runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(t))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
    // end screen
    BoxWithConstraints(Modifier.matchParentSize()) {
        e.end.filter { position in it.startMs until it.endMs }.forEach { it ->
            val w = maxWidth * it.width
            Box(
                Modifier.offset(maxWidth * it.left, maxHeight * it.top).width(w).aspectRatio(it.ratio.coerceIn(0.5f, 3f))
                    .clip(if (it.kind == "CHANNEL") CircleShape else RoundedCornerShape(6.dp))
                    .border(1.dp, Color(0x66FFFFFF), if (it.kind == "CHANNEL") CircleShape else RoundedCornerShape(6.dp))
                    .background(Color(0xFF202020)).clickable { open(it.kind, it.target) }
            ) {
                AsyncImage(it.image, it.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (it.kind != "CHANNEL" && it.title.isNotBlank()) Text(it.title, color = Color.White, fontSize = 10.sp, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, lineHeight = 12.sp,
                    modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0xAA000000)).padding(4.dp))
            }
        }
    }
    // info cards: teaser for a few seconds, then the (i) icon while controls are shown
    val active = e.cards.lastOrNull { position >= it.startMs }
    var open by remember(videoId) { mutableStateOf<VideoExtras.Card?>(null) }
    val teasing = active != null && position < active.startMs + active.teaserMs
    if (active != null && (teasing || controlsVisible)) Row(
        Modifier.align(Alignment.TopEnd).padding(top = 44.dp, end = 8.dp).clip(RoundedCornerShape(50)).background(Color(0x99000000))
            .clickable { open = active }.padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedVisibility(teasing, enter = fadeIn() + slideInHorizontally { it / 2 }, exit = fadeOut()) {
            Text(active.teaser.ifBlank { active.title }, color = Color.White, fontSize = 12.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp).padding(end = 6.dp))
        }
        Icon(Icons.Outlined.Info, "Info card", tint = Color.White, modifier = Modifier.size(18.dp))
    }
    open?.let { c ->
        Row(
            Modifier.align(Alignment.Center).padding(16.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xEE202020))
                .clickable { open = null; c.videoId?.let { open("VIDEO", it) } ?: c.url?.let { open("WEBSITE", it) } }.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(c.image, null, Modifier.size(96.dp, 54.dp).clip(RoundedCornerShape(6.dp)), contentScale = ContentScale.Crop)
            Spacer(Modifier.width(10.dp))
            Text(c.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 200.dp))
            Spacer(Modifier.width(6.dp))
            Text("✕", color = Color.White, modifier = Modifier.clickable { open = null }.padding(6.dp))
        }
    }
}
