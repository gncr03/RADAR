package com.example.service

import android.content.Context
import android.util.Log
import com.example.model.RadarPoint
import com.example.model.RadarType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Live EDS, speed camera, red-light camera, average-speed corridor, and traffic checkpoint
 * sync service backed by keyless OpenStreetMap Overpass API mirrors with persistent local caching.
 *
 * Keeps drivers warned even when offline or inside tunnels by caching the latest synced points
 * alongside user-reported mobile radars inside `filesDir/radar_cache/`.
 */
object LiveRadarSyncService {

    private const val TAG = "LiveRadarSyncService"
    private const val CACHE_DIR = "radar_cache"
    private const val LIVE_CACHE_FILE = "live_radars.json"
    private const val USER_RADARS_FILE = "user_radars.json"
    private const val USER_AGENT = "VeloDrive-TurkeyNav/1.0 (safety-eds-sync)"
    private const val CONNECT_TIMEOUT_MS = 8000
    private const val READ_TIMEOUT_MS = 20000
    private const val MAX_USER_RADAR_AGE_MS = 12L * 60L * 60L * 1000L // 12h expiry for mobile traps

    // Bounding box half-spans (~55 km north/south and ~55 km east/west around the vehicle)
    private const val LAT_SPAN = 0.50
    private const val LON_SPAN = 0.65

    private val OVERPASS_ENDPOINTS = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
        "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
    )

    data class LiveSyncResult(
        val points: List<RadarPoint>,
        val syncedAtMs: Long,
        val centerLat: Double,
        val centerLon: Double,
    )

    data class CachedRadars(
        val points: List<RadarPoint>,
        val syncedAtMs: Long,
        val centerLat: Double,
        val centerLon: Double,
    )

    /**
     * Fetches live traffic enforcement & safety points around [lat], [lon] from OpenStreetMap Overpass.
     */
    suspend fun fetchLiveRadarsAround(
        lat: Double,
        lon: Double,
    ): Result<LiveSyncResult> = withContext(Dispatchers.IO) {
        val south = (lat - LAT_SPAN).coerceIn(35.60, 42.30)
        val north = (lat + LAT_SPAN).coerceIn(35.70, 42.45)
        val west = (lon - LON_SPAN).coerceIn(25.40, 44.90)
        val east = (lon + LON_SPAN).coerceIn(25.55, 45.10)

        val bbox = String.format(Locale.US, "%.4f,%.4f,%.4f,%.4f", south, west, north, east)
        val query = """
            [out:json][timeout:18];
            (
              node["highway"="speed_camera"]($bbox);
              node["enforcement"]($bbox);
              node["man_made"="surveillance"]["surveillance:type"="camera"]["surveillance:zone"~"traffic|road|highway"]($bbox);
              node["highway"="checkpoint"]($bbox);
              node["police"="traffic_police"]($bbox);
              relation["type"="enforcement"]($bbox);
            );
            out center tags 420;
        """.trimIndent()

        var lastError: Throwable? = null
        for (endpoint in OVERPASS_ENDPOINTS) {
            try {
                val jsonText = executeOverpassPost(endpoint, query)
                val parsed = parseOverpassResponse(jsonText)
                val now = System.currentTimeMillis()
                return@withContext Result.success(
                    LiveSyncResult(
                        points = parsed,
                        syncedAtMs = now,
                        centerLat = lat,
                        centerLon = lon,
                    )
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Overpass mirror failed ($endpoint): ${e.message}")
                lastError = e
            }
        }
        Result.failure(lastError ?: IllegalStateException("Canlı EDS servisine ulaşılamadı"))
    }

    private fun executeOverpassPost(endpoint: String, query: String): String {
        val encodedBody = "data=" + URLEncoder.encode(query, "UTF-8")
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        }
        return try {
            conn.outputStream.use { out ->
                out.write(encodedBody.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun parseOverpassResponse(rawJson: String): List<RadarPoint> {
        val root = JSONObject(rawJson)
        val elements = root.optJSONArray("elements") ?: return emptyList()
        val result = ArrayList<RadarPoint>(elements.length())

        for (i in 0 until elements.length()) {
            val el = elements.optJSONObject(i) ?: continue
            val elemType = el.optString("type", "node")
            val elemId = el.optLong("id", 0L)
            if (elemId == 0L) continue

            val lat: Double
            val lon: Double
            if (el.has("lat") && el.has("lon")) {
                lat = el.optDouble("lat", Double.NaN)
                lon = el.optDouble("lon", Double.NaN)
            } else {
                val center = el.optJSONObject("center") ?: continue
                lat = center.optDouble("lat", Double.NaN)
                lon = center.optDouble("lon", Double.NaN)
            }
            if (lat.isNaN() || lon.isNaN()) continue

            val tags = el.optJSONObject("tags") ?: JSONObject()
            val enforcement = tags.optString("enforcement", "").lowercase(Locale.US)
            val highway = tags.optString("highway", "").lowercase(Locale.US)
            val police = tags.optString("police", "").lowercase(Locale.US)
            val rawName = tags.optString("name", "")
                .ifBlank { tags.optString("ref", "") }
                .ifBlank { tags.optString("description", "") }
                .ifBlank { tags.optString("note", "") }
                .trim()
            val lowerName = rawName.lowercase(Locale("tr", "TR"))

            val radarType = when {
                enforcement == "average_speed" ||
                    lowerName.contains("koridor") ||
                    lowerName.contains("ortalama") -> RadarType.AVERAGE_CORRIDOR

                enforcement == "traffic_signals" ||
                    lowerName.contains("kırmızı") ||
                    lowerName.contains("ışık") -> RadarType.RED_LIGHT

                lowerName.contains("okul") ||
                    lowerName.contains("yaya") ||
                    tags.optString("hazard", "").lowercase(Locale.US) == "school_zone" -> RadarType.SAFETY_ZONE

                highway == "checkpoint" ||
                    police == "traffic_police" ||
                    enforcement in setOf("check", "seatbelt", "mobile_phone", "mindistance", "distance", "hgv", "toll", "access") ||
                    lowerName.contains("çevirme") ||
                    lowerName.contains("denetim") ||
                    lowerName.contains("uygulama") ||
                    lowerName.contains("kantar") ||
                    lowerName.contains("polis") ||
                    lowerName.contains("jandarma") -> RadarType.TRAFFIC_CHECK

                else -> RadarType.FIXED_CAMERA
            }

            val parsedLimit = parseMaxSpeed(tags.optString("maxspeed", ""))
                ?: defaultLimitForType(radarType)

            val penaltyHint = resolvePenaltyHint(radarType, enforcement, lowerName)
            val directionDeg = parseDirectionDegrees(tags.optString("direction", ""))

            val displayTitle = when {
                rawName.isNotBlank() && rawName.length <= 64 -> rawName
                else -> when (radarType) {
                    RadarType.FIXED_CAMERA -> "EDS Sabit Hız Kamerası"
                    RadarType.AVERAGE_CORRIDOR -> "EDS Ortalama Hız Koridoru"
                    RadarType.RED_LIGHT -> "Kırmızı Işık EDS Noktası"
                    RadarType.TRAFFIC_CHECK -> "Trafik Denetim / Kontrol Noktası"
                    RadarType.SAFETY_ZONE -> "Okul / Yaya Güvenlik Bölgesi"
                    RadarType.MOBILE_RADAR -> "Mobil Radar Noktası"
                }
            }

            result.add(
                RadarPoint(
                    id = "osm_${elemType}_$elemId",
                    title = displayTitle,
                    type = radarType,
                    speedLimitKmh = parsedLimit,
                    lat = lat,
                    lon = lon,
                    userReported = false,
                    source = "live_osm",
                    penaltyHint = penaltyHint,
                    directionDegrees = directionDeg,
                    reportedAtMs = 0L,
                )
            )
        }
        return result
    }

    private fun parseMaxSpeed(raw: String): Int? {
        if (raw.isBlank()) return null
        val match = Regex("(\\d{2,3})").find(raw) ?: return null
        val value = match.groupValues[1].toIntOrNull() ?: return null
        return if (value in 20..150) value else null
    }

    private fun parseDirectionDegrees(raw: String): Float? {
        if (raw.isBlank()) return null
        return raw.trim().toFloatOrNull()?.takeIf { it in 0f..360f }
    }

    private fun defaultLimitForType(type: RadarType): Int = when (type) {
        RadarType.RED_LIGHT, RadarType.SAFETY_ZONE -> 50
        RadarType.FIXED_CAMERA, RadarType.MOBILE_RADAR -> 70
        RadarType.AVERAGE_CORRIDOR -> 90
        RadarType.TRAFFIC_CHECK -> 50
    }

    private fun resolvePenaltyHint(
        type: RadarType,
        enforcement: String,
        lowerName: String,
    ): String = when {
        enforcement == "seatbelt" || lowerName.contains("kemer") ->
            "Emniyet kemeri ve güvenlik denetimi"
        enforcement == "mobile_phone" || lowerName.contains("telefon") ->
            "Cep telefonu kullanımı ve hız denetimi"
        enforcement == "mindistance" || enforcement == "distance" || lowerName.contains("takip") ->
            "Takip mesafesi ihlali denetimi"
        enforcement == "hgv" || lowerName.contains("kantar") || lowerName.contains("tonaj") ->
            "Ağır vasıta, tonaj ve belge kontrolü"
        else -> defaultPenaltyHint(type)
    }

    fun defaultPenaltyHint(type: RadarType): String = when (type) {
        RadarType.FIXED_CAMERA -> "Hız aşımı tespiti ve elektronik ceza (EDS)"
        RadarType.AVERAGE_CORRIDOR -> "Giriş-çıkış ortalama hız ölçümü (Koridor EDS)"
        RadarType.RED_LIGHT -> "Kırmızı ışık ve hız ihlali tespiti"
        RadarType.MOBILE_RADAR -> "Seyyar radar hız kontrolü — hızınızı düşürün"
        RadarType.TRAFFIC_CHECK -> "Kemer, telefon, alkol ve belge denetimi"
        RadarType.SAFETY_ZONE -> "Yaya önceliği, okul bölgesi ve hız cezası riski"
    }

    fun spokenPenaltyReminder(type: RadarType): String = when (type) {
        RadarType.FIXED_CAMERA -> "Hız aşımına dikkat edin."
        RadarType.AVERAGE_CORRIDOR -> "Ortalama hızınızı koruyun."
        RadarType.RED_LIGHT -> "Kırmızı ışık ihlaline dikkat edin."
        RadarType.MOBILE_RADAR -> "Seyyar radar olabilir, hızınızı kontrol edin."
        RadarType.TRAFFIC_CHECK -> "Emniyet kemerinizi kontrol edin ve yavaşlayın."
        RadarType.SAFETY_ZONE -> "Yaya ve okul bölgesi, lütfen yavaşlayın."
    }

    /**
     * Merges user-reported mobile traps, live Overpass points, and baseline Turkey corridors.
     * Drops duplicates within ~45 m (keeping priority: user > live_osm > base).
     */
    fun mergeAndDeduplicate(
        userRadars: List<RadarPoint>,
        liveRadars: List<RadarPoint>,
        baseRadars: List<RadarPoint>,
    ): List<RadarPoint> {
        val merged = ArrayList<RadarPoint>(userRadars.size + liveRadars.size + baseRadars.size)
        val all = userRadars + liveRadars + baseRadars
        for (candidate in all) {
            val isDuplicate = merged.any { existing ->
                existing.type == candidate.type &&
                    TurkeyGeoService.haversineKm(existing.lat, existing.lon, candidate.lat, candidate.lon) < 0.045
            }
            if (!isDuplicate) {
                merged.add(
                    if (candidate.penaltyHint.isBlank()) {
                        candidate.copy(penaltyHint = defaultPenaltyHint(candidate.type))
                    } else {
                        candidate
                    }
                )
            }
        }
        return merged
    }

    // --- Persistent Local Storage ---

    fun saveLiveCache(context: Context, result: LiveSyncResult) {
        runCatching {
            val dir = File(context.filesDir, CACHE_DIR).apply { mkdirs() }
            val json = JSONObject().apply {
                put("syncedAtMs", result.syncedAtMs)
                put("centerLat", result.centerLat)
                put("centerLon", result.centerLon)
                put("points", encodePoints(result.points))
            }
            File(dir, LIVE_CACHE_FILE).writeText(json.toString(), Charsets.UTF_8)
        }.onFailure { Log.w(TAG, "Failed saving live radar cache", it) }
    }

    fun loadLiveCache(context: Context): CachedRadars? = runCatching {
        val file = File(File(context.filesDir, CACHE_DIR), LIVE_CACHE_FILE)
        if (!file.exists()) return null
        val json = JSONObject(file.readText(Charsets.UTF_8))
        val points = decodePoints(json.optJSONArray("points") ?: JSONArray())
        CachedRadars(
            points = points,
            syncedAtMs = json.optLong("syncedAtMs", 0L),
            centerLat = json.optDouble("centerLat", 0.0),
            centerLon = json.optDouble("centerLon", 0.0),
        )
    }.getOrNull()

    fun saveUserRadars(context: Context, points: List<RadarPoint>) {
        runCatching {
            val dir = File(context.filesDir, CACHE_DIR).apply { mkdirs() }
            File(dir, USER_RADARS_FILE).writeText(encodePoints(points).toString(), Charsets.UTF_8)
        }.onFailure { Log.w(TAG, "Failed saving user radars", it) }
    }

    fun loadUserRadars(context: Context): List<RadarPoint> = runCatching {
        val file = File(File(context.filesDir, CACHE_DIR), USER_RADARS_FILE)
        if (!file.exists()) return emptyList()
        val now = System.currentTimeMillis()
        decodePoints(JSONArray(file.readText(Charsets.UTF_8))).filter { pt ->
            pt.reportedAtMs <= 0L || (now - pt.reportedAtMs) <= MAX_USER_RADAR_AGE_MS
        }
    }.getOrDefault(emptyList())

    private fun encodePoints(points: List<RadarPoint>): JSONArray {
        val arr = JSONArray()
        points.forEach { pt ->
            arr.put(
                JSONObject().apply {
                    put("id", pt.id)
                    put("title", pt.title)
                    put("type", pt.type.name)
                    put("speedLimitKmh", pt.speedLimitKmh)
                    put("lat", pt.lat)
                    put("lon", pt.lon)
                    put("userReported", pt.userReported)
                    put("source", pt.source)
                    put("penaltyHint", pt.penaltyHint)
                    pt.directionDegrees?.let { put("directionDegrees", it.toDouble()) }
                    put("reportedAtMs", pt.reportedAtMs)
                }
            )
        }
        return arr
    }

    private fun decodePoints(arr: JSONArray): List<RadarPoint> {
        val out = ArrayList<RadarPoint>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val typeName = obj.optString("type", RadarType.FIXED_CAMERA.name)
            val type = RadarType.entries.firstOrNull { it.name == typeName } ?: RadarType.FIXED_CAMERA
            val dir = if (obj.has("directionDegrees")) {
                obj.optDouble("directionDegrees", Double.NaN).takeIf { !it.isNaN() }?.toFloat()
            } else {
                null
            }
            out.add(
                RadarPoint(
                    id = obj.optString("id", "rad_$i"),
                    title = obj.optString("title", type.label),
                    type = type,
                    speedLimitKmh = obj.optInt("speedLimitKmh", defaultLimitForType(type)).coerceIn(20, 150),
                    lat = obj.optDouble("lat", 0.0),
                    lon = obj.optDouble("lon", 0.0),
                    userReported = obj.optBoolean("userReported", false),
                    source = obj.optString("source", "live_osm"),
                    penaltyHint = obj.optString("penaltyHint", defaultPenaltyHint(type)),
                    directionDegrees = dir,
                    reportedAtMs = obj.optLong("reportedAtMs", 0L),
                )
            )
        }
        return out
    }
}
