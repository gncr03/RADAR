package com.example.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class ReleaseInfo(
    val tagName: String,
    val releaseTitle: String,
    val notes: String,
    val downloadUrl: String,
    val isApkDirectAsset: Boolean,
    val isNewer: Boolean,
    val versionCode: Int? = null,
    val sha256: String? = null,
    val sizeBytes: Long = 0L,
    val source: String = "release",
)

sealed interface ApkVerificationResult {
    data class Valid(val versionName: String, val versionCode: Long) : ApkVerificationResult
    data class Invalid(val reason: String) : ApkVerificationResult
}

/**
 * Checks GitHub Actions releases via rate-limit-free `update-manifest.json`
 * (with GitHub REST API fallback), downloads APK builds with live progress,
 * verifies SHA-256 + package identity + signing certificate compatibility,
 * and launches the system package installer to update in place over the
 * existing installation without losing user data.
 */
object AppUpdateChecker {

    private const val CHANNEL_ID = "velodrive_updates"
    private const val NOTIFICATION_ID = 7042
    private const val PROGRESS_NOTIFICATION_ID = 7043
    private const val USER_AGENT = "VeloDrive-OTA-Updater/1.1"
    private const val APK_MIME = "application/vnd.android.package-archive"
    private const val MANIFEST_ASSET_NAME = "update-manifest.json"
    private const val MIN_VALID_APK_BYTES = 100_000L

    private val downloadMutex = Mutex()
    @Volatile
    private var activeDownloadRunning: Boolean = false

    fun isDownloadInProgress(): Boolean = activeDownloadRunning

    fun resolveEffectiveRepo(savedRepo: String): String {
        return savedRepo.trim().ifBlank { BuildConfig.GITHUB_REPO.trim() }
    }

    suspend fun checkLatestRelease(githubRepo: String): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        val cleanedRepo = normalizeRepoPath(githubRepo)
        if (!cleanedRepo.contains("/") || cleanedRepo.startsWith("/") || cleanedRepo.endsWith("/")) {
            return@withContext Result.failure(
                IllegalArgumentException("Geçerli bir GitHub depo adı girin (ör. kullanici/velodrive).")
            )
        }

        // 1. Fast path: rate-limit-free OTA manifest attached by GitHub Actions
        val manifestResult = fetchFromLatestManifest(cleanedRepo)
        if (manifestResult.isSuccess) {
            return@withContext manifestResult
        }

        // 2. Fallback: GitHub Releases REST API (also handles older releases without manifest)
        fetchFromReleasesApi(cleanedRepo)
    }

    private fun fetchFromLatestManifest(cleanedRepo: String): Result<ReleaseInfo> {
        val manifestUrl = "https://github.com/$cleanedRepo/releases/latest/download/$MANIFEST_ASSET_NAME"
        return runCatching {
            val conn = openFollowingRedirects(manifestUrl, accept = "application/json, */*", readTimeoutMs = 8_000)
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("OTA manifest bulunamadı (HTTP $code).")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                parseManifestJson(body, cleanedRepo)
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun parseManifestJson(body: String, cleanedRepo: String): ReleaseInfo {
        val json = JSONObject(body)
        val tag = json.optString("tagName", "").ifBlank { json.optString("versionName", "v1.0.0") }
        val versionCode = json.optInt("versionCode", -1).takeIf { it > 0 }
        val versionName = json.optString("versionName", tag.trimStart('v', 'V'))
        val title = json.optString("releaseTitle", "VeloDrive $tag").ifBlank { "VeloDrive $tag" }
        val notes = json.optString("notes", "GitHub Actions derlemesi tamamlandı.").trim()
        val apkUrl = json.optString("apkUrl", "").ifBlank {
            val fileName = json.optString("apkFileName", "")
            if (fileName.isNotBlank()) {
                "https://github.com/$cleanedRepo/releases/download/$tag/$fileName"
            } else {
                "https://github.com/$cleanedRepo/releases/latest"
            }
        }
        val sha256 = json.optString("sha256", "").trim().lowercase(Locale.ROOT).takeIf { it.length == 64 }
        val sizeBytes = json.optLong("sizeBytes", 0L).coerceAtLeast(0L)
        val isApk = apkUrl.endsWith(".apk", ignoreCase = true)

        val isNewer = isRemoteNewer(
            remoteVersionCode = versionCode,
            remoteTag = versionName.ifBlank { tag },
            currentName = BuildConfig.VERSION_NAME,
            currentCode = BuildConfig.VERSION_CODE,
        )

        return ReleaseInfo(
            tagName = tag,
            releaseTitle = title,
            notes = notes.take(360),
            downloadUrl = apkUrl,
            isApkDirectAsset = isApk,
            isNewer = isNewer,
            versionCode = versionCode,
            sha256 = sha256,
            sizeBytes = sizeBytes,
            source = "manifest",
        )
    }

    private fun fetchFromReleasesApi(cleanedRepo: String): Result<ReleaseInfo> {
        val apiUrl = "https://api.github.com/repos/$cleanedRepo/releases/latest"
        val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/vnd.github+json")
            connectTimeout = 7000
            readTimeout = 8000
        }

        return runCatching {
            val code = conn.responseCode
            if (code == 404) {
                error("Bu depoda henüz yayınlanmış bir GitHub derlemesi (Release) bulunamadı.")
            }
            if (code == 403) {
                error("GitHub API hız sınırına ulaşıldı. Birkaç dakika sonra tekrar deneyin.")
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
            var apkSize = 0L
            var hasDirectApk = false
            var manifestUrl: String? = null
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    val assetName = asset.optString("name", "")
                    val url = asset.optString("browser_download_url", "")
                    if (assetName.equals(MANIFEST_ASSET_NAME, ignoreCase = true) && url.isNotBlank()) {
                        manifestUrl = url
                    } else if (assetName.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                        apkUrl = url
                        apkSize = asset.optLong("size", 0L).coerceAtLeast(0L)
                        hasDirectApk = true
                    }
                }
            }

            if (manifestUrl != null) {
                runCatching {
                    val mConn = openFollowingRedirects(manifestUrl, accept = "application/json, */*", readTimeoutMs = 8_000)
                    try {
                        if (mConn.responseCode in 200..299) {
                            val mBody = mConn.inputStream.bufferedReader().use { it.readText() }
                            return@runCatching parseManifestJson(mBody, cleanedRepo)
                        }
                    } finally {
                        mConn.disconnect()
                    }
                }
            }

            val isNewer = isRemoteNewer(
                remoteVersionCode = null,
                remoteTag = tag,
                currentName = BuildConfig.VERSION_NAME,
                currentCode = BuildConfig.VERSION_CODE,
            )
            ReleaseInfo(
                tagName = tag,
                releaseTitle = name,
                notes = notes.take(360),
                downloadUrl = apkUrl,
                isApkDirectAsset = hasDirectApk,
                isNewer = isNewer,
                sizeBytes = apkSize,
                source = "api",
            )
        }.also {
            conn.disconnect()
        }
    }

    suspend fun downloadApk(
        context: Context,
        release: ReleaseInfo,
        onProgress: (percent: Int, downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        downloadMutex.withLock {
            activeDownloadRunning = true
            runCatching {
                val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
                val safeTag = release.tagName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val targetFile = File(updatesDir, "velodrive-$safeTag.apk")

                // Reuse already-downloaded file if it passes full integrity + signature verification
                if (targetFile.exists() &&
                    verifyApkForUpgrade(context, targetFile, release.sha256) is ApkVerificationResult.Valid
                ) {
                    val size = targetFile.length()
                    onProgress(100, size, size)
                    return@runCatching targetFile
                }

                // Clean up stale APKs/partial files safely inside the mutex
                updatesDir.listFiles()?.forEach { runCatching { it.delete() } }

                val tempFile = File.createTempFile("ota_${safeTag}_", ".part", updatesDir)

                val conn = openFollowingRedirects(
                    startUrl = release.downloadUrl,
                    accept = "application/octet-stream, $APK_MIME, */*",
                    readTimeoutMs = 60_000,
                )
                try {
                    if (conn.responseCode !in 200..299) {
                        error("APK indirilemedi (HTTP ${conn.responseCode}).")
                    }
                    val serverTotal = conn.contentLengthLong.takeIf { it > 0L } ?: release.sizeBytes
                    var downloaded = 0L
                    var lastPct = -1

                    postDownloadProgressNotification(context, release.tagName, 0)

                    conn.inputStream.use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(32 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                if (serverTotal > 0L) {
                                    val pct = ((downloaded * 100L) / serverTotal).toInt().coerceIn(0, 100)
                                    if (pct != lastPct && (pct % 4 == 0 || pct == 100)) {
                                        lastPct = pct
                                        onProgress(pct, downloaded, serverTotal)
                                        postDownloadProgressNotification(context, release.tagName, pct)
                                    }
                                }
                            }
                            output.flush()
                        }
                    }

                    // Detect truncated download when Content-Length is known
                    if (conn.contentLengthLong > 0L && downloaded < conn.contentLengthLong) {
                        error("İndirme eksik tamamlandı (${formatBytes(downloaded)} / ${formatBytes(conn.contentLengthLong)}). Tekrar deneyin.")
                    }
                } finally {
                    conn.disconnect()
                    cancelProgressNotification(context)
                }

                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    runCatching { tempFile.delete() }
                }

                val verification = verifyApkForUpgrade(context, targetFile, release.sha256)
                if (verification is ApkVerificationResult.Invalid) {
                    runCatching { targetFile.delete() }
                    error(verification.reason)
                }

                val finalSize = targetFile.length()
                onProgress(100, finalSize, finalSize)
                targetFile
            }.also {
                activeDownloadRunning = false
            }
        }
    }

    /**
     * Verifies archive integrity, optional SHA-256 hash, matching package name,
     * non-downgrading versionCode, and signing certificate match so in-place OTA
     * upgrades succeed cleanly without forcing uninstall.
     */
    fun verifyApkForUpgrade(
        context: Context,
        apkFile: File,
        expectedSha256: String? = null,
    ): ApkVerificationResult {
        if (!apkFile.exists() || apkFile.length() < MIN_VALID_APK_BYTES) {
            return ApkVerificationResult.Invalid("İndirilen APK dosyası eksik veya bozuk.")
        }
        val hasZipHeader = runCatching {
            apkFile.inputStream().use { ins ->
                val header = ByteArray(4)
                ins.read(header) == 4 &&
                    header[0] == 'P'.code.toByte() &&
                    header[1] == 'K'.code.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
            }
        }.getOrDefault(false)
        if (!hasZipHeader) {
            return ApkVerificationResult.Invalid("İndirilen dosya geçerli bir Android APK paketi değil.")
        }

        if (!expectedSha256.isNullOrBlank()) {
            val actualSha = computeSha256(apkFile)
            if (!actualSha.equals(expectedSha256.trim(), ignoreCase = true)) {
                return ApkVerificationResult.Invalid("APK doğrulama (SHA-256) başarısız oldu. Lütfen tekrar indirin.")
            }
        }

        val pm = context.packageManager
        val archiveInfo = getArchiveInfoWithSignatures(pm, apkFile.absolutePath)
            ?: return ApkVerificationResult.Invalid("APK paket bilgileri okunamadı.")

        if (archiveInfo.packageName != context.packageName) {
            return ApkVerificationResult.Invalid(
                "Paket adı uyuşmuyor (${archiveInfo.packageName}). Bu APK mevcut uygulamanın üzerine kurulamaz."
            )
        }

        val remoteCode = getVersionCodeCompat(archiveInfo)
        val localCode = BuildConfig.VERSION_CODE.toLong()
        if (remoteCode < localCode) {
            return ApkVerificationResult.Invalid(
                "İndirilen sürüm kodu (#$remoteCode) mevcut sürümden (#$localCode) eski olduğu için üzerine yüklenemez."
            )
        }

        val installedSigners = getInstalledCertDigests(pm, context.packageName)
        val archiveSigners = extractCertDigests(archiveInfo)
        if (installedSigners.isNotEmpty() && archiveSigners.isNotEmpty() &&
            installedSigners.intersect(archiveSigners).isEmpty()
        ) {
            return ApkVerificationResult.Invalid(
                "Yüklü sürüm farklı bir geçici anahtarla imzalanmış. Sabit anahtarlı yeni derlemeyi bir kez temiz kurduktan sonra sonraki tüm OTA güncellemeleri kaldırmadan üzerine yüklenir."
            )
        }

        return ApkVerificationResult.Valid(
            versionName = archiveInfo.versionName ?: "",
            versionCode = remoteCode,
        )
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(32 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    @Suppress("DEPRECATION")
    private fun getArchiveInfoWithSignatures(pm: PackageManager, path: String): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNATURES)
        }
    }

    @Suppress("DEPRECATION")
    private fun getInstalledCertDigests(pm: PackageManager, packageName: String): Set<String> {
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            }
            extractCertDigests(info)
        }.getOrDefault(emptySet())
    }

    @Suppress("DEPRECATION")
    private fun extractCertDigests(info: PackageInfo): Set<String> {
        val sigBytes: List<ByteArray> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val si = info.signingInfo
            when {
                si == null -> emptyList()
                si.hasMultipleSigners() -> si.apkContentsSigners.map { it.toByteArray() }
                else -> si.signingCertificateHistory.map { it.toByteArray() }
            }
        } else {
            info.signatures?.map { it.toByteArray() }.orEmpty()
        }
        return sigBytes.map { bytes ->
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    @Suppress("DEPRECATION")
    private fun getVersionCodeCompat(info: PackageInfo): Long {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }
    }

    private fun openFollowingRedirects(
        startUrl: String,
        accept: String,
        readTimeoutMs: Int,
    ): HttpURLConnection {
        var currentUrl = startUrl
        repeat(8) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", accept)
                setRequestProperty("Cache-Control", "no-cache")
                connectTimeout = 10_000
                readTimeout = readTimeoutMs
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
            clipData = ClipData.newRawUri("VeloDrive OTA APK", apkUri)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_GRANT_READ_URI_PERMISSION
        }
    }

    /**
     * Launches the Android system package installer to install the downloaded APK
     * directly over the existing app (preserving all data & settings).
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
            "Doğrulandı. Eski uygulamayı kaldırmadan üzerine yüklemek için dokunun."
        } else {
            "Kurulum izni verip üzerine yüklemek için dokunun."
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_update)
            .setContentTitle("OTA Güncelleme Hazır: $tagName")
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
            .setSmallIcon(R.drawable.ic_stat_update)
            .setContentTitle("Yeni Derleme Hazır: ${release.tagName}")
            .setContentText("Uygulama içinden doğrudan OTA ile güncellemek için dokunun.")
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
            .setSmallIcon(R.drawable.ic_stat_update)
            .setContentTitle("OTA Güncelleme İndiriliyor: $tagName")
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

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.forLanguageTag("tr"), "%.1f MB", mb)
        } else {
            val kb = (bytes / 1024.0).coerceAtLeast(1.0)
            String.format(Locale.forLanguageTag("tr"), "%.0f KB", kb)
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
                description = "GitHub Actions derlemesi tamamlandığında yeni VeloDrive sürümlerini bildirir ve OTA ile indirir."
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

    fun isRemoteNewer(
        remoteVersionCode: Int?,
        remoteTag: String,
        currentName: String,
        currentCode: Int,
    ): Boolean {
        if (remoteVersionCode != null && remoteVersionCode > 0) {
            return remoteVersionCode > currentCode
        }
        return isRemoteVersionNewer(remoteTag, currentName, currentCode)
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
