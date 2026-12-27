package com.example.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseInfo(
    val tagName: String,
    val releaseTitle: String,
    val notes: String,
    val downloadUrl: String,
    val isApkDirectAsset: Boolean,
    val isNewer: Boolean,
)

/**
 * Checks GitHub Releases, downloads new APK versions with live progress
 * notifications, validates the APK archive, and launches the Android system
 * package installer to upgrade in place over the existing app without uninstalling.
 */
object AppUpdateChecker {

    private const val CHANNEL_ID = "velodrive_updates"
    private const val NOTIFICATION_ID = 7042
    private const val PROGRESS_NOTIFICATION_ID = 7043
    private const val USER_AGENT = "VeloDrive-AutoUpdater/1.0"
    private const val APK_MIME = "application/vnd.android.package-archive"
    private const val MIN_VALID_APK_BYTES = 100_000L

    suspend fun checkLatestRelease(githubRepo: String): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        val cleanedRepo = normalizeRepoPath(githubRepo)
        if (!cleanedRepo.contains("/") || cleanedRepo.startsWith("/") || cleanedRepo.endsWith("/")) {
            return@withContext Result.failure(
                IllegalArgumentException("Geçerli bir GitHub depo adı girin (ör. kullanici/velodrive).")
            )
        }

        val apiUrl = "https://api.github.com/repos/$cleanedRepo/releases/latest"
        val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/vnd.github+json")
            connectTimeout = 6000
            readTimeout = 7000
        }

        runCatching {
            val code = conn.responseCode
            if (code == 404) {
                error("Bu depoda henüz yayınlanmış bir sürüm (Release) bulunamadı.")
            }
            if (code !in 200..299) {
                error("GitHub sürüm kontrolü başarısız oldu (HTTP $code).")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name", "v1.0.0")
            val name = json.optString("name", tag).ifBlank { tag }
            val notes = json.optString("body", "Yeni sürüm GitHub üzerinde hazır.").trim()
            val htmlUrl = json.optString("html_url", "https://github.com/$cleanedRepo/releases/latest")

            var apkUrl = htmlUrl
            var hasDirectApk = false
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    val assetName = asset.optString("name", "")
                    if (assetName.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = asset.optString("browser_download_url", htmlUrl)
                        hasDirectApk = true
                        break
                    }
                }
            }

            val isNewer = isRemoteVersionNewer(tag, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
            ReleaseInfo(
                tagName = tag,
                releaseTitle = name,
                notes = notes.take(300),
                downloadUrl = apkUrl,
                isApkDirectAsset = hasDirectApk,
                isNewer = isNewer,
            )
        }.also {
            conn.disconnect()
        }
    }

    suspend fun downloadApk(
        context: Context,
        release: ReleaseInfo,
        onProgress: (Int) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Clean up any stale APK files from previous updates
            updatesDir.listFiles()?.forEach { runCatching { it.delete() } }

            val safeTag = release.tagName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val targetFile = File(updatesDir, "velodrive-$safeTag.apk")

            val conn = openFollowingRedirects(release.downloadUrl)
            try {
                if (conn.responseCode !in 200..299) {
                    error("APK indirilemedi (HTTP ${conn.responseCode}).")
                }
                val totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: -1L
                var downloaded = 0L
                var lastPct = -1

                postDownloadProgressNotification(context, release.tagName, 0)

                conn.inputStream.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastPct && (pct % 5 == 0 || pct == 100)) {
                                    lastPct = pct
                                    onProgress(pct)
                                    postDownloadProgressNotification(context, release.tagName, pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
            } finally {
                conn.disconnect()
                cancelProgressNotification(context)
            }

            if (!isValidApkFile(targetFile)) {
                runCatching { targetFile.delete() }
                error("İndirilen dosya geçerli bir APK değil.")
            }
            onProgress(100)
            targetFile
        }
    }

    private fun openFollowingRedirects(startUrl: String): HttpURLConnection {
        var currentUrl = startUrl
        repeat(6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/octet-stream, $APK_MIME, */*")
                connectTimeout = 10_000
                readTimeout = 30_000
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) error("İndirme yönlendirme adresi boş.")
                currentUrl = URL(URL(currentUrl), loc).toString()
            } else {
                return conn
            }
        }
        error("Çok fazla yönlendirme (redirect) oluştu.")
    }

    private fun isValidApkFile(file: File): Boolean {
        if (!file.exists() || file.length() < MIN_VALID_APK_BYTES) return false
        return runCatching {
            file.inputStream().use { ins ->
                val header = ByteArray(4)
                ins.read(header) == 4 &&
                    header[0] == 'P'.code.toByte() &&
                    header[1] == 'K'.code.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
            }
        }.getOrDefault(false)
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
            }
        }
    }

    fun buildInstallIntent(context: Context, apkFile: File): Intent {
        val apkUri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, APK_MIME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
        }
    }

    /**
     * Launches the Android system package installer to install the downloaded APK
     * directly over the existing app (preserving all data & settings).
     * Returns true if launched, false if permission is needed or launch failed.
     */
    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists()) return false
        if (!canRequestPackageInstalls(context)) return false
        return runCatching {
            context.startActivity(buildInstallIntent(context, apkFile))
            true
        }.getOrDefault(false)
    }

    fun postReadyToInstallNotification(context: Context, tagName: String, apkFile: File) {
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)

        val contentIntent = if (canRequestPackageInstalls(context)) {
            buildInstallIntent(context, apkFile)
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
            } else {
                buildInstallIntent(context, apkFile)
            }
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            2,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val text = if (canRequestPackageInstalls(context)) {
            "Eski uygulamayı kaldırmadan üzerine yüklemek için dokunun."
        } else {
            "Kurulum izni verip üzerine yüklemek için dokunun."
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Güncelleme Hazır: $tagName")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    fun postUpdateAvailableNotification(context: Context, release: ReleaseInfo) {
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)

        val launchAppIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        } ?: Intent(Intent.ACTION_VIEW, Uri.parse(release.downloadUrl)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            1,
            launchAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Yeni Güncelleme: ${release.tagName}")
            .setContentText("Uygulamayı güncellemek için dokunun.")
            .setStyle(NotificationCompat.BigTextStyle().bigText(release.notes))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    private fun postDownloadProgressNotification(context: Context, tagName: String, progress: Int) {
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Güncelleme İndiriliyor: $tagName")
            .setContentText("%$progress")
            .setProgress(100, progress, progress == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(PROGRESS_NOTIFICATION_ID, notification)
        }
    }

    private fun cancelProgressNotification(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(PROGRESS_NOTIFICATION_ID)
        }
    }

    private fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun openDownloadInBrowser(context: Context, url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Uygulama Güncellemeleri",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "GitHub üzerinden yayınlanan yeni VeloDrive sürümlerini bildirir ve indirir."
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun normalizeRepoPath(input: String): String {
        return input.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removeSuffix(".git")
            .trim('/')
    }

    /**
     * Compares semantic tags like "v1.0.4" against current VERSION_NAME / VERSION_CODE.
     */
    fun isRemoteVersionNewer(remoteTag: String, currentName: String, currentCode: Int): Boolean {
        val remoteParts = remoteTag.trimStart('v', 'V')
            .split('.')
            .mapNotNull { it.filter(Char::isDigit).toIntOrNull() }
        val localParts = currentName.trimStart('v', 'V')
            .split('.')
            .mapNotNull { it.filter(Char::isDigit).toIntOrNull() }

        if (remoteParts.isEmpty()) return false
        val maxLen = maxOf(remoteParts.size, localParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val l = localParts.getOrElse(i) { 0 }
            if (r != l) return r > l
        }
        val remotePatch = remoteParts.getOrNull(2) ?: 0
        return remotePatch > currentCode
    }
}
