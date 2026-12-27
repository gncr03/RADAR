package com.example.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.example.data.CockpitPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Periodically checks GitHub Actions OTA releases in the background (even when
 * the app is closed or after car head unit reboot). When a newer build finishes,
 * posts a high-priority notification and automatically downloads + verifies the
 * APK so the driver can install it over the existing app with one tap.
 */
class UpdateCheckJobService : JobService() {

    private val jobScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters?): Boolean {
        jobScope.launch {
            runCatching {
                val prefs = CockpitPreferences(applicationContext)
                val settings = prefs.settingsFlow.first()
                val effectiveRepo = AppUpdateChecker.resolveEffectiveRepo(settings.githubRepo)
                if (!settings.autoCheckUpdates || effectiveRepo.isBlank()) {
                    return@runCatching
                }
                val result = AppUpdateChecker.checkLatestRelease(effectiveRepo)
                val release = result.getOrNull() ?: return@runCatching
                if (!release.isNewer) return@runCatching

                if (release.isApkDirectAsset && settings.autoDownloadUpdates) {
                    if (AppUpdateChecker.isDownloadInProgress()) return@runCatching
                    AppUpdateChecker.postUpdateAvailableNotification(applicationContext, release)
                    val dl = AppUpdateChecker.downloadApk(
                        context = applicationContext,
                        release = release,
                        onProgress = { _, _, _ -> },
                    )
                    dl.onSuccess { apkFile ->
                        AppUpdateChecker.postReadyToInstallNotification(
                            context = applicationContext,
                            tagName = release.tagName,
                            apkFile = apkFile,
                        )
                    }
                } else {
                    AppUpdateChecker.postUpdateAvailableNotification(applicationContext, release)
                }
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        jobScope.cancel()
        return true
    }

    override fun onDestroy() {
        jobScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val JOB_ID = 4291
        private const val PERIOD_MS = 15L * 60L * 1000L // Fastest allowed Android periodic check (15 min)

        fun schedule(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            val component = ComponentName(context, UpdateCheckJobService::class.java)
            val info = JobInfo.Builder(JOB_ID, component)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(PERIOD_MS)
                .setPersisted(true)
                .build()
            runCatching { scheduler.schedule(info) }
        }

        fun cancel(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            runCatching { scheduler.cancel(JOB_ID) }
        }
    }
}
