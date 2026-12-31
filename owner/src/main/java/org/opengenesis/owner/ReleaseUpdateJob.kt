package org.opengenesis.owner

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.app.ActivityManager
import android.app.Notification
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
import java.time.Duration
import java.time.ZonedDateTime
import kotlinx.coroutines.*
import org.opengenesis.core.ReleaseCheck
import org.opengenesis.core.ReleaseInfo
import org.opengenesis.core.ReleaseWindow

internal fun updateNotificationsEnabled(automatic: Boolean, alerts: Boolean) = automatic && alerts

/** App-wide, independent of the active garage profile and vehicle credentials. */
internal object ReleaseUpdates {
    var revision by androidx.compose.runtime.mutableIntStateOf(0)
        private set
    private const val JOB = 18450
    private const val ALERT = 18450
    private const val CHANNEL = "release_updates"
    private fun prefs(c: Context) = c.getSharedPreferences("release_updates", Context.MODE_PRIVATE)
    fun automatic(c: Context) = prefs(c).getBoolean("automatic", true)
    fun alerts(c: Context) = prefs(c).getBoolean("alerts", true)
    fun enabled(c: Context) = updateNotificationsEnabled(automatic(c), alerts(c))
    private fun manager(c: Context) = c.getSystemService(NotificationManager::class.java)

    fun configure(c: Context, enabled: Boolean) = configure(c, enabled, enabled)

    fun configure(c: Context, automatic: Boolean, alerts: Boolean) {
        prefs(c).edit().putBoolean("automatic", automatic).putBoolean("alerts", alerts).apply()
        if (!automatic || !alerts) manager(c).cancel(ALERT)
        revision++
        schedule(c, replace = true)
    }

    fun schedule(c: Context, replace: Boolean = false, retry: Boolean = false) {
        val scheduler = c.getSystemService(JobScheduler::class.java)
        if (!enabled(c)) {
            scheduler.cancel(JOB)
            return
        }
        if (!replace && scheduler.getPendingJob(JOB) != null) return
        val now = ZonedDateTime.now()
        val next = ReleaseWindow.next(now, retry)
        val job = JobInfo.Builder(JOB, ComponentName(c, ReleaseUpdateJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency(Duration.between(now, next).toMillis())
            .setPersisted(true)
            .build()
        scheduler.schedule(job)
    }

    fun cached(c: Context): ReleaseInfo? {
        val p = prefs(c)
        val version = p.getString("version", null) ?: return null
        if (!ReleaseCheck.isNewerVersion(appVersionName(c), version)) return null
        val page = p.getString("page", null) ?: return null
        val download = p.getString("download", null) ?: return null
        if (!ReleaseCheck.isSafeRepoUrl(page) || !ReleaseCheck.isSafeRepoUrl(download)) return null
        return ReleaseInfo("v$version", version, p.getString("notes", "").orEmpty(), download, page)
    }

    suspend fun checkToday(c: Context): UpdateCheckState {
        val day = java.time.LocalDate.now().toString()
        val p = prefs(c)
        val installed = appVersionName(c)
        if (p.getString("checkedDay", null) == day && p.getString("installed", null) == installed) {
            return cached(c)?.let { UpdateCheckState.Available(it) } ?: UpdateCheckState.UpToDate(installed)
        }
        return UpdateChecker.checkLatest(installed)
    }

    fun record(c: Context, result: UpdateCheckState) {
        val editor = prefs(c).edit()
        when (result) {
            is UpdateCheckState.Available -> with(result.release) {
                editor.putString("version", versionName).putString("notes", releaseNotes)
                    .putString("page", releasePageUrl).putString("download", downloadUrl)
            }
            is UpdateCheckState.UpToDate -> {
                editor.remove("version").remove("notes").remove("page").remove("download")
                manager(c).cancel(ALERT)
            }
            else -> return
        }
        editor.putString("checkedDay", java.time.LocalDate.now().toString())
            .putString("installed", appVersionName(c)).apply()
        revision++
    }

    fun busy(): Boolean {
        val process = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(process)
        return process.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE ||
            VehicleActionJob.hasActiveWork() || MainActivity.hasVehicleWork()
    }

    fun notificationsAllowed(c: Context): Boolean {
        val nm = manager(c)
        return nm.areNotificationsEnabled() &&
            nm.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun notifyOnce(c: Context, release: ReleaseInfo) {
        val p = prefs(c)
        val version = release.versionName
        if (!automatic(c) || !alerts(c) || !notificationsAllowed(c)) return
        if (p.getString("notified", null)?.let { ReleaseCheck.compareSemVer(version, it) <= 0 } == true) return
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val nm = manager(c)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "App updates",
            NotificationManager.IMPORTANCE_LOW).apply {
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        })
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(release.releasePageUrl))
        val tap = PendingIntent.getActivity(c, ALERT, intent, PendingIntent.FLAG_IMMUTABLE)
        val body = "Version $version is available. Tap to see what's new."
        val notification = Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_opengenesis)
            .setContentTitle("OpenGenesis update")
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(tap)
            .build()
        if (!ReleaseWindow.open(ZonedDateTime.now()) || busy()) return
        try {
            nm.notify(ALERT, notification)
            p.edit().putString("notified", version).apply()
        } catch (_: SecurityException) {
            // Permission was revoked. Keep the in-app indicator.
        }
    }
}

class ReleaseUpdateJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = scope.launch {
            var retry = false
            try {
                if (!ReleaseUpdates.enabled(this@ReleaseUpdateJob) ||
                    !ReleaseWindow.open(ZonedDateTime.now())) return@launch
                if (ReleaseUpdates.busy()) {
                    retry = true
                    return@launch
                }
                val result = ReleaseUpdates.checkToday(this@ReleaseUpdateJob)
                ensureActive()
                if (!ReleaseUpdates.enabled(this@ReleaseUpdateJob)) return@launch
                ReleaseUpdates.record(this@ReleaseUpdateJob, result)
                if (result is UpdateCheckState.Available) {
                    retry = ReleaseUpdates.busy()
                    if (!retry) ReleaseUpdates.notifyOnce(this@ReleaseUpdateJob, result.release)
                }
            } finally {
                if (isActive) {
                    jobFinished(params, false)
                    ReleaseUpdates.schedule(this@ReleaseUpdateJob, replace = true, retry = retry)
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return ReleaseUpdates.enabled(this)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
