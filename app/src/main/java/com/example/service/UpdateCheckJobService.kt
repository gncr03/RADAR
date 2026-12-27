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
 * Periodically checks GitHub Releases in the background (even when the app is closed
 * or after reboot). When a new version is published, posts a high-priority notification
 * and automatically downloads the APK so the driver can install it over the existing
 * app with one tap.
 */
class UpdateCheckJobService : JobService() {

    private val jobScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters?): Boolean {
        jobScope.launch {
            runCatching {
                val prefs = CockpitPreferences(applicationContext)
                val settings = prefs.settingsFlow.first()
                if (!settings.autoCheckUpdates || settings.githubRepo.isBlank()) {
                    return@runCatching
                }
                val result = AppUpdateChecker.checkLatestRelease(settings.githubRepo)
                val release = result.getOrNull() ?: return@runCatching
                if (!release.isNewer) return@runCatching

                if (release.isApkDirectAsset && settings.autoDownloadUpdates) {
                    AppUpdateChecker.postUpdateAvailableNotification(applicationContext, release)
                    val dl = AppUpdateChecker.downloadApk(
                        context = applicationContext,
                        release = release,
                        onProgress = {},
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
        private const val PERIOD_MS = 30L * 60L * 1000L // Check every 30 minutes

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
