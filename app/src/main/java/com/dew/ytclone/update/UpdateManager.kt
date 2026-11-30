package com.dew.ytclone.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.dew.ytclone.BuildConfig
import com.dew.ytclone.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File

data class UpdateInfo(val versionCode: Int, val versionName: String, val notes: String, val apkUrl: String, val size: Long)

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
    data class ReadyToInstall(val info: UpdateInfo, val file: File) : UpdateState
    data class Failed(val info: UpdateInfo, val error: String) : UpdateState
}

/**
 * In-app updater. CI publishes every push to `main` as a GitHub Release tagged v<versionCode>
 * with the signed APK attached. The app compares tags and installs the new APK in-app.
 */
object UpdateManager {
    val state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    private var lastCheck = 0L
    private var dismissedCode = 0

    suspend fun check(force: Boolean = false): UpdateInfo? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!force && now - lastCheck < 10 * 60_000) return@withContext null
        lastCheck = now
        runCatching {
            val req = Request.Builder()
                .url("https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "ytclone-updater")
                .build()
            Http.client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@use null
                val j = JSONObject(r.body!!.string())
                val code = j.optString("tag_name").removePrefix("v").toIntOrNull() ?: return@use null
                val assets = j.optJSONArray("assets") ?: return@use null
                val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                    .firstOrNull { it.optString("name").endsWith(".apk") } ?: return@use null
                UpdateInfo(code, j.optString("name").ifEmpty { "v$code" }, j.optString("body"),
                    apk.optString("browser_download_url"), apk.optLong("size"))
            }
        }.getOrNull()?.takeIf { it.versionCode > BuildConfig.VERSION_CODE }?.also {
            if (force || it.versionCode != dismissedCode) state.value = UpdateState.Available(it)
        }
    }

    fun dismiss() {
        (state.value as? UpdateState.Available)?.let { dismissedCode = it.info.versionCode }
        state.value = UpdateState.Idle
    }

    suspend fun download(ctx: Context, info: UpdateInfo) = withContext(Dispatchers.IO) {
        state.value = UpdateState.Downloading(info, 0f)
        runCatching {
            val dir = File(ctx.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val out = File(dir, "update-${info.versionCode}.apk")
            Http.client.newCall(Request.Builder().url(info.apkUrl).header("User-Agent", "ytclone-updater").build()).execute().use { r ->
                if (!r.isSuccessful) error("HTTP ${r.code}")
                val body = r.body!!
                val total = body.contentLength().takeIf { it > 0 } ?: info.size
                body.byteStream().use { input ->
                    out.outputStream().use { os ->
                        val buf = ByteArray(64 * 1024); var done = 0L; var n: Int
                        while (input.read(buf).also { n = it } > 0) {
                            os.write(buf, 0, n); done += n
                            if (total > 0) state.value = UpdateState.Downloading(info, done.toFloat() / total)
                        }
                    }
                }
            }
            out
        }.onSuccess { state.value = UpdateState.ReadyToInstall(info, it); install(ctx, it) }
            .onFailure { state.value = UpdateState.Failed(info, it.message ?: "Download failed") }
    }

    fun canInstall(ctx: Context) = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(ctx: Context) {
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Installs via PackageInstaller session -> system shows a single "Update" confirmation. */
    fun install(ctx: Context, apk: File) {
        if (!canInstall(ctx)) { openInstallPermission(ctx); return }
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            s.openWrite("base.apk", 0, apk.length()).use { os -> apk.inputStream().use { it.copyTo(os) }; s.fsync(os) }
            val intent = Intent(ctx, InstallReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(PendingIntent.getBroadcast(ctx, id, intent, flags).intentSender)
        }
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Install failed"
                (UpdateManager.state.value as? UpdateState.ReadyToInstall)?.let {
                    UpdateManager.state.value = UpdateState.Failed(it.info, msg)
                }
            }
        }
    }
}

/** Fired by Android right after this app was updated: show a "tap to open" notification (the old process was killed by the install). */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel("updates") == null)
            nm.createNotificationChannel(android.app.NotificationChannel("updates", "App updates", android.app.NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, 0,
            Intent(ctx, com.dew.ytclone.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val n = androidx.core.app.NotificationCompat.Builder(ctx, "updates")
            .setSmallIcon(com.dew.ytclone.R.drawable.ic_shorts)
            .setContentTitle("YouTube updated to v${BuildConfig.VERSION_NAME} ✅")
            .setContentText("Tap to open")
            .setContentIntent(open).setAutoCancel(true)
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
            .build()
        runCatching { nm.notify(99, n) }
        // also try to reopen the app directly (allowed on some Android versions)
        runCatching { ctx.startActivity(Intent(ctx, com.dew.ytclone.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
