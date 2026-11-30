package com.dew.ytclone.update

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.dew.ytclone.ui.theme.YT
import kotlinx.coroutines.launch

@Composable
fun UpdateDialog() {
    val st by UpdateManager.state.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val info = when (val s = st) {
        is UpdateState.Available -> s.info
        is UpdateState.Downloading -> s.info
        is UpdateState.ReadyToInstall -> s.info
        is UpdateState.Failed -> s.info
        UpdateState.Idle -> return
    }
    AlertDialog(
        onDismissRequest = { if (st is UpdateState.Available || st is UpdateState.Failed) UpdateManager.dismiss() },
        containerColor = YT.Surface,
        title = { Text("Update available") },
        text = {
            Column {
                Text("Version ${info.versionName}", style = MaterialTheme.typography.titleSmall)
                if (info.notes.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(info.notes, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState()))
                }
                when (val s = st) {
                    is UpdateState.Downloading -> {
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth(), color = YT.Red)
                        Text("Downloading ${(s.progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                    }
                    is UpdateState.Failed -> { Spacer(Modifier.height(8.dp)); Text(s.error, color = YT.Red) }
                    is UpdateState.ReadyToInstall -> { Spacer(Modifier.height(8.dp)); Text("Tap Install. The app will close while updating, then reopen it (a notification will appear).", style = MaterialTheme.typography.bodySmall) }
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (val s = st) {
                is UpdateState.Available, is UpdateState.Failed -> TextButton(onClick = {
                    if (!UpdateManager.canInstall(ctx)) UpdateManager.openInstallPermission(ctx)
                    else scope.launch { UpdateManager.download(ctx, info) }
                }) { Text(if (UpdateManager.canInstall(ctx)) "Update now" else "Allow install", color = YT.Blue) }
                is UpdateState.ReadyToInstall -> TextButton(onClick = { UpdateManager.install(ctx, s.file) }) { Text("Install", color = YT.Blue) }
                else -> {}
            }
        },
        dismissButton = {
            if (st is UpdateState.Available || st is UpdateState.Failed || st is UpdateState.ReadyToInstall)
                TextButton(onClick = { UpdateManager.dismiss() }) { Text("Later", color = YT.TextSecondary) }
        },
    )
}
