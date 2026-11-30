package com.dew.ytclone.web

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.*
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.ui.theme.YT
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

/** Real m.youtube.com inside the app (like a browser), with ad-block, background play and PiP. */
object YouTubeWeb {
    const val HOME = "https://m.youtube.com/"
    @SuppressLint("StaticFieldLeak") var webView: WebView? = null
    val playing = MutableStateFlow(false)
    val title = MutableStateFlow("")
    val channel = MutableStateFlow("")
    val currentUrl = MutableStateFlow(HOME)
    val inPip = MutableStateFlow(false)
    private var pendingUrl: String? = null

    /** Normal mobile Chrome UA (no "; wv") so Google sign-in and the full mobile site work. */
    fun userAgent(ctx: Context) = WebSettings.getDefaultUserAgent(ctx)
        .replace("; wv", "").replace(Regex("Version/\\d+\\.\\d+ "), "")

    fun toYouTubeUrl(url: String): String {
        val u = url.trim()
        Regex("youtu\\.be/([A-Za-z0-9_-]{11})").find(u)?.let { return "https://m.youtube.com/watch?v=${it.groupValues[1]}" }
        return u.replace("://www.youtube.com", "://m.youtube.com").replace("://youtube.com", "://m.youtube.com")
    }

    fun open(url: String) {
        val u = toYouTubeUrl(url)
        webView?.loadUrl(u) ?: run { pendingUrl = u }
    }

    fun js(code: String) { webView?.evaluateJavascript(code, null) }
    fun play() = js("(function(){var v=document.querySelector('video'); if(v) v.play();})()")
    fun pause() = js("(function(){var v=document.querySelector('video'); if(v) v.pause();})()")
    fun setPip(on: Boolean) {
        inPip.value = on
        js("document.documentElement.classList.${if (on) "add" else "remove"}('ytc-pip')")
    }

    /** Makes sure the login captured earlier (AuthStore) is in the WebView cookie jar. */
    fun restoreLogin() {
        val cm = CookieManager.getInstance()
        val existing = cm.getCookie("https://m.youtube.com").orEmpty()
        if (AuthStore.loggedIn.value && !existing.contains("SAPISID")) {
            AuthStore.cookies.split(";").map { it.trim() }.filter { it.contains("=") }.forEach {
                cm.setCookie("https://.youtube.com", "$it; Domain=.youtube.com; Path=/; Secure")
            }
        }
        // dark theme preference (PREF f6=400) without touching other settings
        val pref = Regex("PREF=([^;]*)").find(cm.getCookie("https://www.youtube.com").orEmpty())?.groupValues?.get(1)
        if (pref == null) cm.setCookie("https://.youtube.com", "PREF=f6=400; Domain=.youtube.com; Path=/; Secure")
        else if (!pref.contains("f6=")) cm.setCookie("https://.youtube.com", "PREF=$pref&f6=400; Domain=.youtube.com; Path=/; Secure")
        cm.flush()
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun create(activity: Activity, onProgress: (Int) -> Unit, onFullscreen: (View?) -> Unit): WebView {
        restoreLogin()
        return WebView(activity).apply {
            setBackgroundColor(0xFF0F0F0F.toInt())
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mediaPlaybackRequiresUserGesture = false
                userAgentString = userAgent(activity)
                loadWithOverviewMode = true
                useWideViewPort = true
                setSupportMultipleWindows(false)
                builtInZoomControls = false
                cacheMode = WebSettings.LOAD_DEFAULT
            }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING))
                androidx.webkit.WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, false)
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

            val docStart = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
            if (docStart) WebViewCompat.addDocumentStartJavaScript(this, AdBlock.script, setOf("https://m.youtube.com", "https://www.youtube.com", "https://youtube.com"))

            addJavascriptInterface(object {
                @JavascriptInterface fun onState(json: String) {
                    runCatching {
                        val j = JSONObject(json)
                        YouTubeWeb.playing.value = j.optBoolean("playing")
                        YouTubeWeb.title.value = j.optString("title")
                        YouTubeWeb.channel.value = j.optString("channel")
                        YouTubeWeb.currentUrl.value = j.optString("url")
                        BackgroundPlayService.update(activity)
                    }
                }
            }, "YTCApp")

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                    if (AdBlock.shouldBlock(request.url)) WebResourceResponse("text/plain", "utf-8", null) else null

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val u = request.url
                    val host = u.host.orEmpty()
                    val inside = host.endsWith("youtube.com") || host.endsWith("google.com") || host.endsWith("youtu.be") ||
                        host.endsWith("gstatic.com") || host.endsWith("googleusercontent.com") || host.contains("google.")
                    if (u.scheme == "intent" || u.scheme == "vnd.youtube") return true
                    if (!inside && (u.scheme == "http" || u.scheme == "https")) {
                        // youtube "redirect?q=" links and other sites -> external browser
                        val target = if (host.endsWith("youtube.com") && u.path == "/redirect") u.getQueryParameter("q") ?: u.toString() else u.toString()
                        runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
                        return true
                    }
                    return false
                }

                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                    if (!docStart) view.evaluateJavascript(AdBlock.script, null)
                    YouTubeWeb.currentUrl.value = url
                }

                override fun onPageFinished(view: WebView, url: String) {
                    if (!docStart) view.evaluateJavascript(AdBlock.script, null)
                    CookieManager.getInstance().flush()
                    // keep app-side login (notifications etc.) in sync with the site
                    if (url.contains("youtube.com")) AuthStore.captureFromWebView()
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) = onProgress(newProgress)
                override fun onShowCustomView(view: View, callback: CustomViewCallback) { customCallback = callback; onFullscreen(view) }
                override fun onHideCustomView() { onFullscreen(null); customCallback = null }
                override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?) = false
                override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            }

            webView = this
            loadUrl(pendingUrl ?: HOME); pendingUrl = null
        }
    }

    private var customCallback: WebChromeClient.CustomViewCallback? = null
    fun exitFullscreen() { customCallback?.onCustomViewHidden() }
}

@Composable
fun YouTubeWebScreen() {
    val ctx = LocalContext.current
    val activity = ctx as Activity
    var progress by remember { mutableIntStateOf(0) }
    var fullscreenView by remember { mutableStateOf<View?>(null) }
    val inPip by YouTubeWeb.inPip.collectAsState()
    val playing by YouTubeWeb.playing.collectAsState()

    // keep screen on while a video plays
    LaunchedEffect(playing) {
        if (playing) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    // fullscreen video: landscape + hide system bars
    LaunchedEffect(fullscreenView) {
        val ctl = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (fullscreenView != null) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctl.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ctl.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    BackHandler {
        val wv = YouTubeWeb.webView
        when {
            fullscreenView != null -> YouTubeWeb.exitFullscreen()
            wv != null && wv.canGoBack() -> wv.goBack()
            else -> activity.moveTaskToBack(true) // keep playing in background instead of closing
        }
    }

    Box(Modifier.fillMaxSize().background(YT.Bg).then(if (inPip || fullscreenView != null) Modifier else Modifier.systemBarsPadding())) {
        AndroidView(
            factory = {
                (YouTubeWeb.webView?.also { (it.parent as? ViewGroup)?.removeView(it) }
                    ?: YouTubeWeb.create(activity, { p -> progress = p }, { v -> fullscreenView = v }))
            },
            modifier = Modifier.fillMaxSize(),
        )
        if (progress in 1..99 && !inPip) LinearProgressIndicator(
            progress = { progress / 100f }, color = YT.Red, trackColor = Color.Transparent,
            modifier = Modifier.fillMaxWidth().height(2.dp),
        )
        fullscreenView?.let { v ->
            AndroidView(factory = { FrameLayout(it).apply { setBackgroundColor(0xFF000000.toInt()); (v.parent as? ViewGroup)?.removeView(v); addView(v) } },
                modifier = Modifier.fillMaxSize())
        }
    }
}
