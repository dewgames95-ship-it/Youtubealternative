package com.dew.ytclone.data

import android.content.Context
import android.content.SharedPreferences
import com.dew.ytclone.App

/** App settings (SharedPreferences). Lazily initialised from [App.instance]. */
object Prefs {
    private val sp: SharedPreferences by lazy { App.instance.getSharedPreferences("settings", Context.MODE_PRIVATE) }

    /** "auto", "1080", "720", "480", "360" */
    var defaultQuality: String
        get() = sp.getString("quality", "720") ?: "720"
        set(v) { sp.edit().putString("quality", v).apply() }

    var autoplay: Boolean
        get() = sp.getBoolean("autoplay", true)
        set(v) { sp.edit().putBoolean("autoplay", v).apply() }

    /** ISO country code used for trending/home region. */
    var region: String
        get() = sp.getString("region", "IN") ?: "IN"
        set(v) { sp.edit().putString("region", v).apply() }

    /** Recent search queries, newest first (newline separated in storage). */
    var searchHistory: List<String>
        get() = (sp.getString("search_history", "") ?: "").split('\n').filter { it.isNotBlank() }
        set(v) { sp.edit().putString("search_history", v.joinToString("\n")).apply() }

    fun clearSearchHistory() {
        sp.edit().remove("search_history").apply()
        App.instance.getSharedPreferences("search_history", Context.MODE_PRIVATE).edit().clear().apply()
    }
}
