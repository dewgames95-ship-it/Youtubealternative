package com.dew.ytclone.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.dew.ytclone.MainActivity
import com.dew.ytclone.R
import com.dew.ytclone.data.auth.AuthStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Every ~30 min checks the account's notifications and posts new uploads; tap opens the video in the app. */
class UploadsJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { check(this@UploadsJob) }
            jobFinished(params, false)
        }
        return true
    }
    override fun onStopJob(params: JobParameters) = true

    companion object {
        private const val CH = "uploads"
        fun schedule(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            if (js.getPendingJob(77) != null) return
            js.schedule(JobInfo.Builder(77, ComponentName(ctx, UploadsJob::class.java))
                .setPeriodic(30 * 60 * 1000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build())
        }

        suspend fun check(ctx: Context) {
            if (!AuthStore.loggedIn.value) return
            val sp = ctx.getSharedPreferences("uploads", Context.MODE_PRIVATE)
            val seen = sp.getStringSet("seen", emptySet())!!.toMutableSet()
            val first = seen.isEmpty()
            val items = Repository.notifications().items.filter { it.videoId != null }
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH, "New uploads", NotificationManager.IMPORTANCE_DEFAULT))
            items.filter { it.id !in seen }.take(5).forEach { n ->
                if (!first) {
                    val i = Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
                        .setData(Uri.parse("https://www.youtube.com/watch?v=${n.videoId}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val pi = PendingIntent.getActivity(ctx, n.id.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    runCatching {
                        nm.notify(n.id.hashCode(), NotificationCompat.Builder(ctx, CH).setSmallIcon(R.drawable.ic_shorts)
                            .setContentTitle("New video").setContentText(n.text)
                            .setStyle(NotificationCompat.BigTextStyle().bigText(n.text))
                            .setContentIntent(pi).setAutoCancel(true).build())
                    }
                }
            }
            seen += items.map { it.id }
            sp.edit().putStringSet("seen", seen.toList().takeLast(200).toSet()).apply()
        }
    }
}
