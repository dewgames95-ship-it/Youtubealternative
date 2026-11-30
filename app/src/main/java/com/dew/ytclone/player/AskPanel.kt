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
    private val models = listOf("gemini-flash-latest", "gemini-2.5-flash")

    suspend fun ask(key: String, videoId: String, d: StreamDetails?, history: List<Pair<String, String>>, question: String): String =
        withContext(Dispatchers.IO) {
            // transcript (cheap) when captions exist, else let Gemini watch the YouTube video itself
            val tr = runCatching {
                val c = d?.subtitles?.let { s -> s.firstOrNull { it.languageTag.startsWith("en") } ?: s.firstOrNull() }
                c?.let { Captions.transcript(Captions.load(it)) }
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
            var lastErr = "No answer"
            for (m in models) {
                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent")
                    .header("x-goog-api-key", key)
                    .post(body.toRequestBody("application/json".toMediaType())).build()
                val (code, text) = Http.client.newBuilder().readTimeout(120, java.util.concurrent.TimeUnit.SECONDS).build()
                    .newCall(req).execute().use { it.code to it.body?.string().orEmpty() }
                if (code == 404) { lastErr = "Model $m not found"; continue }
                val j = runCatching { JSONObject(text) }.getOrNull()
                if (code != 200) error(j?.optJSONObject("error")?.optString("message") ?: "Error $code")
                val parts = j?.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                return@withContext (0 until (parts?.length() ?: 0)).joinToString("") { parts!!.getJSONObject(it).optString("text") }
                    .ifBlank { "No answer" }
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
    val chat = remember(videoId) { mutableStateListOf<Pair<String, String?>>() } // question to answer (null = loading)
    var input by remember { mutableStateOf("") }
    val list = rememberLazyListState()

    fun send(q: String) {
        if (q.isBlank()) return
        if (key.isBlank()) { Gemini.openApp(ctx, videoId, q); return }
        input = ""
        val history = chat.mapNotNull { (a, b) -> b?.let { a to it } }
        chat.add(q to null)
        val idx = chat.lastIndex
        scope.launch {
            val ans = runCatching { Gemini.ask(key, videoId, d, history, q) }.getOrElse { "⚠️ " + (it.message ?: "Error") }
            if (idx < chat.size) chat[idx] = q to ans
            list.animateScrollToItem(chat.size + 1)
        }
    }

    Column(Modifier.fillMaxSize()) {
        PanelHeader("Ask about this video", onClose)
        HorizontalDivider(color = Color(0xFF3F3F3F))
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (chat.isEmpty()) items(suggestions) { (icon, text) -> Suggestion(icon, text) { send(text) } }
            items(chat.size) { i ->
                val (q, a) = chat[i]
                Column(Modifier.fillMaxWidth()) {
                    Text(q, fontSize = 15.sp, color = YT.Text, modifier = Modifier.align(Alignment.End)
                        .clip(RoundedCornerShape(18.dp)).background(Color(0xFF303030)).padding(horizontal = 14.dp, vertical = 10.dp))
                    Spacer(Modifier.height(10.dp))
                    if (a == null) Text("Thinking…", fontSize = 15.sp, color = YT.TextSecondary)
                    else Text(a.replace("**", ""), fontSize = 15.sp, color = YT.Text, lineHeight = 22.sp)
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
        Text("AI can make mistakes, so double-check it.", fontSize = 13.sp, color = YT.TextSecondary,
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
