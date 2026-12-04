package com.dew.ytclone.data

import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.data.innertube.InnerTube
import com.dew.ytclone.data.innertube.Parser
import com.dew.ytclone.data.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

/**
 * Single entry point for all YouTube data.
 * Signed-in, personal feeds -> InnerTube with cookies. Playback/search/comments/channels -> NewPipeExtractor.
 * All functions are suspend + run on IO; they throw on network errors (UI shows retry).
 */
object Repository {
    private val yt get() = ServiceList.YouTube

    // ---------- Personal feeds (InnerTube) ----------
    private suspend fun browsePaged(browseId: String, params: String? = null, cont: Any? = null): Paged<FeedItem> {
        val json = if (cont is String) InnerTube.browseContinuation(cont) else InnerTube.browse(browseId, params)
        val p = Parser().parse(json.opt("onResponseReceivedActions") ?: json.opt("contents") ?: json)
        if (cont == null && p.items.isEmpty()) {
            // some responses place items outside "contents"
            val all = Parser().parse(json); return Paged(all.items, all.continuation)
        }
        return Paged(p.items, p.continuation)
    }

    /** Home feed. Signed in = personal recommendations; else popular videos via search. */
    suspend fun home(next: Any? = null): Paged<FeedItem> {
        if (AuthStore.loggedIn.value) {
            val r = runCatching { browsePaged("FEwhat_to_watch", cont = next) }.getOrNull()?.let { videosOnly(it) }
            if (r != null && (r.items.isNotEmpty() || next != null)) return r
        }
        val r = search("trending india", next.takeIf { it is Page })
        return r.copy(items = r.items.filter { it is FeedItem.Video || it is FeedItem.ShortsShelf })
    }

    suspend fun subscriptionsFeed(next: Any? = null) = videosOnly(browsePaged("FEsubscriptions", cont = next))

    /** Home/Subs show only videos + Shorts shelves (no Mixes / playlists / channel cards), like the YouTube app. */
    private fun videosOnly(p: Paged<FeedItem>) = p.copy(items = p.items.filter {
        (it is FeedItem.Video && !it.video.title.startsWith("Mix - ")) || it is FeedItem.ShortsShelf
    })

    /** "2 days ago" style relative time. */
    fun ago(t: java.time.Instant): String {
        val s = java.time.Duration.between(t, java.time.Instant.now()).seconds.coerceAtLeast(0)
        fun f(n: Long, u: String) = "$n $u${if (n == 1L) "" else "s"} ago"
        return when {
            s < 60 -> "just now"
            s < 3600 -> f(s / 60, "minute")
            s < 86400 -> f(s / 3600, "hour")
            s < 7 * 86400 -> f(s / 86400, "day")
            s < 30 * 86400 -> f(s / (7 * 86400), "week")
            s < 365 * 86400 -> f(s / (30 * 86400), "month")
            else -> f(s / (365 * 86400), "year")
        }
    }
    suspend fun history(next: Any? = null) = browsePaged("FEhistory", cont = next)
    suspend fun watchLater(next: Any? = null) = browsePaged("VLWL", cont = next).also { p ->
        p.items.forEach { (it as? FeedItem.Video)?.video?.id?.let { id -> if (id !in watchLaterIds) watchLaterIds += id } }
    }
    suspend fun likedVideos(next: Any? = null) = browsePaged("VLLL", cont = next)
    suspend fun libraryPlaylists(next: Any? = null) = browsePaged("FEplaylist_aggregation", cont = next)
    suspend fun subscribedChannels(next: Any? = null) = browsePaged("FEchannels", cont = next)
    /** "You" tab data (history shelf, playlists...) */
    suspend fun you(): Paged<FeedItem> = browsePaged("FElibrary")

    suspend fun notifications(next: Any? = null): Paged<NotificationItem> =
        Parser.notifications(InnerTube.notifications(next as? String))

    suspend fun account(): AccountInfo? = runCatching {
        val j = InnerTube.accountMenu()
        val h = Parser.findObject(j, "activeAccountHeaderRenderer") ?: return null
        AccountInfo(
            name = Parser.text(h.opt("accountName")),
            handle = Parser.text(h.opt("channelHandle")).ifEmpty { null },
            avatar = Parser.thumb(h.opt("accountPhoto")),
        )
    }.getOrNull()

    /** Subscribed channels for the top avatar strip in the Subscriptions tab (from the guide). */
    suspend fun guideSubscriptions(): List<ChannelItem> = runCatching {
        val j = InnerTube.guide()
        val out = mutableListOf<ChannelItem>()
        fun w(n: Any?) {
            when (n) {
                is org.json.JSONArray -> for (i in 0 until n.length()) w(n.opt(i))
                is JSONObject -> {
                    n.optJSONObject("guideEntryRenderer")?.let { e ->
                        val id = Parser.findObject(e.optJSONObject("navigationEndpoint"), "browseEndpoint")?.optString("browseId")
                        if (id != null && id.startsWith("UC")) {
                            out += ChannelItem(id, Parser.text(e.opt("formattedTitle")).ifEmpty { e.optString("title") },
                                Parser.thumb(e.opt("thumbnail")), hasNew = e.optString("presentationStyle").contains("NEW_CONTENT"))
                        }
                    }
                    for (k in n.keys()) w(n.opt(k))
                }
            }
        }
        w(j); out.distinctBy { it.id }
    }.getOrDefault(emptyList())

    // ---------- Actions (need login) ----------
    suspend fun like(id: String) = runCatching { InnerTube.like(id) }.isSuccess
    suspend fun dislike(id: String) = runCatching { InnerTube.dislike(id) }.isSuccess
    suspend fun removeLike(id: String) = runCatching { InnerTube.removeLike(id) }.isSuccess
    suspend fun subscribe(channelId: String) = runCatching { InnerTube.subscribe(channelId) }.isSuccess
    suspend fun unsubscribe(channelId: String) = runCatching { InnerTube.unsubscribe(channelId) }.isSuccess
    /** Videos known to be in Watch later (from the WL list + this session's adds). */
    val watchLaterIds = androidx.compose.runtime.mutableStateListOf<String>()
    suspend fun addToWatchLater(id: String) = runCatching { InnerTube.addToWatchLater(id) }
        .map { it.optString("status") != "STATUS_FAILED" }.getOrDefault(false).also { if (it && id !in watchLaterIds) watchLaterIds += id }
    /** User playlists for "Save to playlist": id, title, already contains the video. */
    suspend fun playlistsFor(videoId: String): List<Triple<String, String, Boolean>> = runCatching {
        val j = InnerTube.post("playlist/get_add_to_playlist", JSONObject().put("videoIds", org.json.JSONArray().put(videoId)))
        val out = mutableListOf<Triple<String, String, Boolean>>()
        fun w(n: Any?) {
            when (n) {
                is org.json.JSONArray -> for (i in 0 until n.length()) w(n.opt(i))
                is JSONObject -> {
                    n.optJSONObject("playlistAddToOptionRenderer")?.let { r ->
                        out += Triple(r.optString("playlistId"), Parser.text(r.opt("title")), r.optString("containsSelectedVideos") == "ALL")
                    }
                    // newer layout
                    n.optJSONObject("listItemViewModel")?.let { r ->
                        val pid = Parser.findObject(r, "addToPlaylistServiceEndpoint")?.optString("playlistId")
                            ?: Regex("\"playlistId\":\"([^\"]+)\"").find(r.toString())?.groupValues?.get(1)
                        val t = r.optJSONObject("title")?.optString("content").orEmpty()
                        if (pid != null && t.isNotBlank()) out += Triple(pid, t, r.toString().contains("CHECK_BOX_FILLED") || r.toString().contains("\"isSelected\":true"))
                    }
                    if (!n.has("playlistAddToOptionRenderer")) for (k in n.keys()) w(n.opt(k))
                }
            }
        }
        w(j); out.distinctBy { it.first }
    }.getOrDefault(emptyList())

    suspend fun editPlaylist(playlistId: String, videoId: String, add: Boolean) = runCatching {
        InnerTube.post("browse/edit_playlist", JSONObject().put("playlistId", playlistId).put("actions", org.json.JSONArray().put(
            if (add) JSONObject().put("addedVideoId", videoId).put("action", "ACTION_ADD_VIDEO")
            else JSONObject().put("removedVideoId", videoId).put("action", "ACTION_REMOVE_VIDEO_BY_VIDEO_ID"))))
    }.isSuccess

    suspend fun removeFromWatchLater(id: String) = runCatching { InnerTube.removeFromWatchLater(id) }
        .map { it.optString("status") != "STATUS_FAILED" }.getOrDefault(false).also { if (it) watchLaterIds.remove(id) }

    /** Bell options (All / Personalized / None) per video's channel: label, params, selected. */
    val notifOptions = java.util.concurrent.ConcurrentHashMap<String, List<Triple<String, String, Boolean>>>()

    private fun notificationOptions(j: JSONObject): List<Triple<String, String, Boolean>> {
        val out = mutableListOf<Triple<String, String, Boolean>>()
        fun w(n: Any?) {
            when (n) {
                is org.json.JSONArray -> for (i in 0 until n.length()) w(n.opt(i))
                is JSONObject -> {
                    val item = n.optJSONObject("menuServiceItemRenderer") ?: n.optJSONObject("listItemViewModel")
                    val ep = item?.let { Parser.findObject(it, "modifyChannelNotificationPreferenceEndpoint") }
                    if (item != null && ep != null) {
                        val label = Parser.text(item.opt("text")).ifEmpty { item.optJSONObject("title")?.optString("content").orEmpty() }
                        if (label.isNotBlank()) out += Triple(label, ep.optString("params"), item.optBoolean("isSelected", false))
                    } else for (k in n.keys()) w(n.opt(k))
                }
            }
        }
        w(j); return out.distinctBy { it.first }
    }

    suspend fun setNotification(params: String) =
        runCatching { InnerTube.post("notification/modify_channel_preference", JSONObject().put("params", params)) }.isSuccess

    /** Like / subscribe state of a video for the signed-in user. */
    suspend fun watchState(videoId: String): Pair<Boolean, Boolean> = runCatching {
        val j = InnerTube.next(videoId)
        val s = j.toString()
        notifOptions[videoId] = notificationOptions(j)
        val liked = Regex("\"likeStatus\":\"LIKE\"").containsMatchIn(s)
        val subscribed = Parser.findObject(j, "subscribeButtonRenderer")?.optBoolean("subscribed")
            ?: Regex("\"subscribed\":true").containsMatchIn(s)
        liked to subscribed
    }.getOrDefault(false to false)

    // ---------- NewPipe (anonymous) ----------
    suspend fun search(query: String, next: Any? = null): Paged<FeedItem> = withContext(Dispatchers.IO) {
        val handler = yt.searchQHFactory.fromQuery(query)
        if (next is Page) {
            val p = SearchInfo.getMoreItems(yt, handler, next)
            Paged(p.items.mapNotNull { map(it) }, p.nextPage)
        } else {
            val info = SearchInfo.getInfo(yt, handler)
            Paged(groupShorts(info.relatedItems.mapNotNull { map(it) }), info.nextPage)
        }
    }

    suspend fun suggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        runCatching { yt.suggestionExtractor.suggestionList(query) }.getOrDefault(emptyList())
    }

    /** stream info cache (URLs stay valid for hours); makes reopening / "next" instant */
    private val streamCache = object : LinkedHashMap<String, Pair<Long, StreamDetails>>(32, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<Long, StreamDetails>>) = size > 24
    }

    private val inflight = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<StreamDetails>>()
    private val bg = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    /** Current exact view count (fresh, for live refresh). */
    suspend fun liveViews(videoId: String): Long? = runCatching {
        val v = com.dew.ytclone.data.innertube.Parser.findObject(com.dew.ytclone.data.innertube.InnerTube.next(videoId), "videoViewCountRenderer")
        com.dew.ytclone.data.innertube.Parser.text(v?.opt("viewCount")).filter { it.isDigit() }.toLongOrNull()
    }.getOrNull()

    suspend fun stream(videoId: String): StreamDetails {
        synchronized(streamCache) { streamCache[videoId] }?.let { (t, d) -> if (System.currentTimeMillis() - t < 5 * 60_000) return d }
        // one network fetch per video even if a press-prefetch and the player ask at the same time
        val job = inflight.getOrPut(videoId) {
            bg.async { fetchStream(videoId).also { d -> synchronized(streamCache) { streamCache[videoId] = System.currentTimeMillis() to d } } }
                .also { it.invokeOnCompletion { _ -> inflight.remove(videoId) } }
        }
        return job.await()
    }

    /** Start loading as soon as a finger touches a video card (open feels instant). */
    fun warm(videoId: String) { if (videoId.isNotBlank()) bg.launch { runCatching { stream(videoId) } } }

    /** warm the cache in the background (next video) */
    suspend fun prefetch(videoId: String) { runCatching { stream(videoId) } }

    private suspend fun fetchStream(videoId: String): StreamDetails = withContext(Dispatchers.IO) {
        val info = StreamInfo.getInfo(yt, "https://www.youtube.com/watch?v=$videoId")
        val v = (info.videoStreams + info.videoOnlyStreams).filter { it.isUrl }.map {
            StreamOption(it.content, it.resolution ?: "${it.height}p", it.height, it.format?.mimeType ?: "", it.itag, it.bitrate, it.isVideoOnly, fps = it.fps,
                itagItem = it.itagItem, delivery = it.deliveryMethod.name)
        }
        val a = info.audioStreams.filter { it.isUrl }.map {
            StreamOption(it.content, "${it.averageBitrate}kbps", 0, it.format?.mimeType ?: "", it.itag, it.averageBitrate, false,
                audioTrackId = it.audioTrackId, audioTrackName = it.audioTrackName ?: it.audioLocale?.displayName,
                isOriginalAudio = it.audioTrackType == null || it.audioTrackType == org.schabi.newpipe.extractor.stream.AudioTrackType.ORIGINAL,
                itagItem = it.itagItem, delivery = it.deliveryMethod.name)
        }
        val subs = info.subtitles.filter { it.isUrl && (it.format?.mimeType ?: "").contains("vtt") }.map {
            SubtitleOption(it.content, it.languageTag ?: "", it.displayLanguageName ?: it.languageTag ?: "", it.isAutoGenerated, "text/vtt")
        }
        val instant = info.uploadDate?.instant
        StreamDetails(
            id = videoId, title = plainText(info.name.orEmpty()), description = plainText(info.description?.content.orEmpty()),
            channelName = info.uploaderName.orEmpty(), channelId = info.uploaderUrl?.substringAfterLast("/"),
            channelUrl = info.uploaderUrl, channelAvatar = best(info.uploaderAvatars),
            subscribers = info.uploaderSubscriberCount.takeIf { it >= 0 }?.let { "${compact(it)} subscribers" },
            views = info.viewCount, likes = info.likeCount,
            uploadDate = instant?.let { ago(it) } ?: info.textualUploadDate?.takeIf { !it.contains("T") },
            publishDate = instant?.let { java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy").withZone(java.time.ZoneId.systemDefault()).format(it) },
            subtitles = subs,
            chapters = runCatching { info.streamSegments.map { it.startTimeSeconds to it.title } }.getOrDefault(emptyList()),
            storyboard = runCatching {
                // biggest frames that are still small enough to load quickly
                info.previewFrames.filter { it.urls.isNotEmpty() }.sortedBy { it.frameWidth }
                    .let { l -> l.lastOrNull { it.frameWidth <= 200 } ?: l.firstOrNull() }
                    ?.let { Storyboard(it.urls, it.frameWidth, it.frameHeight, it.framesPerPageX, it.framesPerPageY, it.durationPerFrame, it.totalCount) }
            }.getOrNull(),
            durationSec = info.duration,
            isLive = info.streamType == StreamType.LIVE_STREAM || info.streamType == StreamType.AUDIO_LIVE_STREAM,
            thumbnail = best(info.thumbnails) ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
            videoStreams = v, audioStreams = a,
            hlsUrl = info.hlsUrl?.takeIf { it.isNotEmpty() }, dashUrl = info.dashMpdUrl?.takeIf { it.isNotEmpty() },
            related = info.relatedItems.mapNotNull { map(it) }.filter { it !is FeedItem.Playlist },
            commentsCount = -1,
        )
    }

    suspend fun comments(videoId: String, next: Any? = null): Paged<CommentItem> = withContext(Dispatchers.IO) {
        val url = "https://www.youtube.com/watch?v=$videoId"
        when {
            // InnerTube first: carries like / reply tokens; NewPipe as fallback
            next == null -> runCatching { com.dew.ytclone.data.innertube.YtComments.page(videoId, null) }.getOrNull()
                ?.takeIf { it.items.isNotEmpty() }
                ?: CommentsInfo.getInfo(yt, url).let { info -> Paged(info.relatedItems.map { comment(it) }, info.nextPage) }
            next is String -> com.dew.ytclone.data.innertube.YtComments.page(videoId, next)
            else -> CommentsInfo.getMoreItems(yt, url, next as Page).let { p -> Paged(p.items.map { comment(it) }, p.nextPage) }
        }
    }

    suspend fun replies(videoId: String, repliesPage: Any): Paged<CommentItem> = withContext(Dispatchers.IO) {
        when (repliesPage) {
            is com.dew.ytclone.data.innertube.YtComments.RepliesToken -> com.dew.ytclone.data.innertube.YtComments.replies(videoId, repliesPage)
            is String -> com.dew.ytclone.data.innertube.YtComments.replies(videoId, com.dew.ytclone.data.innertube.YtComments.RepliesToken(repliesPage))
            else -> CommentsInfo.getMoreItems(yt, "https://www.youtube.com/watch?v=$videoId", repliesPage as Page).let { p -> Paged(p.items.map { comment(it) }, p.nextPage) }
        }
    }

    suspend fun channel(channelIdOrUrl: String): ChannelDetails = withContext(Dispatchers.IO) {
        val url = if (channelIdOrUrl.startsWith("http")) channelIdOrUrl
        else if (channelIdOrUrl.startsWith("@")) "https://www.youtube.com/$channelIdOrUrl"
        else "https://www.youtube.com/channel/$channelIdOrUrl"
        val info = ChannelInfo.getInfo(yt, url)
        val tabs = info.tabs.associateBy { (it.contentFilters.firstOrNull() ?: "tab") }
        val videosTab = tabs["videos"] ?: info.tabs.firstOrNull()
        val first = videosTab?.let { channelTab(it) } ?: Paged(emptyList())
        ChannelDetails(
            id = info.id, name = info.name, handle = null,
            avatar = best(info.avatars), banner = best(info.banners),
            subscribers = info.subscriberCount.takeIf { it >= 0 }?.let { "${compact(it)} subscribers" },
            description = info.description?.let { plainText(it) }, videos = first, tabs = tabs,
        )
    }

    /** Load a channel tab ("videos", "shorts", "livestreams", "playlists"). [tab] = value from ChannelDetails.tabs */
    suspend fun channelTab(tab: Any, next: Any? = null): Paged<FeedItem> = withContext(Dispatchers.IO) {
        val h = tab as ListLinkHandler
        if (next is Page) {
            val p = ChannelTabInfo.getMoreItems(yt, h, next)
            Paged(p.items.mapNotNull { map(it) }, p.nextPage)
        } else {
            val info = ChannelTabInfo.getInfo(yt, h)
            Paged(info.relatedItems.mapNotNull { map(it) }, info.nextPage)
        }
    }

    suspend fun playlist(playlistId: String, next: Any? = null): Pair<PlaylistItem, Paged<FeedItem>> = withContext(Dispatchers.IO) {
        val url = "https://www.youtube.com/playlist?list=$playlistId"
        if (playlistId == "WL" || playlistId == "LL") {
            val p = if (playlistId == "WL") watchLater(next) else likedVideos(next)
            return@withContext PlaylistItem(playlistId, if (playlistId == "WL") "Watch later" else "Liked videos", subtitle = "Private") to p
        }
        if (next is Page) {
            val p = PlaylistInfo.getMoreItems(yt, url, next)
            PlaylistItem(playlistId, "") to Paged(p.items.mapNotNull { map(it) }, p.nextPage)
        } else {
            val info = PlaylistInfo.getInfo(yt, url)
            PlaylistItem(playlistId, info.name, best(info.thumbnails), "${info.streamCount} videos", info.uploaderName) to
                Paged(info.relatedItems.mapNotNull { map(it) }, info.nextPage)
        }
    }

    // ---------- mapping helpers ----------
    fun best(imgs: List<Image>?): String? = imgs?.maxByOrNull { it.height }?.url

    fun compact(n: Long): String = when {
        n >= 1_000_000_000 -> "%.1fB".format(n / 1e9).replace(".0", "")
        n >= 1_000_000 -> "%.1fM".format(n / 1e6).replace(".0", "")
        n >= 1_000 -> "%.1fK".format(n / 1e3).replace(".0", "")
        else -> n.toString()
    }

    fun duration(sec: Long): String? = if (sec <= 0) null else {
        val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
        if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun videoId(url: String): String? =
        Regex("(?:v=|/shorts/|youtu\\.be/|/live/|/embed/)([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1)

    fun map(i: InfoItem): FeedItem? = when (i) {
        is StreamInfoItem -> {
            val id = videoId(i.url)
            if (id == null) null else {
                val live = i.streamType == StreamType.LIVE_STREAM
                FeedItem.Video(VideoItem(
                    id = id, title = i.name, channelName = i.uploaderName.orEmpty(),
                    channelId = i.uploaderUrl?.substringAfterLast("/"), channelAvatar = best(i.uploaderAvatars),
                    thumbnail = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                    duration = if (live) null else duration(i.duration),
                    views = i.viewCount.takeIf { it >= 0 }?.let { if (live) "${compact(it)} watching" else "${compact(it)} views" },
                    published = i.textualUploadDate, isShort = i.isShortFormContent, isLive = live,
                ))
            }
        }
        is ChannelInfoItem -> FeedItem.Channel(ChannelItem(
            id = i.url.substringAfterLast("/"), name = i.name, avatar = best(i.thumbnails),
            subscribers = i.subscriberCount.takeIf { it >= 0 }?.let { "${compact(it)} subscribers" },
        ))
        is PlaylistInfoItem -> FeedItem.Playlist(PlaylistItem(
            id = i.url.substringAfter("list=").substringBefore("&"), title = i.name, thumbnail = best(i.thumbnails),
            videoCount = i.streamCount.takeIf { it >= 0 }?.toString(), channelName = i.uploaderName,
        ))
        else -> null
    }

    private fun groupShorts(list: List<FeedItem>): List<FeedItem> {
        val shorts = list.filterIsInstance<FeedItem.Video>().filter { it.video.isShort }.map { it.video }
        if (shorts.size < 2) return list
        val rest = list.filterNot { it is FeedItem.Video && it.video.isShort }.toMutableList()
        rest.add(minOf(2, rest.size), FeedItem.ShortsShelf("Shorts", shorts))
        return rest
    }

    /** YouTube sends descriptions/comments as HTML (<br>, <a href>, &apos;): turn it into plain text with real line breaks. */
    fun plainText(t: String): String {
        if (!t.contains('&') && !t.contains('<')) return t
        val html = if (t.contains("<br", true)) t else t.replace("\n", "<br>")
        return androidx.core.text.HtmlCompat.fromHtml(html, androidx.core.text.HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
            .replace("\u00A0", " ").trim()
    }

    private fun comment(c: CommentsInfoItem) = CommentItem(
        id = c.commentId, author = c.uploaderName.orEmpty(), authorAvatar = best(c.uploaderAvatars),
        authorUrl = c.uploaderUrl, text = c.commentText?.content.orEmpty().let { t ->
            plainText(t)
        },
        likes = c.likeCount.takeIf { it > 0 }?.let { compact(it.toLong()) } ?: "",
        published = c.textualUploadDate.orEmpty(), replyCount = c.replyCount.coerceAtLeast(0),
        isPinned = c.isPinned, isHearted = c.isHeartedByUploader, repliesPage = c.replies,
    )
}
