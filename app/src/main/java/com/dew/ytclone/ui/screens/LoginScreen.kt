package com.dew.ytclone.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.ui.LocalNavigator
import com.dew.ytclone.ui.Session
import com.dew.ytclone.ui.theme.YT
import kotlinx.coroutines.launch

private const val LOGIN_URL =
    "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26next%3D%252F"

/** Google blocks embedded WebViews: look like regular mobile Chrome (no "; wv", no "Version/4.0"). */
private fun chromeUserAgent(ctx: android.content.Context): String =
    WebSettings.getDefaultUserAgent(ctx).replace("; wv", "").replace("Version/4.0 ", "")

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen() {
    val nav = LocalNavigator.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var done by remember { mutableStateOf(false) }
    val webView = remember { arrayOfNulls<WebView>(1) }

    DisposableEffect(Unit) {
        onDispose { webView[0]?.let { runCatching { it.stopLoading(); it.destroy() } }; webView[0] = null }
    }

    Column(Modifier.fillMaxSize().background(YT.Bg)) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ nav.back() }) { Icon(Icons.Filled.Close, "Close", tint = YT.Text) }
            Text("Sign in", color = YT.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        }
        Box(Modifier.fillMaxWidth().height(3.dp)) {
            if (loading) LinearProgressIndicator(
                progress = { progress / 100f }, modifier = Modifier.fillMaxWidth(), color = YT.Red, trackColor = YT.Chip,
            )
        }
        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f),
            factory = { c ->
                val cm = CookieManager.getInstance()
                if (!AuthStore.loggedIn.value) { cm.removeAllCookies(null); cm.flush() }
                cm.setAcceptCookie(true)
                WebView(c).also { wv ->
                    webView[0] = wv
                    wv.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    wv.setBackgroundColor(android.graphics.Color.BLACK)
                    cm.setAcceptThirdPartyCookies(wv, true)
                    wv.settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        userAgentString = chromeUserAgent(c)
                        setSupportMultipleWindows(false)
                    }
                    wv.webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) { progress = newProgress }
                    }
                    wv.webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) { loading = true }
                        override fun onPageFinished(view: WebView?, url: String?) {
                            loading = false
                            val host = runCatching { android.net.Uri.parse(url).host }.getOrNull().orEmpty()
                            if (!done && host.endsWith("youtube.com")) {
                                cm.flush()
                                if (AuthStore.captureFromWebView()) {
                                    done = true
                                    scope.launch { Session.refresh() }
                                    Toast.makeText(ctx, "Signed in", Toast.LENGTH_SHORT).show()
                                    nav.back()
                                }
                            }
                        }
                    }
                    wv.loadUrl(LOGIN_URL)
                }
            },
        )
    }
}
