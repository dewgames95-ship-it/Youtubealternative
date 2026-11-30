package com.dew.ytclone.web

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.dew.ytclone.MainActivity
import com.dew.ytclone.R

/**
 * Foreground service that keeps the app process (and the YouTube WebView) alive while a video plays
 * in the background / screen off, with a play-pause notification.
 */
class BackgroundPlayService : Service() {
    companion object {
        private const val CH = "playback"
        private const val ID = 7
        private const val ACTION_TOGGLE = "toggle"
        private const val ACTION_STOP = "stop"
        private var running = false

        /** Called on every playback state change. Starts the service once (app is in foreground when play starts), then only refreshes the notification. */
        fun update(ctx: Context) {
            if (running) {
                runCatching { ctx.getSystemService(NotificationManager::class.java).notify(ID, build(ctx.applicationContext)) }
                return
            }
            if (!YouTubeWeb.playing.value) return
            val i = Intent(ctx, BackgroundPlayService::class.java)
            runCatching { if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i) }
        }

        private fun build(ctx: Context): Notification {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null)
                nm.createNotificationChannel(NotificationChannel(CH, "Playback", NotificationManager.IMPORTANCE_LOW))
            val playing = YouTubeWeb.playing.value
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
            fun action(a: String, req: Int) = PendingIntent.getService(ctx, req, Intent(ctx, BackgroundPlayService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
            return NotificationCompat.Builder(ctx, CH)
                .setSmallIcon(R.drawable.ic_shorts)
                .setContentTitle(YouTubeWeb.title.value.ifBlank { "YouTube" })
                .setContentText(YouTubeWeb.channel.value)
                .setContentIntent(open)
                .setOngoing(true)
                .setSilent(true)
                .addAction(0, if (playing) "Pause" else "Play", action(ACTION_TOGGLE, 1))
                .addAction(0, "Close", action(ACTION_STOP, 2))
                .build()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> if (YouTubeWeb.playing.value) YouTubeWeb.pause() else YouTubeWeb.play()
            ACTION_STOP -> { YouTubeWeb.pause(); stop(); return START_NOT_STICKY }
        }
        running = true
        ServiceCompat.startForeground(this, ID, build(this), if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
        return START_NOT_STICKY
    }

    private fun stop() {
        running = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) { stop() }
}
