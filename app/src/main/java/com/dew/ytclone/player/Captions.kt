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
