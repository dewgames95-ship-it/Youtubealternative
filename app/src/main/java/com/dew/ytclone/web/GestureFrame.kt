package com.dew.ytclone.web

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.RectF
import android.media.AudioManager
import android.provider.Settings
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs

/** What the brightness/volume overlay shows. */
data class GestureHud(val volume: Boolean, val level: Float)

object Gestures {
    val hud = MutableStateFlow<GestureHud?>(null)
}

/**
 * Wraps the WebView / fullscreen video: vertical swipe on the LEFT half of the player = brightness,
 * RIGHT half = volume (like MX Player). Taps and horizontal swipes still go to YouTube.
 * [playerRect] returns the player area in this view's pixels, or null when no player is shown.
 */
@SuppressLint("ViewConstructor")
class GestureFrame(private val activity: Activity, private val playerRect: () -> RectF?) : FrameLayout(activity) {
    private val slop = ViewConfiguration.get(activity).scaledTouchSlop * 2f
    private val audio = activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var tracking = false
    private var active = false
    private var isVolume = false
    private var rect: RectF? = null
    private var volAcc = 0f

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                rect = playerRect()
                tracking = rect?.contains(ev.x, ev.y) == true && ev.pointerCount == 1
                active = false
                downX = ev.x; downY = ev.y; lastY = ev.y
            }
            MotionEvent.ACTION_MOVE -> if (tracking && !active) {
                val dx = ev.x - downX; val dy = ev.y - downY
                if (abs(dy) > slop && abs(dy) > abs(dx) * 1.6f) {
                    active = true
                    lastY = ev.y
                    val r = rect!!
                    isVolume = downX > r.centerX()
                    volAcc = 0f
                    return true // child gets ACTION_CANCEL
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> tracking = false
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!active) return super.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val h = (rect?.height() ?: height.toFloat()).coerceAtLeast(200f)
                val delta = (lastY - ev.y) / h   // up = positive
                lastY = ev.y
                if (isVolume) changeVolume(delta) else changeBrightness(delta)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                active = false; tracking = false
                postDelayed({ if (!active) Gestures.hud.value = null }, 700)
            }
        }
        return true
    }

    private fun changeBrightness(delta: Float) {
        val w = activity.window
        val lp = w.attributes
        var cur = lp.screenBrightness
        if (cur < 0) cur = runCatching {
            Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
        }.getOrDefault(0.5f)
        val next = (cur + delta * 1.2f).coerceIn(0.01f, 1f)
        lp.screenBrightness = next
        w.attributes = lp
        Gestures.hud.value = GestureHud(false, next)
    }

    private fun changeVolume(delta: Float) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        volAcc += delta * max * 1.2f
        val steps = volAcc.toInt()
        if (steps != 0) {
            volAcc -= steps
            val v = (audio.getStreamVolume(AudioManager.STREAM_MUSIC) + steps).coerceIn(0, max)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
        }
        Gestures.hud.value = GestureHud(true, audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat())
    }
}
