package com.dew.ytclone.web

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.*
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.dew.ytclone.R
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.ui.theme.YT
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

/** Real m.youtube.com inside the app with ad-block, background play, gestures and an app-like feel. */
object YouTubeWeb {
    const val HOME = "https://m.youtube.com/"
    @SuppressLint("StaticFieldLeak") var webView: WebView? = null
    @SuppressLint("StaticFieldLeak") var frame: GestureFrame? = null
    val playing = MutableStateFlow(false)
    val title = MutableStateFlow("")
    val channel = MutableStateFlow("")
    val currentUrl = MutableStateFlow(HOME)
    val showNotifications = MutableStateFlow(false)
    val firstPageShown = MutableStateFlow(false)
    @Volatile private var playerRectCss: RectF? = null
    @Volatile private var innerWidth = 0
    @Volatile private var fullscreen = false
    private var unread = 0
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

    fun js(code: String) { webView?.post { webView?.evaluateJavascript(code, null) } }
    fun play() = js("window.__ytcUserPause=false;(function(){var v=document.querySelector('video'); if(v) v.play();})()")
    fun pause() = js("window.__ytcUserPause=true;(function(){var v=document.querySelector('video'); if(v) v.pause();})()")
    fun setBackground(bg: Boolean) = js("window.__ytcBg=$bg;")
    fun setUnread(n: Int) { unread = n; js("window.__ytcUnread=$n;") }

    /** Player area in GestureFrame pixels (whole screen in fullscreen). */
    fun playerRect(): RectF? {
        val f = frame ?: return null
        if (fullscreen) return RectF(0f, 0f, f.width.toFloat(), f.height.toFloat())
        val r = playerRectCss ?: return null
        val wv = webView ?: return null
        if (innerWidth <= 0 || r.width() <= 0f) return null
        val k = wv.width.toFloat() / innerWidth
        return RectF(r.left * k, r.top * k, r.right * k, r.bottom * k)
    }

    /** Makes sure the login captured earlier (AuthStore) is in the WebView cookie jar + dark theme pref. */
    fun restoreLogin() {
        val cm = CookieManager.getInstance()
        val existing = cm.getCookie("https://m.youtube.com").orEmpty()
        if (AuthStore.loggedIn.value && !existing.contains("SAPISID")) {
            AuthStore.cookies.split(";").map { it.trim() }.filter { it.contains("=") }.forEach {
                cm.setCookie("https://.youtube.com", "$it; Domain=.youtube.com; Path=/; Secure")
            }
        }
        val pref = Regex("PREF=([^;]*)").find(cm.getCookie("https://www.youtube.com").orEmpty())?.groupValues?.get(1)
        if (pref == null) cm.setCookie("https://.youtube.com", "PREF=f6=400; Domain=.youtube.com; Path=/; Secure")
        else if (!pref.contains("f6=")) cm.setCookie("https://.youtube.com", "PREF=$pref&f6=400; Domain=.youtube.com; Path=/; Secure")
        cm.flush()
    }

    private var lastNotified = ""

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    fun create(activity: Activity, onProgress: (Int) -> Unit, onFullscreen: (View?) -> Unit): GestureFrame {
        restoreLogin()
        val wv = WebView(activity).apply {
            setBackgroundColor(0xFF0F0F0F.toInt())
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            isHapticFeedbackEnabled = false
            setOnLongClickListener { true } // no browser text-selection / link menus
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
                setSupportZoom(false)
                textZoom = 100
                cacheMode = WebSettings.LOAD_DEFAULT
                offscreenPreRaster = true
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
                        playing.value = j.optBoolean("playing")
                        YouTubeWeb.title.value = j.optString("title")
                        channel.value = j.optString("channel")
                        currentUrl.value = j.optString("url")
                        innerWidth = j.optInt("iw")
                        val pw = j.optInt("pw"); val ph = j.optInt("ph")
                        playerRectCss = if (pw > 0 && ph > 0) {
                            val px = j.optInt("px").toFloat(); val py = j.optInt("py").toFloat()
                            RectF(px, py, px + pw, py + ph)
                        } else null
                        val key = "${playing.value}|${YouTubeWeb.title.value}|${channel.value}"
                        if (key != lastNotified) { lastNotified = key; BackgroundPlayService.update(activity) }
                    }
                }
                @JavascriptInterface fun openNotifications() { showNotifications.value = true }
                @JavascriptInterface fun back() { activity.runOnUiThread { if (webView?.canGoBack() == true) webView?.goBack() else open(HOME) } }
            }, "YTCApp")

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                    if (AdBlock.shouldBlock(request.url)) WebResourceResponse("text/plain", "utf-8", null) else null

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val u = request.url
                    val host = u.host.orEmpty()
                    val inside = host.endsWith("youtube.com") || host.endsWith("youtu.be") || host.contains("google.") ||
                        host.endsWith("gstatic.com") || host.endsWith("googleusercontent.com")
                    if (u.scheme == "intent" || u.scheme == "vnd.youtube") return true
                    if (!inside && (u.scheme == "http" || u.scheme == "https")) {
                        val target = if (host.endsWith("youtube.com") && u.path == "/redirect") u.getQueryParameter("q") ?: u.toString() else u.toString()
                        runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
                        return true
                    }
                    return false
                }

                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                    if (!docStart) view.evaluateJavascript(AdBlock.script, null)
                    currentUrl.value = url
                }

                override fun onPageCommitVisible(view: WebView, url: String) { firstPageShown.value = true }

                override fun onPageFinished(view: WebView, url: String) {
                    if (!docStart) view.evaluateJavascript(AdBlock.script, null)
                    view.evaluateJavascript("window.__ytcUnread=$unread;", null)
                    firstPageShown.value = true
                    CookieManager.getInstance().flush()
                    if (url.contains("youtube.com")) AuthStore.captureFromWebView()
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    onProgress(newProgress)
                    if (newProgress >= 80) firstPageShown.value = true
                }
                override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                    customCallback = callback; fullscreen = true; onFullscreen(view)
                }
                override fun onHideCustomView() { fullscreen = false; onFullscreen(null); customCallback = null }
                override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?) = false
                override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            }
        }
        webView = wv
        val f = GestureFrame(activity) { playerRect() }.apply {
            setBackgroundColor(0xFF0F0F0F.toInt())
            addView(wv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        frame = f
        wv.loadUrl(pendingUrl ?: HOME); pendingUrl = null
        return f
    }

    private var customCallback: WebChromeClient.CustomViewCallback? = null
    fun exitFullscreen() { customCallback?.onCustomViewHidden() }

    suspend fun refreshUnread() {
        if (!AuthStore.loggedIn.value) return
        runCatching { Repository.notifications(null).items.count { it.unread } }.onSuccess { setUnread(it) }
    }
}

@Composable
fun YouTubeWebScreen() {
    val ctx = LocalContext.current
    val activity = ctx as Activity
    var progress by remember { mutableIntStateOf(0) }
    var fullscreenView by remember { mutableStateOf<View?>(null) }
    val playing by YouTubeWeb.playing.collectAsState()
    val notifOpen by YouTubeWeb.showNotifications.collectAsState()
    val shown by YouTubeWeb.firstPageShown.collectAsState()

    LaunchedEffect(Unit) { YouTubeWeb.refreshUnread() }

    // keep screen on while a video plays
    LaunchedEffect(playing) {
        if (playing) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // fullscreen video: put the video view on top of the whole window (with gestures), landscape, no system bars
    DisposableEffect(fullscreenView) {
        val v = fullscreenView
        val decor = activity.window.decorView as ViewGroup
        val ctl = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        var holder: GestureFrame? = null
        if (v != null) {
            holder = GestureFrame(activity) { RectF(0f, 0f, decor.width.toFloat(), decor.height.toFloat()) }.apply {
                setBackgroundColor(0xFF000000.toInt())
                (v.parent as? ViewGroup)?.removeView(v)
                addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                addView(androidx.compose.ui.platform.ComposeView(activity).apply { setContent { GestureHudView() } },
                    FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            decor.addView(holder, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctl.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            holder?.let { it.removeAllViews(); decor.removeView(it) }
            if (v != null) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                ctl.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler(enabled = !notifOpen) {
        val wv = YouTubeWeb.webView
        when {
            fullscreenView != null -> YouTubeWeb.exitFullscreen()
            wv != null && wv.canGoBack() -> wv.goBack()
            else -> activity.moveTaskToBack(true) // keep playing in the background instead of closing
        }
    }

    Box(Modifier.fillMaxSize().background(YT.Bg)) {
        AndroidView(
            factory = {
                (YouTubeWeb.frame?.also { (it.parent as? ViewGroup)?.removeView(it) }
                    ?: YouTubeWeb.create(activity, { p -> progress = p }, { v -> fullscreenView = v }))
            },
            modifier = Modifier.fillMaxSize().systemBarsPadding(),
        )
        if (progress in 1..99 && shown) LinearProgressIndicator(
            progress = { progress / 100f }, color = YT.Red, trackColor = Color.Transparent,
            modifier = Modifier.statusBarsPadding().fillMaxWidth().height(2.dp),
        )
        // splash until the first page paints (no white browser flash)
        AnimatedVisibility(!shown, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(YT.Bg), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_yt_logo), null, Modifier.size(96.dp, 68.dp))
            }
        }
        GestureHudView()
        if (notifOpen) NotificationsOverlay(onClose = { YouTubeWeb.showNotifications.value = false })
    }
}

/** Brightness / volume indicator shown while swiping on the player. */
@Composable
fun GestureHudView() {
    val hud by Gestures.hud.collectAsState()
    val h = hud ?: return
    Box(Modifier.fillMaxWidth().padding(top = 90.dp), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier.clip(RoundedCornerShape(24.dp)).background(Color(0xCC000000)).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (h.volume) Icons.Filled.VolumeUp else Icons.Filled.BrightnessMedium, null, tint = Color.White)
            Spacer(Modifier.width(12.dp))
            LinearProgressIndicator(progress = { h.level }, color = Color.White, trackColor = Color(0x55FFFFFF),
                modifier = Modifier.width(120.dp).height(4.dp))
        }
    }
}
