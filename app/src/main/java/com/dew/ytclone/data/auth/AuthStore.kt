package com.dew.ytclone.data.auth

import android.content.Context
import android.content.SharedPreferences
import android.webkit.CookieManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.MessageDigest

/**
 * Stores the YouTube/Google cookies captured from the in-app login WebView.
 * Signed-in InnerTube requests use these cookies + SAPISIDHASH auth header.
 */
object AuthStore {
    private lateinit var prefs: SharedPreferences
    private val _loggedIn = MutableStateFlow(false)
    val loggedIn: StateFlow<Boolean> = _loggedIn

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("auth", Context.MODE_PRIVATE)
        _loggedIn.value = sapisid() != null
    }

    val cookies: String get() = prefs.getString("cookies", "") ?: ""

    fun setCookies(raw: String) {
        prefs.edit().putString("cookies", raw.trim()).apply()
        _loggedIn.value = sapisid() != null
    }

    /** Reads cookies for youtube.com from the WebView cookie jar after login. */
    fun captureFromWebView(): Boolean {
        val c = CookieManager.getInstance().getCookie("https://www.youtube.com") ?: return false
        setCookies(c)
        return _loggedIn.value
    }

    fun logout() {
        prefs.edit().clear().apply()
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        _loggedIn.value = false
    }

    private fun cookie(name: String): String? = cookies.split(";")
        .map { it.trim() }
        .firstOrNull { it.startsWith("$name=") }
        ?.substringAfter("=")
        ?.takeIf { it.isNotBlank() }

    fun sapisid(): String? = if (!::prefs.isInitialized) null else
        cookie("SAPISID") ?: cookie("__Secure-3PAPISID")

    /** Authorization header value YouTube web uses for signed-in API calls. */
    fun authHeader(origin: String = "https://www.youtube.com"): String? {
        val ts = System.currentTimeMillis() / 1000
        fun h(v: String) = MessageDigest.getInstance("SHA-1")
            .digest("$ts $v $origin".toByteArray())
            .joinToString("") { "%02x".format(it) }
        val parts = mutableListOf<String>()
        sapisid()?.let { parts += "SAPISIDHASH ${ts}_${h(it)}" }
        cookie("__Secure-1PAPISID")?.let { parts += "SAPISID1PHASH ${ts}_${h(it)}" }
        cookie("__Secure-3PAPISID")?.let { parts += "SAPISID3PHASH ${ts}_${h(it)}" }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" ")
    }
}
