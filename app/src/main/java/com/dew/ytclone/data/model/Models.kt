package com.dew.ytclone.data.model

/** A video (normal, short or live) shown in any list. */
data class VideoItem(
    val id: String,
    val title: String,
    val channelName: String = "",
    val channelId: String? = null,
    val channelAvatar: String? = null,
    val thumbnail: String = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
    val duration: String? = null,      // "12:34"
    val views: String? = null,         // "1.2M views"
    val published: String? = null,    // "2 days ago"
    val isShort: Boolean = false,
    val isLive: Boolean = false,
    val progress: Float? = null,       // watched fraction 0..1 (history)
) {
    val url get() = if (isShort) "https://www.youtube.com/shorts/$id" else "https://www.youtube.com/watch?v=$id"
    val meta get() = listOfNotNull(views, published).joinToString(" · ")
}

data class ChannelItem(
    val id: String,
    val name: String,
    val avatar: String? = null,
    val handle: String? = null,
    val subscribers: String? = null,
    val hasNew: Boolean = false,
) {
    val url get() = "https://www.youtube.com/channel/$id"
}

data class PlaylistItem(
    val id: String,
    val title: String,
    val thumbnail: String? = null,
    val videoCount: String? = null,
    val channelName: String? = null,
    val subtitle: String? = null,     // e.g. "Private"
)

data class NotificationItem(
    val id: String,
    val text: String,
    val time: String,
    val avatar: String?,
    val thumbnail: String?,
    val videoId: String?,
    val unread: Boolean,
)

data class CommentItem(
    val id: String,
    val author: String,
    val authorAvatar: String?,
    val authorUrl: String?,
    val text: String,
    val likes: String,
    val published: String,
    val replyCount: Int,
    val isPinned: Boolean,
    val isHearted: Boolean,
    /** opaque handle used to fetch replies */
    val repliesPage: Any? = null,
)

/** One row/cell in a feed. */
sealed interface FeedItem {
    data class Video(val video: VideoItem) : FeedItem
    data class Channel(val channel: ChannelItem) : FeedItem
    data class Playlist(val playlist: PlaylistItem) : FeedItem
    data class ShortsShelf(val title: String, val shorts: List<VideoItem>) : FeedItem
    data class Header(val title: String) : FeedItem
}

/** A page of results. [next] is opaque; pass it back to load more (null = end). */
data class Paged<T>(val items: List<T>, val next: Any? = null)

data class StreamOption(
    val url: String,
    val label: String,       // "1080p", "720p60", "128kbps"
    val height: Int,         // 0 for audio
    val mime: String,
    val itag: Int,
    val bitrate: Int,
    val videoOnly: Boolean,
)

data class StreamDetails(
    val id: String,
    val title: String,
    val description: String,
    val channelName: String,
    val channelId: String?,
    val channelUrl: String?,
    val channelAvatar: String?,
    val subscribers: String?,
    val views: Long,
    val likes: Long,
    val uploadDate: String?,       // "2 days ago" / textual
    val durationSec: Long,
    val isLive: Boolean,
    val thumbnail: String,
    val videoStreams: List<StreamOption>,   // includes muxed + video-only
    val audioStreams: List<StreamOption>,
    val hlsUrl: String?,
    val dashUrl: String?,
    val related: List<FeedItem>,
    val commentsCount: Long,
)

data class ChannelDetails(
    val id: String,
    val name: String,
    val handle: String?,
    val avatar: String?,
    val banner: String?,
    val subscribers: String?,
    val description: String?,
    val videos: Paged<FeedItem>,
    /** tab name -> opaque handle for [com.dew.ytclone.data.Repository.channelTab] */
    val tabs: Map<String, Any>,
)

data class AccountInfo(val name: String, val handle: String?, val avatar: String?)
