package com.dew.ytclone.player

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dew.ytclone.data.Prefs
import com.dew.ytclone.data.model.StreamDetails
import com.dew.ytclone.data.net.Http
import com.dew.ytclone.ui.theme.YT
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * "Ask about this video" with Gemini. Uses the user's own Gemini API key (free from Google AI Studio,
 * stored only on the phone); without a key, questions open in the Gemini app on the user's own account.
 */
object Gemini {
    /** Answer + the model that produced it. */
    data class Answer(val text: String, val model: String)

    private val sp by lazy { com.dew.ytclone.App.instance.getSharedPreferences("gemini", android.content.Context.MODE_PRIVATE) }
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta"
    private val fallbackModels = listOf("gemini-flash-latest", "gemini-flash-lite-latest", "gemini-pro-latest")

    /** Quota day = Google's reset day (midnight Pacific time). */
    private fun today(): String = java.time.LocalDate.now(java.time.ZoneId.of("America/Los_Angeles")).toString()

    /** Local time when the daily quota resets, e.g. "1:30 PM". */
    fun resetTime(): String {
        val pt = java.time.ZoneId.of("America/Los_Angeles")
        val next = java.time.LocalDate.now(pt).plusDays(1).atStartOfDay(pt).withZoneSameInstant(java.time.ZoneId.systemDefault())
        return next.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))
    }

    /** Approx. free-tier requests/day (Google changes these; exact numbers: aistudio.google.com/rate-limit). */
    fun dailyAllowance(model: String): Int = when {
        "flash-lite" in model -> 1000
        "flash" in model -> 250
        "pro" in model -> 100
        else -> 200
    }
    fun leftToday(model: String): Int = (dailyAllowance(model) - usedToday(model)).coerceAtLeast(0)

    /** requests this app sent today with [model] */
    fun usedToday(model: String): Int = sp.getInt("used:${today()}:$model", 0)
    fun usedTodayTotal(): Int = sp.all.filterKeys { it.startsWith("used:${today()}:") }.values.sumOf { (it as? Int) ?: 0 }
    private fun countUse(model: String) { sp.edit().putInt("used:${today()}:$model", usedToday(model) + 1).apply() }

    /** model status: "ok", "busy" (try later), "limit" (daily quota used up), "gone" */
    fun status(model: String): String {
        val now = System.currentTimeMillis()
        return when {
            sp.getString("limit:$model", null) == today() -> "limit"
            sp.getLong("busy:$model", 0) > now -> "busy"
            sp.getLong("gone:$model", 0) > now -> "gone"
            else -> "ok"
        }
    }

    /** Best text models first: newest Pro, then Flash, then Flash-Lite (refreshed from Google once a day). */
    suspend fun models(key: String): List<String> = withContext(Dispatchers.IO) {
        val cached = sp.getString("models", null)
        if (cached != null && System.currentTimeMillis() - sp.getLong("modelsAt", 0) < 24 * 3600_000L)
            return@withContext cached.split(',').filter { it.isNotBlank() }
        val names = runCatching {
            val req = Request.Builder().url("$BASE/models?pageSize=300").header("x-goog-api-key", key).build()
            val j = JSONObject(Http.client.newCall(req).execute().use { it.body?.string().orEmpty() })
            val arr = j.getJSONArray("models")
            (0 until arr.length()).map { arr.getJSONObject(it) }.filter { m ->
                val methods = m.optJSONArray("supportedGenerationMethods")
                methods != null && (0 until methods.length()).any { methods.getString(it) == "generateContent" }
            }.map { it.getString("name").removePrefix("models/") }
        }.getOrDefault(emptyList())
        val rx = Regex("""^gemini-(\d+(?:\.\d+)?)-(pro|flash|flash-lite)(-preview)?$""")
        fun tier(t: String) = when (t) { "pro" -> 0; "flash" -> 1; else -> 2 }
        val numbered = names.mapNotNull { n -> rx.find(n)?.let { m -> Triple(n, m.groupValues[1].toDouble(), m.groupValues[2] to m.groupValues[3].isNotEmpty()) } }
            .sortedWith(compareBy<Triple<String, Double, Pair<String, Boolean>>>({ tier(it.third.first) }, { -it.second }, { if (it.third.second) 1 else 0 }))
            .map { it.first }
        // per tier: two newest numbered models, then the "-latest" alias
        val ordered = buildList {
            listOf("pro", "flash", "flash-lite").forEach { t ->
                addAll(numbered.filter { rx.find(it)?.groupValues?.get(2) == t }.take(2))
                val alias = "gemini-$t-latest"; if (alias in names || names.isEmpty()) add(alias)
            }
        }.distinct().ifEmpty { fallbackModels }
        sp.edit().putString("models", ordered.joinToString(",")).putLong("modelsAt", System.currentTimeMillis()).apply()
        ordered
    }

    suspend fun ask(key: String, videoId: String, d: StreamDetails?, history: List<Pair<String, String>>, question: String): Answer =
        withContext(Dispatchers.IO) {
            // transcript (cheap) when captions exist, else let Gemini watch the YouTube video itself
            val tr = runCatching {
                kotlinx.coroutines.withTimeoutOrNull(12_000) {
                    val all = Captions.tracks(videoId).ifEmpty { d?.subtitles.orEmpty() }
                    val c = all.firstOrNull { it.languageTag.startsWith("en") } ?: all.firstOrNull()
                    c?.let { Captions.transcript(Captions.load(it)) }
                }
            }.getOrNull()?.take(120_000)
            val context = buildString {
                append("You answer questions about a YouTube video. Be concise and use the user's language.\n")
                d?.let { append("Title: ${it.title}\nChannel: ${it.channelName}\nDescription: ${it.description.take(4000)}\n") }
                if (!tr.isNullOrBlank()) append("Transcript: $tr\n")
            }
            val contents = JSONArray()
            val firstParts = JSONArray()
            if (tr.isNullOrBlank()) firstParts.put(JSONObject().put("file_data", JSONObject().put("file_uri", "https://www.youtube.com/watch?v=$videoId")))
            firstParts.put(JSONObject().put("text", context))
            contents.put(JSONObject().put("role", "user").put("parts", firstParts))
            contents.put(JSONObject().put("role", "model").put("parts", JSONArray().put(JSONObject().put("text", "OK, ask me about the video."))))
            history.forEach { (q, a) ->
                contents.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", q))))
                contents.put(JSONObject().put("role", "model").put("parts", JSONArray().put(JSONObject().put("text", a))))
            }
            contents.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", question))))
            val body = JSONObject().put("contents", contents).toString()
            val client = Http.client.newBuilder().readTimeout(50, java.util.concurrent.TimeUnit.SECONDS).callTimeout(60, java.util.concurrent.TimeUnit.SECONDS).build()

            val all = models(key)
            // usable models first; if everything is marked, still try them (marks can be stale)
            val order = all.filter { status(it) == "ok" } + all.filter { status(it) == "busy" }
            var lastErr = "All models are busy or out of quota today. Try again after ${resetTime()}."
            for (m in order.take(8)) {
                val req = Request.Builder().url("$BASE/models/$m:generateContent").header("x-goog-api-key", key)
                    .post(body.toRequestBody("application/json".toMediaType())).build()
                val (code, text) = runCatching { client.newCall(req).execute().use { it.code to it.body?.string().orEmpty() } }
                    .getOrElse { lastErr = "Network error: ${it.message}"; continue }
                val j = runCatching { JSONObject(text) }.getOrNull()
                val err = j?.optJSONObject("error")
                when {
                    code == 200 -> {
                        countUse(m)
                        val parts = j?.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                        val ans = (0 until (parts?.length() ?: 0)).joinToString("") { parts!!.getJSONObject(it).optString("text") }
                        if (ans.isNotBlank()) return@withContext Answer(ans, m)
                        lastErr = "Empty answer from $m"
                    }
                    code == 429 -> {
                        // per-day quota gone -> skip this model until the reset; per-minute -> skip for a minute
                        val daily = text.contains("PerDay")
                        if (daily) sp.edit().putString("limit:$m", today()).apply()
                        else sp.edit().putLong("busy:$m", System.currentTimeMillis() + 60_000).apply()
                        lastErr = "Quota reached on $m"
                    }
                    code == 503 || code == 500 || code == 502 -> {
                        sp.edit().putLong("busy:$m", System.currentTimeMillis() + 120_000).apply(); lastErr = "$m is busy"
                    }
                    code == 404 || code == 400 && text.contains("not supported", true) -> {
                        sp.edit().putLong("gone:$m", System.currentTimeMillis() + 7 * 24 * 3600_000L).remove("modelsAt").apply(); lastErr = "$m unavailable"
                    }
                    code == 401 || code == 403 -> error("API key rejected (${err?.optString("message")?.take(120)})")
                    else -> lastErr = err?.optString("message")?.take(160) ?: "Error $code"
                }
            }
            error(lastErr)
        }

    /** Open the question in the Gemini app (user's Google account / AI Pro quota). */
    fun openApp(ctx: android.content.Context, videoId: String, question: String) {
        val text = "$question\nhttps://www.youtube.com/watch?v=$videoId"
        val app = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            .setPackage("com.google.android.apps.bard").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(app) }.onFailure {
            runCatching {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://gemini.google.com/app?q=" + Uri.encode(text))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}

private val suggestions = listOf(
    Icons.AutoMirrored.Rounded.Notes to "Summarise the video",
    Icons.Outlined.SmartDisplay to "Recommend related content",
    Icons.Outlined.HelpOutline to "What are the key points?",
    Icons.Outlined.HelpOutline to "Explain this video simply",
)

@Composable
fun AskPanel(videoId: String, d: StreamDetails?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf(Prefs.geminiKey) }
    var keyInput by remember { mutableStateOf("") }
    // question, answer (null = loading), model that answered (null = error)
    val chat = remember(videoId) { mutableStateListOf<Triple<String, String?, String?>>() }
    var input by remember { mutableStateOf("") }
    val list = rememberLazyListState()

    fun send(q: String) {
        if (q.isBlank()) return
        if (key.isBlank()) { Gemini.openApp(ctx, videoId, q); return }
        input = ""
        val history = chat.mapNotNull { (a, b, m) -> if (b != null && m != null) a to b else null }
        chat.add(Triple(q, null, null))
        val idx = chat.lastIndex
        scope.launch {
            val r = runCatching { kotlinx.coroutines.withTimeout(110_000) { Gemini.ask(key, videoId, d, history, q) } }
            if (idx < chat.size) chat[idx] = r.fold({ Triple(q, it.text, it.model) }, { Triple(q, "⚠️ " + (if (it is kotlinx.coroutines.TimeoutCancellationException) "Took too long. Check internet and try again." else it.message ?: "Error"), null) })
            list.animateScrollToItem(chat.size + 1)
        }
    }

    Column(Modifier.fillMaxSize()) {
        PanelHeader("Ask about this video", onClose)
        HorizontalDivider(color = Color(0xFF3F3F3F))
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF1F1F1F))
                    .clickable { Gemini.openApp(ctx, videoId, "") }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    coil3.compose.AsyncImage("https://i.ytimg.com/vi/$videoId/mqdefault.jpg", null,
                        Modifier.size(96.dp, 54.dp).clip(RoundedCornerShape(8.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d?.title ?: "This video", fontSize = 14.sp, color = YT.Text, fontWeight = FontWeight.Medium, maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text((d?.channelName?.plus(" · ") ?: "") + "youtube.com", fontSize = 12.sp, color = YT.TextSecondary, maxLines = 1)
                    }
                }
            }
            if (chat.isEmpty()) items(suggestions) { (icon, text) -> Suggestion(icon, text) { send(text) } }
            items(chat.size) { i ->
                val (q, a, model) = chat[i]
                Column(Modifier.fillMaxWidth()) {
                    Text(q, fontSize = 15.sp, color = YT.Text, modifier = Modifier.align(Alignment.End)
                        .clip(RoundedCornerShape(18.dp)).background(Color(0xFF303030)).padding(horizontal = 14.dp, vertical = 10.dp))
                    Spacer(Modifier.height(10.dp))
                    if (a == null) Text("Thinking…", fontSize = 15.sp, color = YT.TextSecondary)
                    else {
                        Text(a.replace("**", ""), fontSize = 15.sp, color = YT.Text, lineHeight = 22.sp)
                        if (model != null) {
                            Spacer(Modifier.height(8.dp))
                            Text("✦ $model · ${Gemini.leftToday(model)} of ~${Gemini.dailyAllowance(model)} requests left today · resets ${Gemini.resetTime()}",
                                fontSize = 12.sp, color = YT.TextSecondary, lineHeight = 16.sp,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF1F1F1F)).padding(horizontal = 10.dp, vertical = 5.dp))
                        }
                    }
                }
            }
            if (key.isBlank()) item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF1F1F1F)).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Key, null, tint = YT.Text, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Answer here in the app", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = YT.Text)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Paste a free Gemini API key from aistudio.google.com/apikey (same Google account). Without a key, questions open in the Gemini app.",
                        fontSize = 13.sp, color = YT.TextSecondary, lineHeight = 18.sp)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        keyInput, { keyInput = it }, singleLine = true, placeholder = { Text("API key") },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = YT.Text, unfocusedBorderColor = Color(0xFF5F5F5F), cursorColor = YT.Text),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row {
                        TextButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
                            Text("Get key", color = YT.Blue)
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton({ if (keyInput.isNotBlank()) { Prefs.geminiKey = keyInput; key = Prefs.geminiKey } }) { Text("Save", color = YT.Blue) }
                    }
                }
            }
        }
        Text(if (key.isBlank()) "AI can make mistakes, so double-check it."
            else "Auto model · ${Gemini.usedTodayTotal()} sent today · AI can make mistakes", fontSize = 13.sp, color = YT.TextSecondary,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 6.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextField(
                input, { input = it }, placeholder = { Text("Ask a question…", fontSize = 17.sp) }, singleLine = true,
                shape = RoundedCornerShape(50), modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send(input) }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color(0xFF272727), unfocusedContainerColor = Color(0xFF272727),
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = YT.Text,
                ),
            )
            IconButton(onClick = { send(input) }) { Icon(Icons.AutoMirrored.Outlined.Send, "Send", tint = YT.Text, modifier = Modifier.size(28.dp)) }
        }
        Box(
            Modifier.align(Alignment.CenterHorizontally).navigationBarsPadding().padding(vertical = 10.dp)
                .clip(RoundedCornerShape(50)).border(1.dp, Color(0xFF5F5F5F), RoundedCornerShape(50))
                .clickable { Gemini.openApp(ctx, videoId, input.ifBlank { "Summarise this video" }) }
                .padding(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ask ", fontSize = 15.sp, color = YT.Text)
                Text("✦", fontSize = 16.sp, color = Color(0xFF8AB4F8))
                Text(" Gemini", fontSize = 15.sp, color = YT.Text)
            }
        }
    }
}

@Composable
private fun Suggestion(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Color(0xFF3F3F3F), RoundedCornerShape(16.dp))
            .background(Color(0xFF181818)).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = YT.Text, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(18.dp))
        Text(text, fontSize = 17.sp, color = YT.Text)
    }
}
