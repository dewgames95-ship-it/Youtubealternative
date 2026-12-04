package com.dew.ytclone.ui

import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import com.dew.ytclone.ui.components.Haptics
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.border
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.dew.ytclone.R
import com.dew.ytclone.data.Repository
import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.data.model.AccountInfo
import com.dew.ytclone.player.Watch
import com.dew.ytclone.player.WatchPanel
import com.dew.ytclone.ui.components.Avatar
import com.dew.ytclone.ui.screens.*
import com.dew.ytclone.ui.theme.YT
import com.dew.ytclone.update.UpdateDialog
import kotlinx.coroutines.flow.MutableStateFlow

/** Signed-in account (name/avatar) shared by the whole UI. */
object Session {
    val account = MutableStateFlow<AccountInfo?>(null)
    suspend fun refresh() { account.value = if (AuthStore.loggedIn.value) Repository.account() else null }
}

/** Deep links (youtube urls shared/opened into the app). */
object DeepLinks { val pending = MutableStateFlow<String?>(null) }

val BottomBarHeight = 56.dp

@Composable
fun AppRoot() {
    val nav = rememberNavController()
    val navigator = remember { Navigator(nav) }
    val expanded by Watch.expanded.collectAsState()
    val loggedIn by AuthStore.loggedIn.collectAsState()
    LaunchedEffect(loggedIn) { Session.refresh() }

    val link by DeepLinks.pending.collectAsState()
    LaunchedEffect(link) {
        val url = link ?: return@LaunchedEffect
        DeepLinks.pending.value = null
        val id = Repository.videoId(url)
        when {
            id != null && url.contains("/shorts/") -> navigator.shorts(id)
            id != null -> navigator.videoId(id)
            url.contains("/@") || url.contains("/channel/") -> navigator.channel(url)
            url.contains("list=") -> navigator.playlist(url.substringAfter("list=").substringBefore("&"))
        }
    }

    CompositionLocalProvider(LocalNavigator provides navigator) {
        Box(Modifier.fillMaxSize().background(YT.Bg)) {
            Scaffold(
                containerColor = YT.Bg,
                bottomBar = { BottomBar(navigator) },
            ) { pad ->
                NavHost(
                    nav, Routes.HOME, Modifier.padding(pad).consumeWindowInsets(pad),
                    // native fade-through (also drives the predictive back gesture preview)
                    enterTransition = { fadeIn(tween(220, delayMillis = 60)) + scaleIn(tween(260), initialScale = 0.96f) },
                    exitTransition = { fadeOut(tween(120)) },
                    popEnterTransition = { fadeIn(tween(220, delayMillis = 40)) },
                    popExitTransition = { fadeOut(tween(160)) + scaleOut(tween(220), targetScale = 0.94f) },
                ) {
                    composable(Routes.HOME) { HomeScreen() }
                    composable("${Routes.SHORTS}?id={id}", arguments = listOf(navArgument("id") { type = NavType.StringType; nullable = true })) {
                        ShortsScreen(it.arguments?.getString("id"))
                    }
                    composable(Routes.SUBSCRIPTIONS) { SubscriptionsScreen() }
                    composable("channels") { SubscribedChannelsScreen() }
                    composable(Routes.YOU) { YouScreen() }
                    composable("search?q={q}", arguments = listOf(navArgument("q") { type = NavType.StringType; nullable = true })) {
                        SearchScreen(it.arguments?.getString("q"))
                    }
                    composable(Routes.NOTIFICATIONS) { NotificationsScreen() }
                    composable("channel/{id}") { ChannelScreen(Uri.decode(it.arguments?.getString("id")!!)) }
                    composable("playlist/{id}") { PlaylistScreen(Uri.decode(it.arguments?.getString("id")!!)) }
                    composable(Routes.SETTINGS) { SettingsScreen() }
                    composable(Routes.LOGIN) { LoginScreen() }
                }
            }
            WatchPanel(bottomBarHeight = BottomBarHeight)
            com.dew.ytclone.ui.components.GlobalVideoSheets()
            UpdateDialog()
        }
    }
}

@Composable
private fun BottomBar(navigator: Navigator) {
    val entry by navigator.nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    val account by Session.account.collectAsState()

    fun go(r: String) {
        Watch.minimize()
        if (r == Routes.HOME) { if (!navigator.nav.popBackStack(Routes.HOME, false)) navigator.nav.navigate(Routes.HOME); return }
        navigator.nav.navigate(r) {
            popUpTo(Routes.HOME) { saveState = false }
            launchSingleTop = true
        }
    }

    // real app: icon-only bar on a dark gradient, no divider
    Column(Modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color(0xFF161616), androidx.compose.ui.graphics.Color(0xFF0F0F0F))))) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().height(BottomBarHeight),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val home = route == Routes.HOME
            val shorts = route.startsWith(Routes.SHORTS)
            val subs = route == Routes.SUBSCRIPTIONS
            val you = route == Routes.YOU
            NavItem("Home", home, { go(Routes.HOME) }) {
                Icon(if (home) Icons.Filled.Home else Icons.Outlined.Home, null, tint = YT.Text, modifier = Modifier.size(30.dp))
            }
            NavItem("Shorts", shorts, { go(Routes.SHORTS) }) {
                Icon(painterResource(if (shorts) R.drawable.ic_shorts_filled else R.drawable.ic_shorts_outline), null, tint = YT.Text, modifier = Modifier.size(30.dp))
            }
            NavItem("Subscriptions", subs, { go(Routes.SUBSCRIPTIONS) }) {
                Icon(if (subs) Icons.Filled.Subscriptions else Icons.Outlined.Subscriptions, null, tint = YT.Text, modifier = Modifier.size(28.dp))
            }
            NavItem("You", you, { go(Routes.YOU) }) {
                Avatar(account?.avatar, 30.dp, account?.name ?: "Y",
                    if (you) Modifier.border(2.dp, YT.Text, CircleShape) else Modifier)
            }
        }
    }
}

@Composable
private fun RowScope.NavItem(label: String, selected: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    Column(
        Modifier.weight(1f).fillMaxHeight().clickable(
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
            indication = ripple(bounded = false, radius = 30.dp, color = YT.Text),
        ) {
            Haptics.tick(view)
            // real app: the icon pops when tapped
            scope.launch { scale.snapTo(0.82f); scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 700f)) }
            onClick()
        },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }) { icon() }
    }
}
