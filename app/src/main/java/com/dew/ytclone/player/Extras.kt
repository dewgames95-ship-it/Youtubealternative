package com.dew.ytclone.player

import android.content.Context
import com.dew.ytclone.App
import com.dew.ytclone.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import coil3.request.allowHardware
import coil3.toBitmap

/** SponsorBlock: community-marked sponsor / self-promo / "like & subscribe" parts, skipped automatically. */
object SponsorBlock {
    data class Segment(val startMs: Long, val endMs: Long, val category: String)

    suspend fun segments(videoId: String): List<Segment> = withContext(Dispatchers.IO) {
        runCatching {
            val cats = Uri.enc("[\"sponsor\",\"selfpromo\",\"interaction\"]")
            val body = Http.client.newCall(
                Request.Builder().url("https://sponsor.ajay.app/api/skipSegments?videoID=$videoId&categories=$cats")
                    .header("User-Agent", "YTClone").build()
            ).execute().use { if (it.code == 200) it.body?.string() else null } ?: return@runCatching emptyList()
            val a = JSONArray(body)
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                val seg = o.getJSONArray("segment")
                Segment((seg.getDouble(0) * 1000).toLong(), (seg.getDouble(1) * 1000).toLong(), o.optString("category"))
            }.filter { it.endMs - it.startMs > 1000 }
        }.getOrDefault(emptyList())
    }

    fun label(c: String) = when (c) { "sponsor" -> "sponsor"; "selfpromo" -> "self-promotion"; else -> "reminder" }
}

private object Uri { fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8") }

/** Return YouTube Dislike: estimated dislike count. */
object Dislikes {
    suspend fun count(videoId: String): Long? = withContext(Dispatchers.IO) {
        runCatching {
            Http.client.newCall(
                Request.Builder().url("https://returnyoutubedislikeapi.com/votes?videoId=$videoId").header("User-Agent", "YTClone").build()
            ).execute().use { r -> if (r.code == 200) JSONObject(r.body?.string().orEmpty()).optLong("dislikes", -1).takeIf { it >= 0 } else null }
        }.getOrNull()
    }
}

/** Remembers where each video was left (resume playback). */
object ResumeStore {
    private val sp by lazy { App.instance.getSharedPreferences("resume", Context.MODE_PRIVATE) }

    private val durs by lazy { App.instance.getSharedPreferences("resume_dur", Context.MODE_PRIVATE) }

    fun get(id: String): Long = sp.getLong(id, 0L)

    /** watched fraction for thumbnail progress lines (null = not started) */
    fun fraction(id: String): Float? {
        val p = sp.getLong(id, 0L); if (p <= 0) return if (durs.getLong(id, 0L) < 0) 1f else null
        val d = durs.getLong(id, 0L); return if (d > 0) (p.toFloat() / d).coerceIn(0.02f, 1f) else null
    }

    fun put(id: String, posMs: Long, durMs: Long) {
        // -1 marks "watched to the end" (full red line)
        if (durMs > 0) durs.edit().putLong(id, if (posMs > durMs - 20_000) -1L else durMs).apply()
        val e = sp.edit()
        // finished (or barely started) videos start from the beginning next time
        if (durMs <= 0 || posMs < 15_000 || posMs > durMs - 20_000) e.remove(id) else e.putLong(id, posMs)
        if (sp.all.size > 300) sp.all.keys.take(100).forEach { e.remove(it) }
        e.apply()
    }
}


/** Videos watched in this app (newest first), shown in You / History when YouTube's own history isn't available. */
object LocalHistory {
    private val sp by lazy { App.instance.getSharedPreferences("local_history", Context.MODE_PRIVATE) }
    private const val MAX = 200

    fun all(): List<com.dew.ytclone.data.model.VideoItem> = runCatching {
        val a = JSONArray(sp.getString("items", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            com.dew.ytclone.data.model.VideoItem(
                id = o.getString("id"), title = o.optString("title"), channelName = o.optString("ch"),
                channelId = o.optString("cid").ifBlank { null }, channelAvatar = o.optString("av").ifBlank { null },
                thumbnail = o.optString("th").ifBlank { "https://i.ytimg.com/vi/${o.getString("id")}/hqdefault.jpg" },
                duration = o.optString("du").ifBlank { null },
            )
        }
    }.getOrDefault(emptyList())

    fun add(v: com.dew.ytclone.data.model.VideoItem) {
        if (v.title.isBlank() || v.isShort) return
        val list = listOf(v) + all().filter { it.id != v.id }
        val a = JSONArray()
        list.take(MAX).forEach {
            a.put(JSONObject().put("id", it.id).put("title", it.title).put("ch", it.channelName)
                .put("cid", it.channelId ?: "").put("av", it.channelAvatar ?: "").put("th", it.thumbnail).put("du", it.duration ?: ""))
        }
        sp.edit().putString("items", a.toString()).apply()
    }

    fun clear() = sp.edit().remove("items").apply()
}

/** Ambient mode: a vivid average colour of the video thumbnail, used as a soft glow around the player. */
object Ambient {
    private val cache = HashMap<String, Int>()

    suspend fun color(ctx: Context, url: String): Int? {
        cache[url]?.let { return it }
        val req = coil3.request.ImageRequest.Builder(ctx).data(url).size(32, 18)
            .allowHardware(false).build()
        val img = (coil3.SingletonImageLoader.get(ctx).execute(req) as? coil3.request.SuccessResult)?.image ?: return null
        return withContext(Dispatchers.Default) {
            val bmp = img.toBitmap()
            var r = 0.0; var g = 0.0; var b = 0.0; var wSum = 0.0
            val hsv = FloatArray(3)
            for (y in 0 until bmp.height step 1) for (x in 0 until bmp.width step 1) {
                val p = bmp.getPixel(x, y)
                android.graphics.Color.colorToHSV(p, hsv)
                // favour colourful, bright pixels so the glow isn't muddy grey
                val w = hsv[1] * hsv[2] + 0.04
                r += android.graphics.Color.red(p) * w; g += android.graphics.Color.green(p) * w; b += android.graphics.Color.blue(p) * w; wSum += w
            }
            if (wSum <= 0) return@withContext null
            val c = android.graphics.Color.rgb((r / wSum).toInt(), (g / wSum).toInt(), (b / wSum).toInt())
            android.graphics.Color.colorToHSV(c, hsv)
            hsv[1] = (hsv[1] * 1.35f).coerceAtMost(0.9f); hsv[2] = hsv[2].coerceIn(0.45f, 0.85f)
            android.graphics.Color.HSVToColor(hsv).also { cache[url] = it }
        }
    }
}
