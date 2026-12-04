package com.dew.ytclone.data.innertube

import com.dew.ytclone.data.model.*
import org.json.JSONArray
import org.json.JSONObject

/**
 * Generic recursive parser for InnerTube JSON. Walks the whole tree, turns every
 * known renderer / view-model into a [FeedItem] and remembers the continuation token.
 * Ads (adSlotRenderer etc.) are skipped.
 */
class Parser {
    val items = mutableListOf<FeedItem>()
    var continuation: String? = null
    private val seen = HashSet<String>()

    fun parse(root: Any?): Parser { walk(root); return this }

    private fun walk(node: Any?) {
        when (node) {
            is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i))
            is JSONObject -> {
                val keys = node.keys().asSequence().toList()
                for (k in keys) {
                    val v = node.opt(k)
                    if (v !is JSONObject) { if (v is JSONArray) walk(v); continue }
                    if (handle(k, v)) continue
                    walk(v)
                }
            }
        }
    }

    private fun add(item: FeedItem?) {
        item ?: return
        val key = when (item) {
            is FeedItem.Video -> "v" + item.video.id
            is FeedItem.Channel -> "c" + item.channel.id
            is FeedItem.Playlist -> "p" + item.playlist.id
            else -> null
        }
        if (key != null && !seen.add(key)) return
        items += item
    }

    /** returns true when the node was consumed */
    private fun handle(key: String, o: JSONObject): Boolean = when (key) {
        "adSlotRenderer", "promotedSparklesWebRenderer", "statementBannerRenderer", "brandVideoShelfRenderer",
        "displayAdRenderer", "promotedVideoRenderer", "searchPyvRenderer", "movingThumbnailRenderer",
        "feedFilterChipBarRenderer", "chipCloudRenderer", "topbar", "header" -> true

        "videoRenderer", "compactVideoRenderer", "gridVideoRenderer", "playlistVideoRenderer",
        "videoWithContextRenderer", "playlistPanelVideoRenderer" -> { add(video(o)?.let { FeedItem.Video(it) }); true }

        "reelItemRenderer", "shortsLockupViewModel" -> { add(short(o)?.let { FeedItem.Video(it) }); true }

        "lockupViewModel" -> { add(lockup(o)); true }

        "channelRenderer", "gridChannelRenderer" -> { add(channel(o)?.let { FeedItem.Channel(it) }); true }

        "playlistRenderer", "gridPlaylistRenderer", "compactPlaylistRenderer" -> { add(playlist(o)?.let { FeedItem.Playlist(it) }); true }

        "reelShelfRenderer" -> {
            val sub = Parser().parse(o.opt("items"))
            val shorts = sub.items.filterIsInstance<FeedItem.Video>().map { it.video.copy(isShort = true) }
            if (shorts.isNotEmpty()) items += FeedItem.ShortsShelf(text(o.opt("title")).ifEmpty { "Shorts" }, shorts)
            true
        }

        "richShelfRenderer" -> {
            val sub = Parser().parse(o.opt("contents"))
            val vids = sub.items.filterIsInstance<FeedItem.Video>()
            if (vids.isNotEmpty() && vids.all { it.video.isShort }) {
                items += FeedItem.ShortsShelf(text(o.opt("title")).ifEmpty { "Shorts" }, vids.map { it.video })
            } else sub.items.forEach { add(it) }
            true
        }

        "continuationItemRenderer" -> {
            findString(o, "token")?.let { continuation = it }
            true
        }
        "nextContinuationData", "reloadContinuationData" -> { o.optString("continuation").takeIf { it.isNotEmpty() }?.let { continuation = it }; true }
        else -> false
    }

    companion object {
        fun text(o: Any?): String = when (o) {
            is String -> o
            is JSONObject -> o.optString("simpleText").ifEmpty {
                o.optJSONArray("runs")?.let { r -> (0 until r.length()).joinToString("") { r.optJSONObject(it)?.optString("text").orEmpty() } }
                    ?: o.optString("content")
            }
            else -> ""
        }

        /** Largest-ish thumbnail url from a {thumbnails:[...]} or {sources:[...]} */
        fun thumb(o: Any?): String? {
            val obj = o as? JSONObject ?: return null
            val arr = obj.optJSONArray("thumbnails") ?: obj.optJSONArray("sources")
                ?: obj.optJSONObject("image")?.optJSONArray("sources") ?: return null
            if (arr.length() == 0) return null
            val url = arr.optJSONObject(arr.length() - 1)?.optString("url") ?: return null
            return if (url.startsWith("//")) "https:$url" else url
        }

        fun findString(node: Any?, key: String): String? {
            when (node) {
                is JSONObject -> {
                    node.opt(key)?.let { if (it is String && it.isNotEmpty()) return it }
                    for (k in node.keys()) findString(node.opt(k), key)?.let { return it }
                }
                is JSONArray -> for (i in 0 until node.length()) findString(node.opt(i), key)?.let { return it }
            }
            return null
        }

        fun findObject(node: Any?, key: String): JSONObject? {
            when (node) {
                is JSONObject -> {
                    node.optJSONObject(key)?.let { return it }
                    for (k in node.keys()) findObject(node.opt(k), key)?.let { return it }
                }
                is JSONArray -> for (i in 0 until node.length()) findObject(node.opt(i), key)?.let { return it }
            }
            return null
        }

        private fun channelIdOf(o: JSONObject): String? {
            val runs = (o.optJSONObject("ownerText") ?: o.optJSONObject("shortBylineText") ?: o.optJSONObject("longBylineText"))
            return findString(runs, "browseId") ?: findString(o.optJSONObject("channelThumbnailSupportedRenderers"), "browseId")
        }

        fun video(o: JSONObject): VideoItem? {
            val id = o.optString("videoId").ifEmpty { return null }
            val overlays = o.optJSONArray("thumbnailOverlays")
            var duration = text(o.opt("lengthText")).ifEmpty { null }
            var live = false
            var short = false
            var progress: Float? = null
            if (overlays != null) for (i in 0 until overlays.length()) {
                val ov = overlays.optJSONObject(i) ?: continue
                ov.optJSONObject("thumbnailOverlayTimeStatusRenderer")?.let {
                    val st = it.optString("style")
                    if (st == "LIVE") live = true
                    if (st == "SHORTS") short = true
                    if (duration == null) duration = text(it.opt("text")).ifEmpty { null }
                }
                ov.optJSONObject("thumbnailOverlayResumePlaybackRenderer")?.let { progress = it.optInt("percentDurationWatched") / 100f }
            }
            val badges = o.optJSONArray("badges")?.toString().orEmpty()
            if (badges.contains("LIVE")) live = true
            val avatar = thumb(findObject(o.optJSONObject("channelThumbnailSupportedRenderers") ?: o.optJSONObject("channelThumbnail"), "thumbnail")
                ?: o.optJSONObject("channelThumbnail"))
            val views = text(o.opt("shortViewCountText")).ifEmpty { text(o.opt("viewCountText")) }.ifEmpty { null }
            return VideoItem(
                id = id,
                title = text(o.opt("title")).ifEmpty { text(o.opt("headline")) },
                channelName = text(o.opt("ownerText")).ifEmpty { text(o.opt("shortBylineText")) }.ifEmpty { text(o.opt("longBylineText")) },
                channelId = channelIdOf(o),
                channelAvatar = avatar,
                thumbnail = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                duration = if (live) null else duration,
                views = views,
                published = text(o.opt("publishedTimeText")).ifEmpty { null },
                isShort = short,
                isLive = live,
                progress = progress,
            )
        }

        fun short(o: JSONObject): VideoItem? {
            val id = o.optString("videoId").ifEmpty {
                findObject(o, "reelWatchEndpoint")?.optString("videoId").orEmpty()
            }.ifEmpty { return null }
            val title = text(o.opt("headline")).ifEmpty {
                text(o.optJSONObject("overlayMetadata")?.opt("primaryText"))
            }
            val views = text(o.opt("viewCountText")).ifEmpty {
                text(o.optJSONObject("overlayMetadata")?.opt("secondaryText"))
            }
            return VideoItem(
                id = id, title = title, views = views.ifEmpty { null },
                thumbnail = thumb(o.opt("thumbnail")) ?: "https://i.ytimg.com/vi/$id/oar2.jpg",
                isShort = true,
            )
        }

        fun lockup(o: JSONObject): FeedItem? {
            val id = o.optString("contentId").ifEmpty { return null }
            val type = o.optString("contentType")
            val meta = o.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
            val title = text(meta?.opt("title"))
            val rows = meta?.optJSONObject("metadata")?.optJSONObject("contentMetadataViewModel")?.optJSONArray("metadataRows")
            val parts = mutableListOf<String>()
            if (rows != null) for (i in 0 until rows.length()) {
                val ps = rows.optJSONObject(i)?.optJSONArray("metadataParts") ?: continue
                val row = (0 until ps.length()).mapNotNull { j -> text(ps.optJSONObject(j)?.opt("text")).takeIf { it.isNotBlank() } }
                parts += row.joinToString(" · ")
            }
            val img = o.optJSONObject("contentImage")
            val badgeTxt = findObject(img, "thumbnailBadgeViewModel")?.optString("text")
            val avatar = thumb(findObject(meta?.optJSONObject("image"), "avatarViewModel")?.optJSONObject("image"))
            val chId = findString(meta?.optJSONObject("image"), "browseId") ?: findString(rows, "browseId")
            return when {
                type.contains("PLAYLIST") || type.contains("PODCAST") || type.contains("ALBUM") || type.contains("MIX") ||
                    id.length != 11 || badgeTxt?.let { Regex("\\d+ (songs|videos|episodes)").containsMatchIn(it) } == true -> {
                    val cover = thumb(findObject(img, "thumbnailViewModel")?.optJSONObject("image"))
                    FeedItem.Playlist(PlaylistItem(id, title, cover, badgeTxt, parts.firstOrNull(), parts.getOrNull(1)))
                }
                type.contains("CHANNEL") -> FeedItem.Channel(ChannelItem(id, title, avatar))
                else -> {
                    val second = parts.getOrNull(1)?.split(" · ").orEmpty()
                    val live = badgeTxt?.contains("LIVE", true) == true || parts.any { it.contains("watching") }
                    FeedItem.Video(VideoItem(
                        id = id, title = title,
                        channelName = parts.firstOrNull()?.substringBefore(" · ").orEmpty(),
                        channelId = chId, channelAvatar = avatar,
                        duration = if (live) null else badgeTxt,
                        views = second.getOrNull(0), published = second.getOrNull(1),
                        isLive = live,
                        progress = findObject(img, "thumbnailOverlayProgressBarViewModel")?.optInt("startPercent")?.div(100f),
                    ))
                }
            }
        }

        fun channel(o: JSONObject): ChannelItem? {
            val id = o.optString("channelId").ifEmpty { return null }
            return ChannelItem(
                id = id,
                name = text(o.opt("title")),
                avatar = thumb(o.opt("thumbnail")),
                handle = text(o.opt("subscriberCountText")).takeIf { it.startsWith("@") },
                subscribers = text(o.opt("videoCountText")).ifEmpty { text(o.opt("subscriberCountText")) }.ifEmpty { null },
            )
        }

        fun playlist(o: JSONObject): PlaylistItem? {
            val id = o.optString("playlistId").ifEmpty { return null }
            return PlaylistItem(
                id = id,
                title = text(o.opt("title")),
                thumbnail = thumb(o.opt("thumbnail")) ?: thumb(o.optJSONArray("thumbnails")?.optJSONObject(0)),
                videoCount = text(o.opt("videoCountText")).ifEmpty { o.optString("videoCount") }.ifEmpty { null },
                channelName = text(o.opt("shortBylineText")).ifEmpty { null },
            )
        }

        /** Parses a notification menu response. */
        fun notifications(root: JSONObject): Paged<NotificationItem> {
            val out = mutableListOf<NotificationItem>()
            var cont: String? = null
            fun w(n: Any?) {
                when (n) {
                    is JSONArray -> for (i in 0 until n.length()) w(n.opt(i))
                    is JSONObject -> {
                        n.optJSONObject("notificationRenderer")?.let { r ->
                            out += NotificationItem(
                                id = r.optString("notificationId"),
                                text = text(r.opt("shortMessage")),
                                time = text(r.opt("sentTimeText")),
                                avatar = thumb(r.opt("thumbnail")),
                                thumbnail = thumb(r.opt("videoThumbnail")),
                                videoId = (findObject(r, "watchEndpoint") ?: findObject(r, "reelWatchEndpoint"))?.optString("videoId")?.ifBlank { null }
                                    ?: Regex("""/vi(?:_webp)?/([A-Za-z0-9_-]{11})/""").find(r.toString().replace("\\/", "/"))?.groupValues?.get(1),
                                unread = !r.optBoolean("read", true),
                            )
                            return
                        }
                        n.optJSONObject("continuationItemRenderer")?.let { cont = findString(it, "token"); return }
                        for (k in n.keys()) w(n.opt(k))
                    }
                }
            }
            w(root)
            return Paged(out, cont)
        }
    }
}
