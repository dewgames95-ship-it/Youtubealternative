package com.dew.ytclone.data.innertube

import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Minimal YouTube InnerTube (youtubei/v1) client – the private API the YouTube web app uses.
 * Signed-in calls use the cookies captured at login + SAPISIDHASH.
 */
object InnerTube {
    private const val BASE = "https://www.youtube.com/youtubei/v1/"
    private const val ORIGIN = "https://www.youtube.com"
    private var clientVersion = "2.20251125.01.00"
    private var visitorData: String? = null
    private var versionFetched = false

    private suspend fun ensureVersion() {
        if (versionFetched) return
        versionFetched = true
        runCatching {
            val html = Http.client.newCall(
                Request.Builder().url("$ORIGIN/sw.js_data").header("User-Agent", Http.UA).build()
            ).execute().use { it.body?.string().orEmpty() }
            Regex("\"(2\\.20\\d{6}\\.\\d{2}\\.\\d{2})\"").find(html)?.groupValues?.get(1)?.let { clientVersion = it }
        }
    }

    private fun context(): JSONObject = JSONObject().put(
        "client", JSONObject()
            .put("clientName", "WEB")
            .put("clientVersion", clientVersion)
            .put("hl", "en").put("gl", "IN")
            .apply { visitorData?.let { put("visitorData", it) } }
    ).put("user", JSONObject().put("lockedSafetyMode", false))

    /** POST to youtubei/v1/[endpoint]. [auth] = send login cookies. */
    suspend fun post(endpoint: String, body: JSONObject, auth: Boolean = true): JSONObject = withContext(Dispatchers.IO) {
        ensureVersion()
        body.put("context", context())
        val rb = Request.Builder()
            .url("$BASE$endpoint?prettyPrint=false")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .header("User-Agent", Http.UA)
            .header("Origin", ORIGIN)
            .header("X-Origin", ORIGIN)
            .header("Referer", "$ORIGIN/")
            .header("X-Youtube-Client-Name", "1")
            .header("X-Youtube-Client-Version", clientVersion)
        if (auth && AuthStore.loggedIn.value) {
            rb.header("Cookie", AuthStore.cookies)
            AuthStore.authHeader(ORIGIN)?.let { rb.header("Authorization", it) }
            rb.header("X-Goog-AuthUser", "0")
        }
        Http.client.newCall(rb.build()).execute().use { r ->
            val txt = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw RuntimeException("InnerTube $endpoint HTTP ${r.code}")
            JSONObject(txt).also { j ->
                j.optJSONObject("responseContext")?.optString("visitorData")?.takeIf { it.isNotEmpty() }?.let { visitorData = it }
            }
        }
    }

    suspend fun browse(browseId: String, params: String? = null) =
        post("browse", JSONObject().put("browseId", browseId).apply { params?.let { put("params", it) } })

    suspend fun browseContinuation(token: String) = post("browse", JSONObject().put("continuation", token))

    suspend fun next(videoId: String) = post("next", JSONObject().put("videoId", videoId))

    suspend fun like(videoId: String) = post("like/like", JSONObject().put("target", JSONObject().put("videoId", videoId)))
    suspend fun dislike(videoId: String) = post("like/dislike", JSONObject().put("target", JSONObject().put("videoId", videoId)))
    suspend fun removeLike(videoId: String) = post("like/removelike", JSONObject().put("target", JSONObject().put("videoId", videoId)))

    suspend fun subscribe(channelId: String) = post("subscription/subscribe", JSONObject().put("channelIds", JSONArray().put(channelId)))
    suspend fun unsubscribe(channelId: String) = post("subscription/unsubscribe", JSONObject().put("channelIds", JSONArray().put(channelId)))

    suspend fun removeFromWatchLater(videoId: String) = post(
        "browse/edit_playlist", JSONObject().put("playlistId", "WL").put(
            "actions", JSONArray().put(JSONObject().put("removedVideoId", videoId).put("action", "ACTION_REMOVE_VIDEO_BY_VIDEO_ID"))
        )
    )

    suspend fun addToWatchLater(videoId: String) = post(
        "browse/edit_playlist", JSONObject().put("playlistId", "WL").put(
            "actions", JSONArray().put(JSONObject().put("addedVideoId", videoId).put("action", "ACTION_ADD_VIDEO"))
        )
    )

    suspend fun notifications(continuation: String? = null) = post(
        "notification/get_notification_menu",
        JSONObject().put("notificationsMenuRequestType", "NOTIFICATIONS_MENU_REQUEST_TYPE_INBOX")
            .apply { continuation?.let { put("ctoken", it) } }
    )

    suspend fun accountMenu() = post("account/account_menu", JSONObject())

    suspend fun guide() = post("guide", JSONObject())
}
