package com.example.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.model.OfflineMapDownloadState
import com.example.model.OfflineMapPack
import com.example.model.OfflineMapStorageInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.modules.SqlTileWriter
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.MapTileIndex
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan

/**
 * Real offline map downloader & storage manager for Turkey using osmdroid's native
 * persistent SQLite tile database (`filesDir/offline_maps/tiles/cache.db`).
 *
 * Every tile saved here is read instantaneously by [com.example.ui.components.TurkeyMapView]
 * when offline in the car (`setUseDataConnection(false)`), surviving app restarts and
 * system cache cleanups.
 */
object OfflineTurkeyMapManager {

    private const val OFFLINE_DIR_NAME = "offline_maps"
    private const val USER_AGENT = "VeloDrive-TurkeyNav/1.0 (offline-map-cache)"
    private const val MAX_CACHE_BYTES = 1_500L * 1024L * 1024L // 1.5 GB persistent offline budget
    private const val TRIM_CACHE_BYTES = 1_400L * 1024L * 1024L
    private const val ONE_YEAR_MS = 365L * 24L * 60L * 60L * 1000L
    private const val CONCURRENT_WORKERS = 3
    private const val CONNECT_TIMEOUT_MS = 6000
    private const val READ_TIMEOUT_MS = 8000

    private val TILE_HOSTS = arrayOf(
        "https://tile.openstreetmap.org",
    )

    val presetPacks: List<OfflineMapPack> = listOf(
        OfflineMapPack(
            id = "turkey_overview",
            title = "Tüm Türkiye (Ana Yollar ve Şehirler)",
            subtitle = "Otoyollar, devlet yolları, tüm iller ve ilçeler",
            north = 42.20,
            south = 35.80,
            east = 44.90,
            west = 25.60,
            minZoom = 5,
            maxZoom = 10,
            isRecommended = true,
        ),
        OfflineMapPack(
            id = "istanbul",
            title = "İstanbul (Sokak Detayı)",
            subtitle = "Avrupa ve Anadolu Yakası, köprüler ve bağlantı yolları",
            north = 41.32,
            south = 40.80,
            east = 29.45,
            west = 28.55,
            minZoom = 10,
            maxZoom = 14,
        ),
        OfflineMapPack(
            id = "ankara",
            title = "Ankara (Sokak Detayı)",
            subtitle = "Çankaya, Yenimahalle, Keçiören ve çevre yolu",
            north = 40.16,
            south = 39.75,
            east = 33.10,
            west = 32.50,
            minZoom = 10,
            maxZoom = 14,
        ),
        OfflineMapPack(
            id = "izmir",
            title = "İzmir (Sokak Detayı)",
            subtitle = "Konak, Karşıyaka, Bornova, Gaziemir ve çevre yolu",
            north = 38.62,
            south = 38.22,
            east = 27.38,
            west = 26.88,
            minZoom = 10,
            maxZoom = 14,
        ),
        OfflineMapPack(
            id = "antalya",
            title = "Antalya (Sokak Detayı)",
            subtitle = "Muratpaşa, Konyaaltı, Kepez, Döşemealtı ve D400 hattı",
            north = 37.12,
            south = 36.75,
            east = 30.98,
            west = 30.52,
            minZoom = 10,
            maxZoom = 14,
        ),
        OfflineMapPack(
            id = "bursa",
            title = "Bursa (Sokak Detayı)",
            subtitle = "Osmangazi, Nilüfer, Yıldırım ve çevre yolu",
            north = 40.32,
            south = 40.08,
            east = 29.26,
            west = 28.82,
            minZoom = 10,
            maxZoom = 14,
        ),
        OfflineMapPack(
            id = "konya",
            title = "Konya (Sokak Detayı)",
            subtitle = "Selçuklu, Meram, Karatay ve çevre bağlantıları",
            north = 38.02,
            south = 37.76,
            east = 32.68,
            west = 32.36,
            minZoom = 10,
            maxZoom = 14,
        ),
        OfflineMapPack(
            id = "adana",
            title = "Adana (Sokak Detayı)",
            subtitle = "Seyhan, Yüreğir, Çukurova ve O-52 hattı",
            north = 37.12,
            south = 36.90,
            east = 35.48,
            west = 35.16,
            minZoom = 10,
            maxZoom = 14,
        ),
        OfflineMapPack(
            id = "trabzon",
            title = "Trabzon (Sokak Detayı)",
            subtitle = "Ortahisar, Akçaabat, Yomra ve D010 sahil yolu",
            north = 41.06,
            south = 40.92,
            east = 39.92,
            west = 39.52,
            minZoom = 10,
            maxZoom = 14,
        ),
    )

    fun buildCurrentAreaPack(lat: Double, lon: Double, radiusKm: Double = 22.0): OfflineMapPack {
        val dLat = radiusKm / 111.32
        val cosLat = cos(Math.toRadians(lat)).coerceAtLeast(0.25)
        val dLon = radiusKm / (111.32 * cosLat)
        return OfflineMapPack(
            id = "current_area",
            title = "Bulunduğum Bölge (±${radiusKm.toInt()} km)",
            subtitle = String.format(Locale.US, "Canlı GPS çevresi (%.3f, %.3f) · Sokak detayı", lat, lon),
            north = (lat + dLat).coerceAtMost(42.5),
            south = (lat - dLat).coerceAtLeast(35.5),
            east = (lon + dLon).coerceAtMost(45.2),
            west = (lon - dLon).coerceAtLeast(25.4),
            minZoom = 10,
            maxZoom = 14,
        )
    }

    /**
     * Configures osmdroid to store tiles persistently inside `filesDir/offline_maps`
     * so downloaded maps are NEVER evicted by Android's temporary cache cleanup.
     */
    fun configurePersistentStorage(context: Context): File {
        val appCtx = context.applicationContext
        val persistentDir = File(appCtx.filesDir, OFFLINE_DIR_NAME).apply { mkdirs() }
        val baseDir = File(persistentDir, "base").apply { mkdirs() }
        val tileDir = File(persistentDir, "tiles").apply { mkdirs() }

        Configuration.getInstance().apply {
            userAgentValue = USER_AGENT
            osmdroidBasePath = baseDir
            osmdroidTileCache = tileDir
            tileFileSystemCacheMaxBytes = MAX_CACHE_BYTES
            tileFileSystemCacheTrimBytes = TRIM_CACHE_BYTES
            expirationOverrideDuration = ONE_YEAR_MS
            tileDownloadThreads = 4
            tileFileSystemThreads = 6
            cacheMapTileCount = 64
            load(appCtx, appCtx.getSharedPreferences("osmdroid_velodrive", Context.MODE_PRIVATE))
            // Re-assert persistent paths after prefs load so older prefs can't revert to cacheDir
            osmdroidBasePath = baseDir
            osmdroidTileCache = tileDir
            tileFileSystemCacheMaxBytes = MAX_CACHE_BYTES
            tileFileSystemCacheTrimBytes = TRIM_CACHE_BYTES
            expirationOverrideDuration = ONE_YEAR_MS
        }
        return tileDir
    }

    fun hasNetworkConnection(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    suspend fun getStorageInfo(context: Context): OfflineMapStorageInfo = withContext(Dispatchers.IO) {
        val tileDir = configurePersistentStorage(context)
        val totalBytes = folderSizeBytes(tileDir)
        val writer = runCatching { SqlTileWriter() }.getOrNull()
        val tileCount = try {
            writer?.getRowCount(TileSourceFactory.MAPNIK.name()) ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { writer?.onDetach() }
        }
        val turkeyReady = checkPackAlreadyCachedSample(context, presetPacks.first())
        OfflineMapStorageInfo(
            sizeBytes = totalBytes,
            tileCount = tileCount,
            isTurkeyOverviewReady = turkeyReady,
        )
    }

    suspend fun clearOfflineCache(context: Context): Boolean = withContext(Dispatchers.IO) {
        val tileDir = configurePersistentStorage(context)
        val writer = runCatching { SqlTileWriter() }.getOrNull()
        val purged = try {
            writer?.purgeCache() ?: false
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { writer?.onDetach() }
        }
        runCatching {
            tileDir.listFiles()?.forEach { it.deleteRecursively() }
        }
        purged || folderSizeBytes(tileDir) == 0L
    }

    fun estimateTileCount(pack: OfflineMapPack): Int {
        var total = 0
        for (z in pack.minZoom..pack.maxZoom) {
            val (xMin, xMax, yMin, yMax) = tileBounds(pack, z)
            total += ((xMax - xMin + 1) * (yMax - yMin + 1)).coerceAtLeast(0)
        }
        return total
    }

    fun estimateSizeMb(pack: OfflineMapPack): Int {
        val tiles = estimateTileCount(pack)
        // Average PNG OSM street/highway tile ≈ 18 KB
        return ((tiles * 18.0) / 1024.0).toInt().coerceAtLeast(1)
    }

    suspend fun downloadPack(
        context: Context,
        pack: OfflineMapPack,
        onProgress: (OfflineMapDownloadState) -> Unit,
    ): OfflineMapDownloadState = withContext(Dispatchers.IO) {
        configurePersistentStorage(context)
        if (!hasNetworkConnection(context)) {
            val err = OfflineMapDownloadState.Error(
                packId = pack.id,
                message = "İnternet bağlantısı yok. Haritayı indirmek için Wi-Fi veya mobil veriye bağlanın.",
            )
            onProgress(err)
            return@withContext err
        }

        val tiles = mutableListOf<Triple<Int, Int, Int>>()
        for (z in pack.minZoom..pack.maxZoom) {
            val (xMin, xMax, yMin, yMax) = tileBounds(pack, z)
            for (x in xMin..xMax) {
                for (y in yMin..yMax) {
                    tiles.add(Triple(z, x, y))
                }
            }
        }

        if (tiles.isEmpty()) {
            val err = OfflineMapDownloadState.Error(pack.id, "Bölge harita alanı hesaplanamadı.")
            onProgress(err)
            return@withContext err
        }

        val total = tiles.size
        val completed = AtomicInteger(0)
        val skippedExisting = AtomicInteger(0)
        val failed = AtomicInteger(0)
        val downloadedBytes = AtomicLong(0L)
        val lastReportMs = AtomicLong(0L)

        val tileSource = TileSourceFactory.MAPNIK
        val writer = SqlTileWriter()
        val semaphore = Semaphore(CONCURRENT_WORKERS)

        onProgress(
            OfflineMapDownloadState.Downloading(
                packId = pack.id,
                packTitle = pack.title,
                completedTiles = 0,
                totalTiles = total,
                skippedTiles = 0,
                downloadedBytes = 0L,
            )
        )

        try {
            coroutineScope {
                tiles.mapIndexed { idx, (z, x, y) ->
                    async {
                        if (!isActive) return@async
                        semaphore.withPermit {
                            if (!isActive) return@withPermit
                            val tileIndex = MapTileIndex.getTileIndex(z, x, y)

                            // Skip already cached tiles so downloads are fast & fully resumable!
                            val alreadyCached = runCatching {
                                writer.exists(tileSource, tileIndex)
                            }.getOrDefault(false)

                            if (alreadyCached) {
                                skippedExisting.incrementAndGet()
                            } else {
                                val bytes = fetchTileBytesWithRetry(z, x, y, idx)
                                if (bytes != null && bytes.isNotEmpty()) {
                                    val saved = runCatching {
                                        bytes.inputStream().use { input ->
                                            writer.saveFile(tileSource, tileIndex, input, System.currentTimeMillis() + ONE_YEAR_MS)
                                        }
                                    }.getOrDefault(false)
                                    if (saved) {
                                        downloadedBytes.addAndGet(bytes.size.toLong())
                                    } else {
                                        failed.incrementAndGet()
                                    }
                                } else {
                                    failed.incrementAndGet()
                                }
                                // Gentle pacing so OSM tile servers don't rate-limit the car device
                                delay(35L)
                            }

                            val doneNow = completed.incrementAndGet()
                            val now = System.currentTimeMillis()
                            val prev = lastReportMs.get()
                            if (doneNow == total || now - prev >= 220L) {
                                if (lastReportMs.compareAndSet(prev, now) || doneNow == total) {
                                    onProgress(
                                        OfflineMapDownloadState.Downloading(
                                            packId = pack.id,
                                            packTitle = pack.title,
                                            completedTiles = doneNow,
                                            totalTiles = total,
                                            skippedTiles = skippedExisting.get(),
                                            downloadedBytes = downloadedBytes.get(),
                                        )
                                    )
                                }
                            }
                        }
                    }
                }.awaitAll()
            }

            val finalDone = completed.get()
            val finalFailed = failed.get()
            val result = if (finalDone > 0 && finalFailed < total) {
                OfflineMapDownloadState.Completed(
                    packId = pack.id,
                    packTitle = pack.title,
                    totalTiles = total,
                    downloadedTiles = (total - skippedExisting.get() - finalFailed).coerceAtLeast(0),
                    skippedTiles = skippedExisting.get(),
                    failedTiles = finalFailed,
                    downloadedBytes = downloadedBytes.get(),
                )
            } else {
                OfflineMapDownloadState.Error(
                    packId = pack.id,
                    message = "Harita kareleri indirilemedi. İnternet bağlantısını kontrol edip tekrar deneyin.",
                )
            }
            onProgress(result)
            result
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val err = OfflineMapDownloadState.Error(
                packId = pack.id,
                message = "İndirme kesildi: ${t.localizedMessage ?: "Bağlantı hatası"}",
            )
            onProgress(err)
            err
        } finally {
            runCatching { writer.onDetach() }
        }
    }

    private suspend fun fetchTileBytesWithRetry(z: Int, x: Int, y: Int, seed: Int): ByteArray? {
        val host = TILE_HOSTS[seed % TILE_HOSTS.size]
        val url = "$host/$z/$x/$y.png"
        repeat(2) { attempt ->
            val result = runCatching {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Accept", "image/png,image/*;q=0.9,*/*;q=0.8")
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = true
                }
                try {
                    val code = conn.responseCode
                    if (code in 200..299) {
                        val contentType = conn.contentType.orEmpty().lowercase(Locale.US)
                        if (contentType.contains("image") || contentType.isBlank()) {
                            conn.inputStream.use { it.readBytes() }
                        } else {
                            null
                        }
                    } else if (code == 429 || code == 503) {
                        // Rate limited — signal retry with backoff
                        throw RateLimitException()
                    } else {
                        null
                    }
                } finally {
                    conn.disconnect()
                }
            }
            when {
                result.isSuccess -> return result.getOrNull()
                result.exceptionOrNull() is RateLimitException && attempt == 0 -> delay(900L)
                attempt == 0 -> delay(250L)
            }
        }
        return null
    }

    private class RateLimitException : Exception()

    private fun checkPackAlreadyCachedSample(context: Context, pack: OfflineMapPack): Boolean {
        return runCatching {
            val writer = SqlTileWriter()
            try {
                // Sample a few representative Turkish highway tiles (İstanbul, Ankara, İzmir, Antalya)
                val samples = listOf(
                    Triple(9, 297, 192), // İstanbul z9
                    Triple(9, 302, 194), // Ankara z9
                    Triple(9, 294, 196), // İzmir z9
                    Triple(9, 299, 199), // Antalya z9
                )
                samples.all { (z, x, y) ->
                    writer.exists(TileSourceFactory.MAPNIK, MapTileIndex.getTileIndex(z, x, y))
                }
            } finally {
                writer.onDetach()
            }
        }.getOrDefault(false)
    }

    private fun tileBounds(pack: OfflineMapPack, zoom: Int): IntArray {
        val maxIdx = (1 shl zoom) - 1
        val x1 = lonToTileX(pack.west, zoom).coerceIn(0, maxIdx)
        val x2 = lonToTileX(pack.east, zoom).coerceIn(0, maxIdx)
        val y1 = latToTileY(pack.north, zoom).coerceIn(0, maxIdx)
        val y2 = latToTileY(pack.south, zoom).coerceIn(0, maxIdx)
        return intArrayOf(minOf(x1, x2), maxOf(x1, x2), minOf(y1, y2), maxOf(y1, y2))
    }

    private fun lonToTileX(lon: Double, zoom: Int): Int =
        floor((lon + 180.0) / 360.0 * (1 shl zoom)).toInt()

    private fun latToTileY(lat: Double, zoom: Int): Int {
        val clamped = lat.coerceIn(-85.0511, 85.0511)
        val rad = Math.toRadians(clamped)
        val n = 2.0.pow(zoom)
        return floor((1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * n).toInt()
    }

    private fun folderSizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        var sum = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) sum += f.length()
        }
        return sum
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            else -> String.format(Locale.US, "%.0f KB", kb)
        }
    }
}
