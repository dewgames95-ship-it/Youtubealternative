package com.dew.ytclone

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.dew.ytclone.player.PlayerUiState
import com.dew.ytclone.player.tryEnterPip
import com.dew.ytclone.ui.AppRoot
import com.dew.ytclone.ui.DeepLinks
import com.dew.ytclone.ui.theme.YTTheme
import com.dew.ytclone.update.UpdateManager
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        handleIntent(intent)
        addOnPictureInPictureModeChangedListener { PlayerUiState.inPip.value = it.isInPictureInPictureMode }
        setContent { YTTheme { AppRoot() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        tryEnterPip(this)
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { UpdateManager.check() }
    }

    private fun handleIntent(i: Intent?) {
        val url = when (i?.action) {
            Intent.ACTION_VIEW -> i.dataString
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)?.let { Regex("https?://\\S+").find(it)?.value }
            else -> null
        }
        if (url != null) DeepLinks.pending.value = url
    }
}
