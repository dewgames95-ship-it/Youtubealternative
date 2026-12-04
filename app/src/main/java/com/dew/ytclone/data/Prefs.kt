package com.dew.ytclone.data

import android.content.Context
import android.content.SharedPreferences
import com.dew.ytclone.App

/** App settings (SharedPreferences). Lazily initialised from [App.instance]. */
object Prefs {
    private val sp: SharedPreferences by lazy { App.instance.getSharedPreferences("settings", Context.MODE_PRIVATE) }

    /** "high" (default, highest available), "auto", "saver" or a fixed height like "1080" */
    var defaultQuality: String
        get() = sp.getString("quality3", "auto") ?: "auto"
        set(v) { sp.edit().putString("quality3", v).apply() }

    /** Gemini API key for "Ask about this video" (stored only on this phone). */
    var geminiKey: String
        // own key if saved, else the default key built into the app (CI secret)
        get() = sp.getString("gemini_key", "")?.ifBlank { null } ?: com.dew.ytclone.BuildConfig.GEMINI_KEY.ifBlank { K.gemini }
        set(v) { sp.edit().putString("gemini_key", v.trim()).apply() }

    /** Captions stay off until the user turns them on; then English is picked automatically. */
    var captionsOn: Boolean
        get() = sp.getBoolean("captions_on", false)
        set(v) { sp.edit().putBoolean("captions_on", v).apply() }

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
