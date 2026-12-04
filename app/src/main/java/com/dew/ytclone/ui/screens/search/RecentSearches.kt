package com.dew.ytclone.ui.screens.search

import android.content.Context
import org.json.JSONArray

/** Local search history kept in SharedPreferences (newest first, max 20). */
object RecentSearches {
    private const val PREFS = "search_history"
    private const val KEY = "recent"
    private const val MAX = 20

    fun load(ctx: Context): List<String> = runCatching {
        val a = JSONArray(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]"))
        List(a.length()) { a.getString(it) }
    }.getOrDefault(emptyList())

    private fun save(ctx: Context, list: List<String>) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, JSONArray(list).toString()).apply()
    }

    /** Adds [q] on top and returns the new list. */
    fun add(ctx: Context, q: String): List<String> {
        val t = q.trim()
        if (t.isEmpty()) return load(ctx)
        val l = (listOf(t) + load(ctx).filterNot { it.equals(t, ignoreCase = true) }).take(MAX)
        save(ctx, l); return l
    }

    /** thumbnail of the video watched from this search (shown next to the history entry) */
    fun thumb(ctx: Context, q: String): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("thumb:" + q.lowercase(), null)

    fun setThumb(ctx: Context, q: String, url: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("thumb:" + q.trim().lowercase(), url).apply()
    }

    fun clear(ctx: Context) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply() }

    fun remove(ctx: Context, q: String): List<String> {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("thumb:" + q.lowercase()).apply()
        val l = load(ctx).filterNot { it == q }
        save(ctx, l); return l
    }
}
