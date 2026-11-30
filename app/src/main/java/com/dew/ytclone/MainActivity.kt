package com.dew.ytclone

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.dew.ytclone.ui.theme.YTTheme
import com.dew.ytclone.update.UpdateDialog
import com.dew.ytclone.update.UpdateManager
import com.dew.ytclone.web.YouTubeWeb
import com.dew.ytclone.web.YouTubeWebScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(0xFF0F0F0F.toInt()),
            navigationBarStyle = SystemBarStyle.dark(0xFF0F0F0F.toInt()),
        )
        handleIntent(intent)
        welcomeAfterUpdate()
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1) // background-play + update notifications
        setContent {
            YTTheme {
                Box(Modifier.fillMaxSize()) {
                    YouTubeWebScreen()
                    UpdateDialog()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { UpdateManager.check() }
    }

    // NOTE: WebView.onPause() is intentionally never called so audio keeps playing in the background.

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (YouTubeWeb.playing.value && YouTubeWeb.currentUrl.value.contains("/watch") && Build.VERSION.SDK_INT >= 26) {
            YouTubeWeb.setPip(true)
            runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()) }
                .onFailure { YouTubeWeb.setPip(false) }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        YouTubeWeb.setPip(isInPictureInPictureMode)
    }

    /** Shows "Updated to vX" once after an in-app update. */
    private fun welcomeAfterUpdate() {
        val sp = getSharedPreferences("app", MODE_PRIVATE)
        val last = sp.getInt("lastVersion", 0)
        if (last != 0 && last < BuildConfig.VERSION_CODE)
            android.widget.Toast.makeText(this, "Updated to v${BuildConfig.VERSION_NAME} ✅", android.widget.Toast.LENGTH_LONG).show()
        sp.edit().putInt("lastVersion", BuildConfig.VERSION_CODE).apply()
        getSystemService(android.app.NotificationManager::class.java).cancel(99)
    }

    private fun handleIntent(i: Intent?) {
        val url = when (i?.action) {
            Intent.ACTION_VIEW -> i.dataString
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)?.let { Regex("https?://\\S+").find(it)?.value }
            else -> null
        }
        if (url != null) YouTubeWeb.open(url)
    }
}
