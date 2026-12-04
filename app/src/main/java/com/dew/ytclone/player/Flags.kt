package com.dew.ytclone.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.util.Rational
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow

/** UI-level flags shared between the activity, the watch panel and Shorts. */
object PlayerUiState {
    /** true while the activity is in picture-in-picture mode */
    val inPip = MutableStateFlow(false)
    /** true while the Shorts screen is on screen (mini player is hidden then) */
    val shortsActive = MutableStateFlow(false)
    /** fullscreen pinch zoom: 1 = original, fill scale = "Zoomed to fill", up to 3x */
    val zoomScale = MutableStateFlow(1f)
}

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

/** Called from MainActivity.onUserLeaveHint. */
fun tryEnterPip(activity: Activity) {
    if (Watch.current.value == null || !Watch.expanded.value || !PlayerController.isPlaying.value) return
    runCatching {
        activity.enterPictureInPictureMode(
            PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
        )
    }
}

fun shareUrl(ctx: Context, url: String) {
    runCatching {
        ctx.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), null
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

fun toast(ctx: Context, msg: String) { Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() }

fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}
