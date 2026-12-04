package com.dew.ytclone.player

import com.dew.ytclone.data.model.SubtitleOption
import com.dew.ytclone.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/** Downloads a YouTube caption track and turns it into timed cues (also used as transcript for Ask). */
object Captions {
    data class Cue(val startMs: Long, val endMs: Long, val text: String)

    private val cache = HashMap<String, List<Cue>>()
    private val trackCache = HashMap<String, List<SubtitleOption>>()

    /**
     * Caption tracks from the iOS player API: its timedtext links work without the web "PO token"
     * (web / NewPipe links now return empty files).
     */
    suspend fun tracks(videoId: String): List<SubtitleOption> = withContext(Dispatchers.IO) {
        synchronized(trackCache) { trackCache[videoId] }?.let { return@withContext it }
        val body = org.json.JSONObject().put("videoId", videoId).put("context", org.json.JSONObject().put("client", org.json.JSONObject()
            .put("clientName", "IOS").put("clientVersion", "20.10.4").put("deviceMake", "Apple").put("deviceModel", "iPhone16,2")
            .put("osName", "iPhone").put("osVersion", "18.3.2.22D82").put("hl", "en")))
        val txt = runCatching {
            Http.client.newCall(Request.Builder().url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                .header("User-Agent", "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)")
                .post(okhttp3.RequestBody.Companion.run { body.toString().toRequestBody(okhttp3.MediaType.Companion.run { "application/json".toMediaType() }) })
                .build()).execute().use { it.body?.string().orEmpty() }
        }.getOrDefault("")
        val arr = runCatching { org.json.JSONObject(txt).optJSONObject("captions")?.optJSONObject("playerCaptionsTracklistRenderer")?.optJSONArray("captionTracks") }.getOrNull()
        val out = (0 until (arr?.length() ?: 0)).mapNotNull { i ->
            val t = arr!!.optJSONObject(i) ?: return@mapNotNull null
            val name = t.optJSONObject("name")?.let { n -> n.optString("simpleText").ifBlank { n.optJSONArray("runs")?.optJSONObject(0)?.optString("text").orEmpty() } }.orEmpty()
            val asr = t.optString("kind") == "asr"
            SubtitleOption(t.optString("baseUrl"), t.optString("languageCode"), name.ifBlank { t.optString("languageCode") } + if (asr && !name.contains("auto", true)) " (auto-generated)" else "", asr, "text/xml")
        }.filter { it.url.isNotBlank() }.let { l ->
            // no English track: add an auto-translated English one first
            if (l.isNotEmpty() && l.none { it.languageTag.startsWith("en") })
                listOf(SubtitleOption(l.first().url + "&tlang=en", "en", "English (auto-translated)", true, "text/xml")) + l
            else l
        }
        if (out.isNotEmpty()) synchronized(trackCache) { trackCache[videoId] = out }
        out
    }

    suspend fun load(c: SubtitleOption): List<Cue> = withContext(Dispatchers.IO) {
        cache[c.url]?.let { return@withContext it }
        val srv1 = Regex("([?&])fmt=[^&]*").let { r ->
            if (r.containsMatchIn(c.url)) c.url.replace(r, "$1fmt=srv1") else c.url + "&fmt=srv1"
        }
        val cues = runCatching { parseSrv1(get(srv1)) }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: runCatching { parseVtt(get(c.url)) }.getOrDefault(emptyList())
        cache[c.url] = cues
        cues
    }

    private fun get(url: String): String =
        Http.client.newCall(Request.Builder().url(url).header("User-Agent", Http.UA).build()).execute().use { it.body?.string().orEmpty() }

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'").replace(Regex("<[^>]+>"), "").replace("\n", " ").trim()

    private fun parseSrv1(xml: String): List<Cue> {
        val out = ArrayList<Cue>()
        Regex("<text start=\"([\\d.]+)\"(?: dur=\"([\\d.]+)\")?[^>]*>(.*?)</text>", RegexOption.DOT_MATCHES_ALL).findAll(xml).forEach { m ->
            val st = (m.groupValues[1].toDouble() * 1000).toLong()
            val du = ((m.groupValues[2].toDoubleOrNull() ?: 2.0) * 1000).toLong()
            val t = unescape(unescape(m.groupValues[3]))
            if (t.isNotBlank()) out += Cue(st, st + du, t)
        }
        // never show two cues at once: cut each one at the next start
        return out.mapIndexed { i, c -> if (i + 1 < out.size && out[i + 1].startMs < c.endMs) c.copy(endMs = out[i + 1].startMs) else c }
    }

    private fun ts(s: String): Long {
        val p = s.trim().split(":")
        val sec = p.last().toDouble()
        val min = if (p.size >= 2) p[p.size - 2].toLong() else 0
        val hr = if (p.size >= 3) p[p.size - 3].toLong() else 0
        return ((hr * 3600 + min * 60) * 1000 + sec * 1000).toLong()
    }

    private fun parseVtt(vtt: String): List<Cue> {
        val out = ArrayList<Cue>()
        vtt.split(Regex("\\r?\\n\\r?\\n")).forEach { block ->
            val lines = block.lines()
            val i = lines.indexOfFirst { it.contains("-->") }
            if (i < 0) return@forEach
            val (a, b) = lines[i].split("-->").let { it[0] to it[1].trim().substringBefore(" ") }
            val text = unescape(lines.drop(i + 1).filter { it.isNotBlank() }.lastOrNull() ?: "")
            if (text.isNotBlank()) out += Cue(ts(a), ts(b), text)
        }
        return out
    }

    fun at(cues: List<Cue>, pos: Long): String? = cues.lastOrNull { it.startMs <= pos && pos < it.endMs }?.text

    /** Plain transcript text (for Ask about this video). */
    fun transcript(cues: List<Cue>): String = cues.joinToString(" ") { it.text }
}
