package com.dew.ytclone.player

import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Hosts the MediaSession around the app-wide ExoPlayer ([PlayerController.player]) so playback continues in the
 * background (foreground service + media notification with play/pause).
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val s = MediaSession.Builder(this, PlayerController.player).build()
        session = s
        addSession(s)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = PlayerController.player
        if (!p.playWhenReady || p.mediaItemCount == 0) {
            p.pause()
            stopSelf()
        }
    }

    override fun onDestroy() {
        session?.release()   // the player itself is owned by PlayerController and outlives the service
        session = null
        super.onDestroy()
    }
}
