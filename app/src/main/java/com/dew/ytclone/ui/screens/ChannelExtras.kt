package com.dew.ytclone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dew.ytclone.data.innertube.InnerTube
import com.dew.ytclone.data.innertube.Parser
import com.dew.ytclone.ui.theme.YT
import org.json.JSONArray
import org.json.JSONObject

/** Channel About (description, links, more info) and Posts, straight from InnerTube. */
object ChannelExtras {
    data class Link(val title: String, val url: String)
    data class About(val description: String, val links: List<Link>, val url: String?, val country: String?,
                     val joined: String?, val views: String?, val videos: String?, val subs: String?)
    data class Post(val author: String, val avatar: String?, val time: String, val text: String, val images: List<String>,
                    val videoId: String?, val videoThumb: String?, val likes: String, val comments: String)

    private val aboutCache = HashMap<String, About>()

    private fun findAll(n: Any?, key: String, out: MutableList<JSONObject> = mutableListOf()): MutableList<JSONObject> {
        when (n) {
            is JSONObject -> { n.optJSONObject(key)?.let { out += it }; for (k in n.keys()) if (k != key) findAll(n.opt(k), key, out) }
            is JSONArray -> for (i in 0 until n.length()) findAll(n.opt(i), key, out)
        }
        return out
    }
    private fun s(o: Any?): String? = when (o) {
        is String -> o; is JSONObject -> o.optString("content").ifBlank { Parser.text(o) }; else -> null
    }?.ifBlank { null }

    suspend fun about(channelId: String): About? {
        aboutCache[channelId]?.let { return it }
        return runCatching {
            val ch = InnerTube.browse(channelId)
            val tok = findAll(ch, "showEngagementPanelEndpoint").firstNotNullOfOrNull {
                Parser.findObject(it, "continuationCommand")?.optString("token")?.ifBlank { null }
            } ?: return null
            val a = Parser.findObject(InnerTube.browseContinuation(tok), "aboutChannelViewModel") ?: return null
            val links = findAll(a.optJSONArray("links"), "channelExternalLinkViewModel").map { l ->
                val u = s(l.opt("link")).orEmpty()
                Link(s(l.opt("title")).orEmpty(), if (u.startsWith("http")) u else "https://$u")
            }
            About(a.optString("description"), links, a.optString("canonicalChannelUrl").ifBlank { null },
                s(a.opt("country")), s(a.opt("joinedDateText")), s(a.opt("viewCountText")), s(a.opt("videoCountText")),
                s(a.opt("subscriberCountText"))).also { aboutCache[channelId] = it }
        }.getOrNull()
    }

    /** Returns posts + continuation token. */
    suspend fun posts(channelId: String, next: String?): Pair<List<Post>, String?> = runCatching {
        val j = if (next != null) InnerTube.browseContinuation(next) else InnerTube.browse(channelId, "EgVwb3N0c_IGBAoCSgA%3D")
        val posts = findAll(j, "backstagePostRenderer").map { p ->
            val att = p.optJSONObject("backstageAttachment")
            val imgs = att?.let { a ->
                findAll(a, "backstageImageRenderer").mapNotNull { Parser.thumb(it.opt("image")) }
            }.orEmpty()
            val vid = att?.let { Parser.findObject(it, "videoRenderer") }
            Post(Parser.text(p.opt("authorText")), Parser.thumb(p.opt("authorThumbnail"))?.let { if (it.startsWith("//")) "https:$it" else it },
                Parser.text(p.opt("publishedTimeText")), Parser.text(p.opt("contentText")), imgs,
                vid?.optString("videoId")?.ifBlank { null }, vid?.let { Parser.thumb(it.opt("thumbnail")) },
                Parser.text(p.opt("voteCount")), Parser.findObject(p.optJSONObject("actionButtons"), "replyButton")
                    ?.let { Parser.text(Parser.findObject(it, "buttonRenderer")?.opt("text")) }.orEmpty())
        }
        val tok = findAll(j, "continuationItemRenderer").lastOrNull()
            ?.let { Parser.findObject(it, "continuationCommand")?.optString("token")?.ifBlank { null } }
        posts to tok
    }.getOrDefault(emptyList<Post>() to null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelAboutSheet(channelId: String, name: String, fallback: String?, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var a by remember { mutableStateOf<ChannelExtras.About?>(null) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(channelId) { a = ChannelExtras.about(channelId); loading = false }
    fun open(u: String) = runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = YT.Bg) {
        Column(Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(name, color = YT.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            if (loading) { CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).size(28.dp), color = YT.Text); return@Column }
            Text("Description", color = YT.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(a?.description?.ifBlank { null } ?: fallback ?: "No description", color = YT.Text, fontSize = 14.sp, lineHeight = 20.sp)
            a?.links?.takeIf { it.isNotEmpty() }?.let { ls ->
                Spacer(Modifier.height(20.dp)); Text("Links", color = YT.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                ls.forEach { l ->
                    Row(Modifier.fillMaxWidth().clickable { open(l.url) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Link, null, tint = YT.Text, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(16.dp))
                        Column {
                            Text(l.title, color = YT.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(l.url.removePrefix("https://"), color = YT.Blue, fontSize = 13.sp, maxLines = 1)
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp)); Text("More info", color = YT.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            @Composable fun row(i: ImageVector, t: String?, click: (() -> Unit)? = null) = t?.let {
                Row(Modifier.fillMaxWidth().then(if (click != null) Modifier.clickable { click() } else Modifier).padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(i, null, tint = YT.Text, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(16.dp))
                    Text(it, color = YT.Text, fontSize = 14.sp)
                }
            }
            val url = a?.url ?: "https://www.youtube.com/channel/$channelId"
            row(Icons.Outlined.Language, url.removePrefix("http://").removePrefix("https://")) {
                ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND)
                    .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, url), "Share channel"))
            }
            row(Icons.Outlined.Public, a?.country)
            row(Icons.Outlined.Info, a?.joined)
            row(Icons.Outlined.Person, a?.subs)
            row(Icons.Outlined.PlayCircle, a?.videos)
            row(Icons.Outlined.TrendingUp, a?.views)
        }
    }
}

@Composable
fun PostCard(p: ChannelExtras.Post, onVideo: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(YT.Chip.copy(alpha = 0.35f)).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(p.avatar, null, Modifier.size(32.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            Spacer(Modifier.width(8.dp))
            Text(p.author, color = YT.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text("  ${p.time}", color = YT.TextSecondary, fontSize = 12.sp)
        }
        if (p.text.isNotBlank()) Text(p.text, color = YT.Text, fontSize = 14.sp, lineHeight = 20.sp, maxLines = 8,
            modifier = Modifier.padding(top = 8.dp))
        p.images.firstOrNull()?.let {
            AsyncImage(it, null, Modifier.padding(top = 8.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
        }
        p.videoId?.let { id ->
            AsyncImage(p.videoThumb, null, Modifier.padding(top = 8.dp).fillMaxWidth().aspectRatio(16 / 9f).clip(RoundedCornerShape(10.dp))
                .clickable { onVideo(id) }, contentScale = ContentScale.Crop)
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.ThumbUp, null, tint = YT.Text, modifier = Modifier.size(18.dp))
            Text(" ${p.likes}", color = YT.TextSecondary, fontSize = 12.sp)
            Spacer(Modifier.width(18.dp))
            Icon(Icons.Outlined.ThumbDown, null, tint = YT.Text, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(18.dp))
            Icon(Icons.Outlined.ChatBubbleOutline, null, tint = YT.Text, modifier = Modifier.size(18.dp))
            Text(" ${p.comments}", color = YT.TextSecondary, fontSize = 12.sp)
        }
    }
}
