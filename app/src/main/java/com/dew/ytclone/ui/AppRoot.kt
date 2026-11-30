package com.dew.ytclone.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.VideoCall
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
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
                NavHost(nav, Routes.HOME, Modifier.padding(pad).consumeWindowInsets(pad)) {
                    composable(Routes.HOME) { HomeScreen() }
                    composable("${Routes.SHORTS}?id={id}", arguments = listOf(navArgument("id") { type = NavType.StringType; nullable = true })) {
                        ShortsScreen(it.arguments?.getString("id"))
                    }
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
            UpdateDialog()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BottomBar(navigator: Navigator) {
    val entry by navigator.nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    val account by Session.account.collectAsState()
    var createOpen by remember { mutableStateOf(false) }
    val ctx = LocalContext.current

    fun go(r: String) {
        Watch.minimize()
        navigator.nav.navigate(r) {
            popUpTo(Routes.HOME) { saveState = true }
            launchSingleTop = true; restoreState = true
        }
    }

    Column(Modifier.background(YT.Bg)) {
        HorizontalDivider(color = YT.Divider.copy(alpha = 0.4f), thickness = 0.5.dp)
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().height(BottomBarHeight),
            horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically
        ) {
            NavIcon(if (route == Routes.HOME) Icons.Filled.Home else Icons.Outlined.Home) { go(Routes.HOME) }
            Box(Modifier.weight(1f).fillMaxHeight().clickable { go(Routes.SHORTS) }, contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_shorts_outline), null, tint = YT.Text, modifier = Modifier.size(28.dp))
            }
            NavIcon(Icons.Outlined.AddCircleOutline) { createOpen = true }
            Box(Modifier.weight(1f).fillMaxHeight().clickable { go(Routes.YOU) }, contentAlignment = Alignment.Center) {
                Avatar(account?.avatar, 30.dp, account?.name ?: "Y",
                    if (route == Routes.YOU) Modifier.border(2.dp, YT.Text, androidx.compose.foundation.shape.CircleShape) else Modifier)
            }
        }
    }

    if (createOpen) ModalBottomSheet(onDismissRequest = { createOpen = false }, containerColor = YT.Surface) {
        Text("Create", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        listOf(
            Triple(Icons.Outlined.Upload, "Upload a video", "https://studio.youtube.com"),
            Triple(Icons.Outlined.VideoCall, "Create a Short", "https://www.youtube.com/upload"),
            Triple(Icons.Outlined.LiveTv, "Go live", "https://studio.youtube.com/channel/UC/livestreaming"),
        ).forEach { (icon, label, url) ->
            Row(Modifier.fillMaxWidth().clickable {
                createOpen = false
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = YT.Text); Spacer(Modifier.width(16.dp)); Text(label)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun RowScope.NavIcon(icon: ImageVector, onClick: () -> Unit) {
    Box(Modifier.weight(1f).fillMaxHeight().clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = YT.Text, modifier = Modifier.size(28.dp))
    }
}
