package com.dew.ytclone.player

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.dew.ytclone.web.AdBlock
import com.dew.ytclone.web.YouTubeWeb

private const val FALLBACK_CSS =
    "html,body{background:#000!important;overflow:hidden!important}" +
    "ytm-mobile-topbar-renderer,header,.mobile-topbar-header,ytm-pivot-bar-renderer,.pivot-bar-wrapper{display:none!important}" +
    // Shorts page: hide YouTube's own overlay (channel row, buttons, title) - the app draws its own
    "ytm-reel-player-overlay-renderer,.reel-player-overlay-renderer,ytm-reel-player-header-renderer,reel-player-header-renderer," +
    ".reel-player-overlay-actions,.reel-player-overlay-main-content,ytm-reel-metapanel-view-model,reel-metapanel-view-model," +
    "ytm-like-button-renderer,ytm-shorts-lockup-view-model,.YtShortsCarouselCarouselItem,shorts-video-overlay,ytm-reel-pivot-button-renderer," +
    ".reel-player-navigation-model,ytm-reel-multi-format-link-view-model,.player-controls-content,.ytp-shorts-mode .ytp-chrome-top{display:none!important}" +
    "#player-container-id,#player,.player-container,#shorts-player,ytm-reel-video-renderer{position:fixed!important;top:0!important;left:0!important;" +
    "width:100vw!important;height:100vh!important;z-index:2147483646!important;background:#000!important;margin:0!important}"

private val injectCss = """
(function(){
  function add(){
    if (document.getElementById('__ytc_fb')) return;
    var s = document.createElement('style'); s.id='__ytc_fb'; s.textContent = '${FALLBACK_CSS.replace("'", "\\'")}';
    (document.head || document.documentElement).appendChild(s);
  }
  add();
  document.addEventListener('DOMContentLoaded', add);
  new MutationObserver(add).observe(document.documentElement, {childList:true});
})();
"""

/** Last-resort player: the real m.youtube.com page with only the video shown (used when native playback fails). */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebFallbackPlayer(videoId: String, isShort: Boolean, modifier: Modifier = Modifier) {
    val url = if (isShort) "https://m.youtube.com/shorts/$videoId" else "https://m.youtube.com/watch?v=$videoId"
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(android.graphics.Color.BLACK)
                overScrollMode = View.OVER_SCROLL_NEVER
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    userAgentString = YouTubeWeb.userAgent(ctx)
                    cacheMode = WebSettings.LOAD_DEFAULT
                }
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                val script = AdBlock.script + "\n" + injectCss
                val docStart = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
                if (docStart) WebViewCompat.addDocumentStartJavaScript(
                    this, script, setOf("https://m.youtube.com", "https://www.youtube.com", "https://youtube.com")
                )
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                        if (AdBlock.shouldBlock(request.url)) WebResourceResponse("text/plain", "utf-8", null) else null

                    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                        if (!docStart) view.evaluateJavascript(script, null)
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        if (!docStart) view.evaluateJavascript(script, null)
                    }
                }
                tag = url
                loadUrl(url)
            }
        },
        update = { wv ->
            if (wv.tag != url) { wv.tag = url; wv.loadUrl(url) }
        },
        onRelease = { wv ->
            runCatching { wv.stopLoading(); wv.loadUrl("about:blank"); wv.destroy() }
        },
    )
}
