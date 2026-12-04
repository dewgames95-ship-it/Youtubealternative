package com.dew.ytclone.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dew.ytclone.BuildConfig
import com.dew.ytclone.data.Prefs
import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.ui.LocalNavigator
import com.dew.ytclone.ui.Session
import com.dew.ytclone.ui.screens.you.BackTopBar
import com.dew.ytclone.ui.theme.YT
import com.dew.ytclone.update.UpdateManager
import kotlinx.coroutines.launch

private val QUALITIES = listOf("auto" to "Auto 720p–1080p+ (recommended)", "high" to "Higher picture quality", "saver" to "Data saver", "2160" to "2160p", "1440" to "1440p", "1080" to "1080p", "720" to "720p", "480" to "480p")

@Composable
fun SettingsScreen() {
    val nav = LocalNavigator.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val loggedIn by AuthStore.loggedIn.collectAsState()
    val account by Session.account.collectAsState()

    var quality by remember { mutableStateOf(Prefs.defaultQuality) }
    var autoplay by remember { mutableStateOf(Prefs.autoplay) }
    var qualityDialog by remember { mutableStateOf(false) }
    var signOutDialog by remember { mutableStateOf(false) }
    var cookiesDialog by remember { mutableStateOf(false) }
    var aboutDialog by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

    Column(Modifier.fillMaxSize().background(YT.Bg)) {
        BackTopBar("Settings", onBack = { nav.back() }, background = YT.Bg)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            SettingRow(
                Icons.Outlined.AccountCircle, "Account",
                if (loggedIn) (account?.name ?: "Signed in") + " · Tap to sign out" else "Not signed in · Tap to sign in",
            ) { if (loggedIn) signOutDialog = true else nav.login() }
            SettingRow(Icons.Outlined.HighQuality, "Default video quality", QUALITIES.firstOrNull { it.first == quality }?.second ?: "Auto 720p–1080p+ (recommended)") { qualityDialog = true }
            SettingRow(Icons.Outlined.PlayCircleOutline, "Autoplay", "Play the next video automatically", trailing = {
                Switch(checked = autoplay, onCheckedChange = { autoplay = it; Prefs.autoplay = it })
            }) { autoplay = !autoplay; Prefs.autoplay = autoplay }
            SettingRow(Icons.Outlined.SystemUpdate, "Check for updates",
                if (checking) "Checking..." else "Version ${BuildConfig.VERSION_NAME}") {
                if (checking) return@SettingRow
                checking = true
                scope.launch {
                    val r = runCatching { UpdateManager.check(force = true) }.getOrNull()
                    checking = false
                    if (r == null) toast("You're on the latest version")
                }
            }
            SettingRow(Icons.Outlined.Cookie, "Paste cookies (advanced)", "Sign in manually if Google refuses the login page") { cookiesDialog = true }
            SettingRow(Icons.Outlined.History, "Clear search history", "") {
                Prefs.clearSearchHistory(); toast("Search history cleared")
            }
            SettingRow(Icons.Outlined.Info, "About", "YT Clone ${BuildConfig.VERSION_NAME}") { aboutDialog = true }
        }
    }

    if (qualityDialog) AlertDialog(
        onDismissRequest = { qualityDialog = false }, containerColor = YT.Surface,
        title = { Text("Default video quality", color = YT.Text) },
        text = {
            Column {
                QUALITIES.forEach { (k, label) ->
                    Row(Modifier.fillMaxWidth().clickable { quality = k; Prefs.defaultQuality = k; qualityDialog = false }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = quality == k, onClick = { quality = k; Prefs.defaultQuality = k; qualityDialog = false })
                        Text(label, color = YT.Text, fontSize = 16.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton({ qualityDialog = false }) { Text("Cancel", color = YT.Blue) } },
    )

    if (signOutDialog) AlertDialog(
        onDismissRequest = { signOutDialog = false }, containerColor = YT.Surface,
        title = { Text("Sign out?", color = YT.Text) },
        text = { Text("You will need to sign in again to see your history and subscriptions.", color = YT.TextSecondary) },
        confirmButton = {
            TextButton({
                signOutDialog = false
                AuthStore.logout()
                scope.launch { Session.refresh() }
            }) { Text("Sign out", color = YT.Blue) }
        },
        dismissButton = { TextButton({ signOutDialog = false }) { Text("Cancel", color = YT.Blue) } },
    )

    if (cookiesDialog) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { cookiesDialog = false }, containerColor = YT.Surface,
            title = { Text("Paste cookies", color = YT.Text) },
            text = {
                Column {
                    Text(
                        "For users whose Google login page refuses the in-app browser. Sign in on youtube.com in another browser, " +
                            "copy the request Cookie header (it must include SAPISID) and paste it here.",
                        color = YT.TextSecondary, fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 220.dp),
                        placeholder = { Text("SID=...; SAPISID=...; ...") },
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = YT.Text, unfocusedTextColor = YT.Text),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    cookiesDialog = false
                    AuthStore.setCookies(text)
                    scope.launch { Session.refresh() }
                    toast(if (AuthStore.loggedIn.value) "Signed in" else "No SAPISID cookie found")
                }, enabled = text.isNotBlank()) { Text("Save", color = YT.Blue) }
            },
            dismissButton = { TextButton({ cookiesDialog = false }) { Text("Cancel", color = YT.Blue) } },
        )
    }

    if (aboutDialog) AlertDialog(
        onDismissRequest = { aboutDialog = false }, containerColor = YT.Surface,
        title = { Text("About", color = YT.Text) },
        text = { Text("A personal YouTube client.\nVersion ${BuildConfig.VERSION_NAME}", color = YT.TextSecondary) },
        confirmButton = { TextButton({ aboutDialog = false }) { Text("OK", color = YT.Blue) } },
    )
}

@Composable
private fun SettingRow(
    icon: ImageVector, title: String, subtitle: String,
    trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = YT.Text, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(24.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = YT.Text, fontSize = 16.sp)
            if (subtitle.isNotEmpty()) Text(subtitle, color = YT.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
        }
        trailing?.invoke()
    }
}
