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
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseInfo(
    val tagName: String,
    val releaseTitle: String,
    val notes: String,
    val downloadUrl: String,
    val isNewer: Boolean,
)

/**
 * Checks GitHub Releases for newer APK versions and delivers standard local
 * update notifications. Opens the release/APK URL via zero-permission
 * ACTION_VIEW so the app remains compliant with Google Play Creator Program.
 */
object AppUpdateChecker {

    private const val CHANNEL_ID = "velodrive_updates"
    private const val NOTIFICATION_ID = 7042
    private const val USER_AGENT = "VeloDrive-UpdateChecker/1.0"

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
            connectTimeout = 5500
            readTimeout = 6500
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
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    val assetName = asset.optString("name", "")
                    if (assetName.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = asset.optString("browser_download_url", htmlUrl)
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
                isNewer = isNewer,
            )
        }.also {
            conn.disconnect()
        }
    }

    fun postUpdateNotification(context: Context, release: ReleaseInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannel(context)

        val openIntent = Intent(Intent.ACTION_VIEW, Uri.parse(release.downloadUrl)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Yeni Güncelleme: ${release.tagName}")
            .setContentText("İndirmek ve üzerine yüklemek için dokunun.")
            .setStyle(NotificationCompat.BigTextStyle().bigText(release.notes))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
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
                description = "GitHub üzerinden yayınlanan yeni VeloDrive sürümlerini bildirir."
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
