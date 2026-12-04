package com.dew.ytclone.player

import android.content.Context
import com.dew.ytclone.App
import com.dew.ytclone.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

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

    fun get(id: String): Long = sp.getLong(id, 0L)

    fun put(id: String, posMs: Long, durMs: Long) {
        val e = sp.edit()
        // finished (or barely started) videos start from the beginning next time
        if (durMs <= 0 || posMs < 15_000 || posMs > durMs - 20_000) e.remove(id) else e.putLong(id, posMs)
        if (sp.all.size > 300) sp.all.keys.take(100).forEach { e.remove(it) }
        e.apply()
    }
}
