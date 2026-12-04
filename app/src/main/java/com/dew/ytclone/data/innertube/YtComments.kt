package com.dew.ytclone.data.innertube

import com.dew.ytclone.data.model.CommentItem
import com.dew.ytclone.data.model.Paged
import org.json.JSONArray
import org.json.JSONObject

/**
 * Signed-in comments through InnerTube (same data the YouTube app gets), so comments can be
 * liked / disliked / replied to and new comments posted. Tokens come with every comment.
 */
object YtComments {
    /** Action tokens for one comment (null = not allowed, e.g. signed out). */
    data class Actions(
        val like: String?, val unlike: String?, val dislike: String?, val undislike: String?,
        val replyParams: String?, val liked: Boolean, val disliked: Boolean,
    )

    /** Marks a replies handle that belongs to InnerTube (not NewPipe). */
    data class RepliesToken(val token: String)

    private val actions = HashMap<String, Actions>()
    private val createParams = HashMap<String, String>()

    fun actions(commentId: String): Actions? = actions[commentId]
    fun canComment(videoId: String) = createParams[videoId] != null

    private fun findAll(n: Any?, key: String, out: MutableList<JSONObject> = mutableListOf()): MutableList<JSONObject> {
        when (n) {
            is JSONObject -> { n.optJSONObject(key)?.let { out += it }; for (k in n.keys()) if (k != key) findAll(n.opt(k), key, out) }
            is JSONArray -> for (i in 0 until n.length()) findAll(n.opt(i), key, out)
        }
        return out
    }
    private fun first(n: Any?, key: String) = Parser.findObject(n, key)

    /** First comments page token from the watch page. */
    private suspend fun firstToken(videoId: String): String? {
        val j = InnerTube.next(videoId)
        val sections = findAll(j, "itemSectionRenderer")
        val sec = sections.firstOrNull { it.optString("targetId") == "comments-section" || it.optString("sectionIdentifier") == "comment-item-section" }
        return first(sec, "continuationCommand")?.optString("token")?.ifBlank { null }
    }

    suspend fun page(videoId: String, token: String?): Paged<CommentItem> {
        val t = token ?: firstToken(videoId) ?: return Paged(emptyList())
        val j = InnerTube.post("next", JSONObject().put("continuation", t))
        return parse(videoId, j)
    }

    suspend fun replies(videoId: String, h: RepliesToken): Paged<CommentItem> =
        parse(videoId, InnerTube.post("next", JSONObject().put("continuation", h.token)))

    private fun parse(videoId: String, j: JSONObject): Paged<CommentItem> {
        // entity store: key -> payload
        val store = HashMap<String, JSONObject>()
        j.optJSONObject("frameworkUpdates")?.optJSONObject("entityBatchUpdate")?.optJSONArray("mutations")?.let { m ->
            for (i in 0 until m.length()) {
                val x = m.optJSONObject(i) ?: continue
                val p = x.optJSONObject("payload") ?: continue
                val inner = p.keys().asSequence().firstOrNull()?.let { p.optJSONObject(it) } ?: continue
                store[x.optString("entityKey").ifBlank { inner.optString("key") }] = inner
                inner.optString("key").takeIf { it.isNotBlank() }?.let { store[it] = inner }
            }
        }
        first(j, "createCommentEndpoint")?.optString("createCommentParams")?.takeIf { it.isNotBlank() }?.let { createParams[videoId] = it }

        val items = mutableListOf<CommentItem>()
        var next: String? = null
        val endpoints = j.optJSONArray("onResponseReceivedEndpoints") ?: JSONArray()
        for (e in 0 until endpoints.length()) {
            val ep = endpoints.optJSONObject(e) ?: continue
            val cmd = ep.optJSONObject("reloadContinuationItemsCommand") ?: ep.optJSONObject("appendContinuationItemsAction") ?: continue
            val list = cmd.optJSONArray("continuationItems") ?: continue
            for (i in 0 until list.length()) {
                val it = list.optJSONObject(i) ?: continue
                it.optJSONObject("continuationItemRenderer")?.let { c ->
                    // "Show more replies" buttons nest the token deeper
                    next = first(c, "continuationCommand")?.optString("token")
                }
                val thread = it.optJSONObject("commentThreadRenderer")
                val vm = (thread?.optJSONObject("commentViewModel") ?: it.optJSONObject("commentViewModel"))
                    ?.let { v -> v.optJSONObject("commentViewModel") ?: v } ?: continue
                val repliesTok = thread?.optJSONObject("replies")?.let { r -> first(r, "continuationCommand")?.optString("token") }
                toComment(vm, store, repliesTok, thread?.optString("renderingPriority") == "RENDERING_PRIORITY_PINNED_COMMENT")?.let { c -> items += c }
            }
        }
        return Paged(items, next)
    }

    private fun toComment(vm: JSONObject, store: Map<String, JSONObject>, repliesTok: String?, pinned: Boolean): CommentItem? {
        val e = store[vm.optString("commentKey")] ?: return null
        val p = e.optJSONObject("properties") ?: return null
        val a = e.optJSONObject("author")
        val tb = e.optJSONObject("toolbar")
        val id = p.optString("commentId").ifBlank { vm.optString("commentId") }
        val surface = store[vm.optString("toolbarSurfaceKey")]
        val state = store[vm.optString("toolbarStateKey")]
        fun act(k: String) = surface?.optJSONObject(k)?.let { first(it, "performCommentActionEndpoint")?.optString("action") }?.ifBlank { null }
        val reply = surface?.optJSONObject("replyCommand")?.let { first(it, "createCommentReplyEndpoint")?.optString("createReplyParams") }?.ifBlank { null }
        val likeState = state?.optString("likeState").orEmpty()
        actions[id] = Actions(act("likeCommand"), act("unlikeCommand"), act("dislikeCommand"), act("undislikeCommand"), reply,
            liked = likeState.contains("TOOLBAR_LIKE_STATE_LIKED"), disliked = likeState.contains("DISLIKED"))
        val replyCount = tb?.optString("replyCount")?.let { parseCount(it) } ?: 0
        return CommentItem(
            id = id,
            author = a?.optString("displayName").orEmpty(),
            authorAvatar = a?.optString("avatarThumbnailUrl")?.ifBlank { null },
            authorUrl = a?.optString("channelId")?.ifBlank { null }?.let { "https://www.youtube.com/channel/$it" },
            text = p.optJSONObject("content")?.optString("content").orEmpty(),
            likes = tb?.optString(if (likeState.contains("TOOLBAR_LIKE_STATE_LIKED")) "likeCountLiked" else "likeCountNotliked").orEmpty(),
            published = p.optString("publishedTime"),
            replyCount = replyCount,
            isPinned = pinned || vm.has("pinnedText"),
            isHearted = state?.optString("heartState").orEmpty().contains("HEARTED") && !state!!.optString("heartState").contains("UNHEARTED"),
            repliesPage = repliesTok?.let { RepliesToken(it) },
        )
    }

    private fun parseCount(s: String): Int {
        val m = Regex("([0-9.,]+)\\s*([KM])?", RegexOption.IGNORE_CASE).find(s) ?: return 0
        val n = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return 0
        return (n * when (m.groupValues[2].uppercase()) { "K" -> 1e3; "M" -> 1e6; else -> 1.0 }).toInt()
    }

    // ---------- actions ----------
    suspend fun perform(action: String) =
        runCatching { InnerTube.post("comment/perform_comment_action", JSONObject().put("actions", JSONArray().put(action))) }.isSuccess

    /** Post a new comment; returns true on success. */
    suspend fun post(videoId: String, text: String): Boolean {
        val params = createParams[videoId] ?: run { runCatching { page(videoId, null) }; createParams[videoId] } ?: return false
        return runCatching {
            val r = InnerTube.post("comment/create_comment", JSONObject().put("createCommentParams", params).put("commentText", text))
            r.optJSONArray("actions") != null || r.optString("status") == "STATUS_SUCCEEDED"
        }.getOrDefault(false)
    }

    suspend fun reply(commentId: String, text: String): Boolean {
        val params = actions[commentId]?.replyParams ?: return false
        return runCatching {
            val r = InnerTube.post("comment/create_comment_reply", JSONObject().put("createReplyParams", params).put("commentText", text))
            r.optJSONArray("actions") != null || r.optString("status") == "STATUS_SUCCEEDED"
        }.getOrDefault(false)
    }
}
