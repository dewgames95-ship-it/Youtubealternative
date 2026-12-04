package com.dew.ytclone.ui

import android.net.Uri
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation.NavHostController
import com.dew.ytclone.data.model.VideoItem
import com.dew.ytclone.player.Watch

/** App-wide navigation helper. Get it in any composable with `LocalNavigator.current`. */
class Navigator(val nav: NavHostController) {
    init { last = this }
    companion object { /** most recent navigator (used by screenshot tests) */ var last: Navigator? = null }
    fun video(v: VideoItem, from: androidx.compose.ui.geometry.Rect? = null) { if (v.isShort) shorts(v.id) else Watch.open(v, from) }
    fun videoId(id: String) = Watch.open(VideoItem(id = id, title = ""))
    fun shorts(startId: String? = null) = nav.navigate(if (startId == null) Routes.SHORTS else "${Routes.SHORTS}?id=$startId")
    fun channel(idOrUrl: String) { Watch.minimize(); nav.navigate("channel/${Uri.encode(idOrUrl)}") }
    /** playlist id, or special "WL" (watch later), "LL" (liked), "HISTORY" */
    fun playlist(id: String) { Watch.minimize(); nav.navigate("playlist/${Uri.encode(id)}") }
    fun search(q: String? = null) = nav.navigate(if (q == null) "search" else "search?q=${Uri.encode(q)}")
    fun notifications() = nav.navigate(Routes.NOTIFICATIONS)
    fun settings() = nav.navigate(Routes.SETTINGS)
    fun login() = nav.navigate(Routes.LOGIN)
    fun back() { nav.popBackStack() }
}

object Routes {
    const val HOME = "home"
    const val SHORTS = "shorts"
    const val SUBSCRIPTIONS = "subscriptions"
    const val YOU = "you"
    const val NOTIFICATIONS = "notifications"
    const val SETTINGS = "settings"
    const val LOGIN = "login"
}

val LocalNavigator = staticCompositionLocalOf<Navigator> { error("Navigator not provided") }
