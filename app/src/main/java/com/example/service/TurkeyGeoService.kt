package com.example.service

import com.example.model.CurrentAddressInfo
import com.example.model.GeocodedPlace
import com.example.model.LatLon
import com.example.model.RouteStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class ComputedRoute(
    val polyline: List<LatLon>,
    val steps: List<RouteStep>,
    val distanceKm: Float,
    val etaMinutes: Int,
    val nextManeuver: String,
    val maneuverDistanceM: Int,
    val nextStreet: String,
    val isRightTurn: Boolean,
    val isLiveOsrm: Boolean,
)

data class PolylineProjection(
    val progressMeters: Float,
    val distanceFromRouteMeters: Float,
    val closestIndex: Int,
    val segmentBearing: Float,
    val snappedLat: Double = Double.NaN,
    val snappedLon: Double = Double.NaN,
)

data class RoadSnapResult(
    val lat: Double,
    val lon: Double,
    val roadName: String,
    val distanceMeters: Float,
)

/**
 * Real Turkey geocoding (OpenStreetMap Nominatim, countrycodes=tr),
 * reverse geocoding for standby location display, Google-style live autocomplete,
 * real OSRM driving routes, and real GPS polyline projection.
 */
object TurkeyGeoService {

    private const val USER_AGENT = "VeloDrive-TurkeyNav/1.0 (Android Automotive Cockpit)"
    private const val CONNECT_TIMEOUT_MS = 5000
    private const val READ_TIMEOUT_MS = 6000

    private val trLocale = Locale.forLanguageTag("tr")

    data class OfflinePlace(
        val name: String,
        val subtitle: String,
        val lat: Double,
        val lon: Double,
        val keywords: List<String> = emptyList(),
        val category: String = "city",
    )

    val turkeyOfflinePlaces: List<OfflinePlace> = listOf(
        OfflinePlace("Kadıköy", "İstanbul · Anadolu Yakası", 40.9904, 29.0291, listOf("kadikoy", "moda", "bagdat")),
        OfflinePlace("Moda Sahil", "Kadıköy, İstanbul", 40.9803, 29.0252, listOf("ev", "home", "moda"), "place"),
        OfflinePlace("Taksim Meydanı", "Beyoğlu, İstanbul", 41.0369, 28.9851, listOf("taksim", "beyoglu", "istiklal"), "place"),
        OfflinePlace("Beşiktaş", "İstanbul · Avrupa Yakası", 41.0422, 29.0067, listOf("besiktas", "ortakoy")),
        OfflinePlace("Levent Finans Merkezi", "Beşiktaş, İstanbul", 41.0819, 29.0124, listOf("levent", "is", "work", "plaza"), "place"),
        OfflinePlace("Üsküdar", "İstanbul · Anadolu Yakası", 41.0235, 29.0151, listOf("uskudar", "kiz kulesi")),
        OfflinePlace("Şişli", "İstanbul · Avrupa Yakası", 41.0605, 28.9877, listOf("sisli", "mecidiyekoy", "nisantasi")),
        OfflinePlace("Fatih / Sultanahmet", "Tarihi Yarımada, İstanbul", 41.0054, 28.9768, listOf("fatih", "sultanahmet", "ayasofya", "eminonu")),
        OfflinePlace("Bakırköy", "İstanbul · Avrupa Yakası", 40.9786, 28.8721, listOf("bakirkoy", "florya")),
        OfflinePlace("Ataşehir", "İstanbul · Finans Şehri", 40.9923, 29.1244, listOf("atasehir")),
        OfflinePlace("Sarıyer", "İstanbul · Boğaz Kuzeyi", 41.1670, 29.0504, listOf("sariyer", "maslak")),
        OfflinePlace("Maltepe", "İstanbul · Anadolu Yakası", 40.9357, 29.1551, listOf("maltepe")),
        OfflinePlace("Kartal", "İstanbul · Anadolu Yakası", 40.8884, 29.1856, listOf("kartal")),
        OfflinePlace("Pendik", "İstanbul · Anadolu Yakası", 40.8794, 29.2581, listOf("pendik")),
        OfflinePlace("Beylikdüzü", "İstanbul · Avrupa Yakası", 41.0015, 28.6419, listOf("beylikduzu")),
        OfflinePlace("İstanbul Havalimanı (IST)", "Arnavutköy, İstanbul", 41.2753, 28.7519, listOf("havalimani", "airport", "ist", "ucus"), "airport"),
        OfflinePlace("Sabiha Gökçen (SAW)", "Pendik, İstanbul", 40.8986, 29.3092, listOf("sabiha", "saw", "havalimani"), "airport"),
        OfflinePlace("Bursa", "Osmangazi, Bursa", 40.1885, 29.0610, listOf("bursa", "uludag", "osmangazi")),
        OfflinePlace("Kocaeli / İzmit", "Körfez Bağlantısı", 40.7654, 29.9408, listOf("kocaeli", "izmit", "gebze")),
        OfflinePlace("Edirne", "Selimiye Meydanı, Edirne", 41.6772, 26.5557, listOf("edirne", "trakya")),
        OfflinePlace("Sakarya / Adapazarı", "Sakarya", 40.7569, 30.3783, listOf("sakarya", "adapazari")),
        OfflinePlace("Tekirdağ", "Süleymanpaşa, Tekirdağ", 40.9781, 27.5117, listOf("tekirdag")),
        OfflinePlace("Çanakkale", "Merkez, Çanakkale", 40.1553, 26.4142, listOf("canakkale", "gelibolu")),
        OfflinePlace("Balıkesir", "Karesi, Balıkesir", 39.6484, 27.8826, listOf("balikesir", "edremit", "ayvalik")),
        OfflinePlace("Ankara / Kızılay", "Çankaya, Ankara", 39.9208, 32.8541, listOf("ankara", "kizilay", "cankaya", "baskent")),
        OfflinePlace("Anıtkabir", "Çankaya, Ankara", 39.9250, 32.8369, listOf("anitkabir", "ankara"), "place"),
        OfflinePlace("Esenboğa Havalimanı (ESB)", "Akyurt, Ankara", 40.1281, 32.9951, listOf("esenboga", "esb"), "airport"),
        OfflinePlace("Konya", "Selçuklu, Konya", 37.8746, 32.4932, listOf("konya", "mevlana")),
        OfflinePlace("Eskişehir", "Tepebaşı, Eskişehir", 39.7767, 30.5206, listOf("eskisehir", "odunpazari")),
        OfflinePlace("Kayseri", "Melikgazi, Kayseri", 38.7312, 35.4787, listOf("kayseri", "erciyes")),
        OfflinePlace("Kapadokya / Göreme", "Nevşehir", 38.6431, 34.8289, listOf("kapadokya", "goreme", "nevsehir", "urgup"), "place"),
        OfflinePlace("Sivas", "Merkez, Sivas", 39.7477, 37.0179, listOf("sivas")),
        OfflinePlace("İzmir / Konak", "Konak Meydanı, İzmir", 38.4192, 27.1287, listOf("izmir", "konak", "alsancak", "kordon")),
        OfflinePlace("Bornova", "İzmir", 38.4697, 27.2139, listOf("bornova")),
        OfflinePlace("Adnan Menderes (ADB)", "Gaziemir, İzmir", 38.2924, 27.1570, listOf("adb", "adnan menderes"), "airport"),
        OfflinePlace("Çeşme", "İzmir · Ege Sahili", 38.3236, 26.3064, listOf("cesme", "alacati")),
        OfflinePlace("Bodrum", "Muğla · Bodrum Yarımadası", 37.0344, 27.4305, listOf("bodrum", "mugla")),
        OfflinePlace("Marmaris", "Muğla", 36.8550, 28.2742, listOf("marmaris")),
        OfflinePlace("Fethiye", "Muğla", 36.6217, 29.1164, listOf("fethiye", "oludeniz")),
        OfflinePlace("Denizli / Pamukkale", "Denizli", 37.7765, 29.0864, listOf("denizli", "pamukkale")),
        OfflinePlace("Aydın / Kuşadası", "Aydın", 37.8560, 27.2610, listOf("aydin", "kusadasi")),
        OfflinePlace("Manisa", "Şehzadeler, Manisa", 38.6191, 27.4289, listOf("manisa")),
        OfflinePlace("Antalya", "Muratpaşa, Antalya", 36.8969, 30.7133, listOf("antalya", "kaleici", "konyaalti")),
        OfflinePlace("Alanya", "Antalya", 36.5444, 31.9954, listOf("alanya")),
        OfflinePlace("Adana", "Seyhan, Adana", 37.0000, 35.3213, listOf("adana", "seyhan")),
        OfflinePlace("Mersin", "Yenişehir, Mersin", 36.8000, 34.6333, listOf("mersin", "tarsus")),
        OfflinePlace("Hatay / Antakya", "Hatay", 36.2023, 36.1613, listOf("hatay", "antakya", "iskenderun")),
        OfflinePlace("Trabzon", "Ortahisar, Trabzon", 41.0027, 39.7168, listOf("trabzon", "sumela")),
        OfflinePlace("Samsun", "İlkadım, Samsun", 41.2867, 36.3300, listOf("samsun")),
        OfflinePlace("Rize", "Merkez, Rize", 41.0201, 40.5234, listOf("rize", "ayder")),
        OfflinePlace("Ordu", "Altınordu, Ordu", 40.9839, 37.8764, listOf("ordu")),
        OfflinePlace("Bolu", "Bolu Dağı Geçişi", 40.7350, 31.6061, listOf("bolu", "abant")),
        OfflinePlace("Gaziantep", "Şahinbey, Gaziantep", 37.0662, 37.3833, listOf("gaziantep", "antep")),
        OfflinePlace("Şanlıurfa", "Haliliye, Şanlıurfa", 37.1674, 38.7955, listOf("sanliurfa", "urfa", "gobeklitepe")),
        OfflinePlace("Diyarbakır", "Sur, Diyarbakır", 37.9144, 40.2306, listOf("diyarbakir")),
        OfflinePlace("Mardin", "Artuklu, Mardin", 37.3122, 40.7350, listOf("mardin")),
        OfflinePlace("Erzurum", "Yakutiye, Erzurum", 39.9043, 41.2679, listOf("erzurum", "palandoken")),
        OfflinePlace("Van", "İpekyolu, Van", 38.4891, 43.4089, listOf("van")),
        OfflinePlace("Malatya", "Battalgazi, Malatya", 38.3552, 38.3095, listOf("malatya")),
    )

    /**
     * Reverse geocodes the driver's real GPS coordinate to a readable Turkish
     * street/neighborhood + district/city label for standby mode.
     */
    suspend fun reverseGeocode(
        lat: Double,
        lon: Double,
    ): CurrentAddressInfo = withContext(Dispatchers.IO) {
        val online = runCatching {
            val urlStr = String.format(
                Locale.US,
                "https://nominatim.openstreetmap.org/reverse?lat=%.6f&lon=%.6f&format=jsonv2&addressdetails=1&accept-language=tr",
                lat,
                lon,
            )
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val addr = json.optJSONObject("address") ?: return@runCatching null

                val road = addr.optString("road").ifBlank {
                    addr.optString("pedestrian").ifBlank {
                        addr.optString("highway")
                    }
                }
                val neighbourhood = addr.optString("neighbourhood").ifBlank {
                    addr.optString("quarter").ifBlank {
                        addr.optString("suburb")
                    }
                }
                val district = addr.optString("town").ifBlank {
                    addr.optString("county").ifBlank {
                        addr.optString("city_district").ifBlank {
                            addr.optString("district")
                        }
                    }
                }
                val city = addr.optString("province").ifBlank {
                    addr.optString("city").ifBlank {
                        addr.optString("state")
                    }
                }
                val title = listOf(road, neighbourhood)
                    .firstOrNull { it.isNotBlank() }
                    ?: district.ifBlank { city.ifBlank { json.optString("display_name").substringBefore(",") } }
                val subtitle = listOf(
                    if (title != neighbourhood && neighbourhood.isNotBlank()) neighbourhood else "",
                    if (title != district && district.isNotBlank()) district else "",
                    if (title != city && city.isNotBlank()) city else "",
                )
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(", ")
                    .ifBlank { "Türkiye" }

                CurrentAddressInfo(
                    title = title.ifBlank { "Bilinmeyen Konum" },
                    subtitle = subtitle,
                    road = road,
                    district = district,
                    city = city,
                    isOnline = true,
                )
            } finally {
                conn.disconnect()
            }
        }.getOrNull()

        if (online != null) return@withContext online

        // Offline fallback: nearest known Turkish city/district
        val nearest = turkeyOfflinePlaces.minByOrNull { haversineKm(lat, lon, it.lat, it.lon) }
        if (nearest != null) {
            val dist = haversineKm(lat, lon, nearest.lat, nearest.lon)
            val label = if (dist < 15.0) nearest.name else "${nearest.name} çevresi"
            CurrentAddressInfo(
                title = label,
                subtitle = "${nearest.subtitle} · Çevrimdışı",
                district = nearest.name,
                city = nearest.subtitle.substringAfterLast(",").trim(),
                isOnline = false,
            )
        } else {
            CurrentAddressInfo(
                title = "Konum Alındı",
                subtitle = SpeedLocationManager.formatCoords(lat, lon),
                isOnline = false,
            )
        }
    }

    /**
     * Snaps a raw GPS coordinate onto the nearest real drivable road via OSRM
     * so the vehicle arrow never drifts into buildings or off-road during free driving.
     */
    suspend fun snapToNearestRoad(
        lat: Double,
        lon: Double,
    ): RoadSnapResult? = withContext(Dispatchers.IO) {
        runCatching {
            val urlStr = String.format(
                Locale.US,
                "https://router.project-osrm.org/nearest/v1/driving/%.6f,%.6f?number=1",
                lon,
                lat,
            )
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
                connectTimeout = 2500
                readTimeout = 3000
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                if (json.optString("code") != "Ok") return@runCatching null
                val waypoints = json.optJSONArray("waypoints") ?: return@runCatching null
                if (waypoints.length() == 0) return@runCatching null
                val wp = waypoints.getJSONObject(0)
                val loc = wp.optJSONArray("location") ?: return@runCatching null
                val snappedLon = loc.optDouble(0, Double.NaN)
                val snappedLat = loc.optDouble(1, Double.NaN)
                if (snappedLat.isNaN() || snappedLon.isNaN()) return@runCatching null
                val distM = wp.optDouble("distance", 999.0).toFloat()
                RoadSnapResult(
                    lat = snappedLat,
                    lon = snappedLon,
                    roadName = wp.optString("name").trim(),
                    distanceMeters = distM,
                )
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    /**
     * Instant zero-latency offline suggestions as the driver types.
     */
    fun instantOfflineSuggestions(
        query: String,
        originLat: Double,
        originLon: Double,
    ): List<GeocodedPlace> {
        val norm = normalizeTr(query)
        if (norm.isBlank()) return emptyList()
        return turkeyOfflinePlaces
            .filter { place ->
                normalizeTr(place.name).contains(norm) ||
                    normalizeTr(place.subtitle).contains(norm) ||
                    place.keywords.any { kw -> kw.startsWith(norm) || (norm.length >= 3 && (norm.contains(kw) || kw.contains(norm))) }
            }
            .map { place ->
                GeocodedPlace(
                    id = "tr_${normalizeTr(place.name).replace(' ', '_')}",
                    name = place.name,
                    subtitle = place.subtitle,
                    lat = place.lat,
                    lon = place.lon,
                    distanceKm = haversineKm(originLat, originLon, place.lat, place.lon),
                    fromOnlineSearch = false,
                    category = place.category,
                )
            }
            .sortedWith(
                compareBy<GeocodedPlace>(
                    { !normalizeTr(it.name).startsWith(norm) },
                    { it.distanceKm },
                )
            )
            .take(5)
    }

    /**
     * Google-style live autocomplete combining OpenStreetMap Nominatim results
     * (prioritized near the driver's real GPS position) with local Turkey places.
     */
    suspend fun autocompleteInTurkey(
        query: String,
        originLat: Double,
        originLon: Double,
        boundedNearMe: Boolean = false,
    ): List<GeocodedPlace> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext emptyList()

        val onlineResults = runCatching {
            fetchNominatimTurkey(cleanQuery, originLat, originLon, boundedNearMe)
        }.getOrDefault(emptyList())

        val offlineResults = if (boundedNearMe) emptyList() else instantOfflineSuggestions(cleanQuery, originLat, originLon)

        if (onlineResults.isEmpty()) {
            return@withContext offlineResults
        }

        // Deduplicate by normalized name + close location
        val merged = mutableListOf<GeocodedPlace>()
        onlineResults.forEach { place -> merged.add(place) }
        offlineResults.forEach { off ->
            val exists = merged.any {
                normalizeTr(it.name) == normalizeTr(off.name) ||
                    haversineKm(it.lat, it.lon, off.lat, off.lon) < 1.2
            }
            if (!exists && merged.size < 8) merged.add(off)
        }
        merged.sortedBy { it.distanceKm }.take(8)
    }

    suspend fun searchNearestInTurkey(
        query: String,
        originLat: Double,
        originLon: Double,
    ): List<GeocodedPlace> = autocompleteInTurkey(query, originLat, originLon, boundedNearMe = false)

    private fun fetchNominatimTurkey(
        query: String,
        originLat: Double,
        originLon: Double,
        boundedNearMe: Boolean,
    ): List<GeocodedPlace> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val spanLon = if (boundedNearMe) 0.30 else 1.2
        val spanLat = if (boundedNearMe) 0.25 else 1.0
        val left = String.format(Locale.US, "%.4f", originLon - spanLon)
        val right = String.format(Locale.US, "%.4f", originLon + spanLon)
        val top = String.format(Locale.US, "%.4f", originLat + spanLat)
        val bottom = String.format(Locale.US, "%.4f", originLat - spanLat)
        val boundedParam = if (boundedNearMe) 1 else 0
        val urlStr =
            "https://nominatim.openstreetmap.org/search?q=$encoded&format=jsonv2&addressdetails=1" +
                "&limit=8&countrycodes=tr&accept-language=tr&viewbox=$left,$top,$right,$bottom&bounded=$boundedParam"

        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
        }

        return try {
            if (conn.responseCode !in 200..299) return emptyList()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONArray(body)
            val list = mutableListOf<GeocodedPlace>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val lat = obj.optDouble("lat", Double.NaN)
                val lon = obj.optDouble("lon", Double.NaN)
                if (lat.isNaN() || lon.isNaN()) continue
                val displayName = obj.optString("display_name", query)
                val shortName = obj.optString("name", "").ifBlank {
                    displayName.substringBefore(",").trim()
                }
                val osmCategory = obj.optString("category", "")
                val osmType = obj.optString("type", "")
                val mappedCategory = mapOsmCategory(osmCategory, osmType, shortName)
                val address = obj.optJSONObject("address")
                val road = address?.optString("road").orEmpty()
                val district = address?.optString("suburb").orEmpty()
                    .ifBlank { address?.optString("town").orEmpty() }
                    .ifBlank { address?.optString("district").orEmpty() }
                    .ifBlank { address?.optString("county").orEmpty() }
                val city = address?.optString("city").orEmpty()
                    .ifBlank { address?.optString("province").orEmpty() }
                    .ifBlank { address?.optString("state").orEmpty() }
                val subtitle = listOf(road, district, city)
                    .filter { it.isNotBlank() && !it.equals(shortName, ignoreCase = true) }
                    .distinct()
                    .joinToString(", ")
                    .ifBlank { displayName.substringAfter(",", "Türkiye").trim() }

                val distKm = haversineKm(originLat, originLon, lat, lon)
                list.add(
                    GeocodedPlace(
                        id = "osm_${obj.optString("place_id", i.toString())}",
                        name = shortName,
                        subtitle = subtitle.take(86),
                        lat = lat,
                        lon = lon,
                        distanceKm = distKm,
                        fromOnlineSearch = true,
                        category = mappedCategory,
                    )
                )
            }
            list.sortedBy { it.distanceKm }
        } finally {
            conn.disconnect()
        }
    }

    private fun mapOsmCategory(category: String, type: String, name: String): String {
        val t = type.lowercase(Locale.US)
        val c = category.lowercase(Locale.US)
        val n = normalizeTr(name)
        return when {
            t == "fuel" || n.contains("petrol") || n.contains("opet") || n.contains("shell") || n.contains("bp ") -> "fuel"
            t == "charging_station" || n.contains("sarj") -> "charging"
            t == "hospital" || t == "clinic" || n.contains("hastane") -> "hospital"
            t == "pharmacy" || n.contains("eczane") -> "pharmacy"
            t == "parking" || n.contains("otopark") -> "parking"
            t == "restaurant" || t == "cafe" || t == "fast_food" || n.contains("restoran") || n.contains("kafe") -> "food"
            c == "aeroway" || t == "aerodrome" || n.contains("havalimani") -> "airport"
            c == "highway" || t == "residential" || t == "primary" || t == "secondary" -> "street"
            t == "city" || t == "town" || t == "administrative" -> "city"
            else -> "place"
        }
    }

    suspend fun calculateDrivingRoute(
        originLat: Double,
        originLon: Double,
        destLat: Double,
        destLon: Double,
        destName: String,
    ): ComputedRoute = withContext(Dispatchers.IO) {
        val onlineRoute = runCatching {
            fetchOsrmRoute(originLat, originLon, destLat, destLon, destName)
        }.getOrNull()

        if (onlineRoute != null) return@withContext onlineRoute

        // Offline fallback polyline when internet is unavailable
        val directKm = haversineKm(originLat, originLon, destLat, destLon).coerceAtLeast(0.2)
        val roadKm = (directKm * 1.24).toFloat()
        val totalM = roadKm * 1000f
        val avgKmh = if (roadKm > 80f) 96f else if (roadKm > 15f) 62f else 42f
        val etaMin = ((roadKm / avgKmh) * 60f).toInt().coerceAtLeast(1)

        val steps = 20
        val poly = (0..steps).map { i ->
            val t = i.toDouble() / steps
            LatLon(
                lat = originLat + (destLat - originLat) * t,
                lon = originLon + (destLon - originLon) * t,
            )
        }

        val fallbackSteps = listOf(
            RouteStep("Mevcut Yol", "Düz devam et", totalM * 0.45f, 0f, totalM * 0.45f, 50, false, 0, poly.first()),
            RouteStep("$destName Yönü", "Hedefe ilerle", totalM * 0.55f, totalM * 0.45f, totalM, 50, false, 0, poly[poly.size / 2]),
        )
        ComputedRoute(
            polyline = poly,
            steps = fallbackSteps,
            distanceKm = roadKm,
            etaMinutes = etaMin,
            nextManeuver = "Hedefe ilerle",
            maneuverDistanceM = (totalM * 0.45f).toInt(),
            nextStreet = destName,
            isRightTurn = true,
            isLiveOsrm = false,
        )
    }

    private fun fetchOsrmRoute(
        originLat: Double,
        originLon: Double,
        destLat: Double,
        destLon: Double,
        destName: String,
    ): ComputedRoute? {
        val urlStr = String.format(
            Locale.US,
            "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson&steps=true",
            originLon, originLat, destLon, destLat,
        )
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("User-Agent", USER_AGENT)
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
        }

        return try {
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val routes = json.optJSONArray("routes") ?: return null
            if (routes.length() == 0) return null
            val first = routes.getJSONObject(0)
            val distKm = (first.optDouble("distance", 0.0) / 1000.0).toFloat()
            val etaMin = (first.optDouble("duration", 0.0) / 60.0).toInt().coerceAtLeast(1)

            val coords = first.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return null
            val rawPoly = mutableListOf<LatLon>()
            for (i in 0 until coords.length()) {
                val pt = coords.getJSONArray(i)
                rawPoly.add(LatLon(lat = pt.getDouble(1), lon = pt.getDouble(0)))
            }
            val poly = if (rawPoly.size > 400) {
                val stride = (rawPoly.size / 320).coerceAtLeast(2)
                rawPoly.filterIndexed { idx, _ -> idx % stride == 0 || idx == rawPoly.lastIndex }
            } else {
                rawPoly
            }

            val parsedSteps = mutableListOf<RouteStep>()
            var runningOffset = 0f
            val legs = first.optJSONArray("legs")
            val stepsArr = legs?.optJSONObject(0)?.optJSONArray("steps")
            if (stepsArr != null) {
                for (i in 0 until stepsArr.length()) {
                    val step = stepsArr.getJSONObject(i)
                    val stepDist = step.optDouble("distance", 0.0).toFloat().coerceAtLeast(20f)
                    val stepDur = step.optDouble("duration", 0.0).toFloat().coerceAtLeast(1f)
                    val ref = step.optString("ref", "").trim()
                    val nameRaw = step.optString("name", "").trim()
                    val roadName = when {
                        nameRaw.isNotBlank() && ref.isNotBlank() -> "$ref · $nameRaw"
                        nameRaw.isNotBlank() -> nameRaw
                        ref.isNotBlank() -> ref
                        else -> if (i == stepsArr.length() - 1) destName else "Ana Yol"
                    }
                    val m = step.optJSONObject("maneuver")
                    val modifier = m?.optString("modifier", "").orEmpty()
                    val type = m?.optString("type", "").orEmpty()
                    val locArr = m?.optJSONArray("location")
                    val loc = if (locArr != null && locArr.length() >= 2) {
                        LatLon(lat = locArr.getDouble(1), lon = locArr.getDouble(0))
                    } else {
                        poly.first()
                    }
                    val trInfo = translateManeuver(type, modifier)
                    val avgStepKmh = (stepDist / stepDur) * 3.6f
                    val inferredLimit = inferTurkeySpeedLimit(roadName, ref, avgStepKmh, type)

                    parsedSteps.add(
                        RouteStep(
                            roadName = roadName,
                            maneuverText = trInfo.first,
                            distanceMeters = stepDist,
                            startOffsetMeters = runningOffset,
                            endOffsetMeters = runningOffset + stepDist,
                            speedLimitKmh = inferredLimit,
                            isRightTurn = trInfo.second,
                            laneHint = trInfo.third,
                            location = loc,
                            maneuverType = type,
                            maneuverModifier = modifier,
                        )
                    )
                    runningOffset += stepDist
                }
            }

            val firstNext = parsedSteps.getOrNull(1) ?: parsedSteps.firstOrNull()
            ComputedRoute(
                polyline = poly,
                steps = parsedSteps,
                distanceKm = distKm,
                etaMinutes = etaMin,
                nextManeuver = firstNext?.maneuverText ?: "Düz devam et",
                maneuverDistanceM = firstNext?.distanceMeters?.toInt() ?: 0,
                nextStreet = firstNext?.roadName ?: destName,
                isRightTurn = firstNext?.isRightTurn ?: true,
                isLiveOsrm = true,
            )
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Projects a real GPS coordinate onto the active route polyline so progress,
     * remaining distance, active step, and off-route detection reflect real driving.
     */
    fun projectOntoPolyline(
        polyline: List<LatLon>,
        lat: Double,
        lon: Double,
    ): PolylineProjection {
        if (polyline.size < 2) {
            return PolylineProjection(0f, 0f, 0, 0f, lat, lon)
        }
        var cumulativeMeters = 0f
        var bestProgress = 0f
        var bestDist = Double.MAX_VALUE
        var bestIdx = 0
        var bestBearing = 0f
        var bestLat = lat
        var bestLon = lon

        for (i in 0 until polyline.lastIndex) {
            val p1 = polyline[i]
            val p2 = polyline[i + 1]
            val segLen = (haversineKm(p1.lat, p1.lon, p2.lat, p2.lon) * 1000.0).coerceAtLeast(0.5)

            // Local equirectangular projection for fast accurate meter snapping
            val cosLat = cos(Math.toRadians(lat))
            val dx = (p2.lon - p1.lon) * cosLat
            val dy = p2.lat - p1.lat
            val px = (lon - p1.lon) * cosLat
            val py = lat - p1.lat
            val denom = dx * dx + dy * dy
            val t = if (denom > 1e-12) ((px * dx + py * dy) / denom).coerceIn(0.0, 1.0) else 0.0

            val projLat = p1.lat + (p2.lat - p1.lat) * t
            val projLon = p1.lon + (p2.lon - p1.lon) * t
            val distM = haversineKm(lat, lon, projLat, projLon) * 1000.0

            if (distM < bestDist) {
                bestDist = distM
                bestProgress = cumulativeMeters + (segLen * t).toFloat()
                bestIdx = i
                bestBearing = bearingDegrees(p1, p2)
                bestLat = projLat
                bestLon = projLon
            }
            cumulativeMeters += segLen.toFloat()
        }
        return PolylineProjection(
            progressMeters = bestProgress,
            distanceFromRouteMeters = bestDist.toFloat(),
            closestIndex = bestIdx,
            segmentBearing = bestBearing,
            snappedLat = bestLat,
            snappedLon = bestLon,
        )
    }

    /**
     * Offsets a real coordinate by distance and heading (used to mark mobile radar ahead on road).
     */
    fun offsetCoordinate(
        lat: Double,
        lon: Double,
        bearingDeg: Float,
        distanceMeters: Double,
    ): LatLon {
        val r = 6371000.0
        val d = distanceMeters / r
        val brng = Math.toRadians(bearingDeg.toDouble())
        val lat1 = Math.toRadians(lat)
        val lon1 = Math.toRadians(lon)
        val lat2 = asin(sin(lat1) * cos(d) + cos(lat1) * sin(d) * cos(brng))
        val lon2 = lon1 + atan2(sin(brng) * sin(d) * cos(lat1), cos(d) - sin(lat1) * sin(lat2))
        return LatLon(Math.toDegrees(lat2), Math.toDegrees(lon2))
    }

    fun compassDirection(bearingDeg: Float): String {
        val dirs = listOf("K", "KD", "D", "GD", "G", "GB", "B", "KB")
        val normalized = ((bearingDeg % 360f) + 360f) % 360f
        val idx = (((normalized + 22.5f) / 45f).toInt()) % 8
        return dirs[idx]
    }

    fun inferLimitFromRoadName(roadName: String): Int {
        return inferTurkeySpeedLimit(roadName = roadName, ref = "", avgSpeedKmh = 0f, maneuverType = "")
    }

    /**
     * Queries OpenStreetMap Overpass API for the real posted maxspeed tag or
     * road highway classification at the given GPS coordinate in Turkey.
     */
    suspend fun fetchOsmRoadSpeedLimit(
        lat: Double,
        lon: Double,
        fallbackRoadName: String,
    ): Pair<Int, String> = withContext(Dispatchers.IO) {
        val query = String.format(
            Locale.US,
            "[out:json][timeout:4];way(around:45,%.6f,%.6f)[\"highway\"];out tags 4;",
            lat,
            lon,
        )
        val encoded = URLEncoder.encode(query, "UTF-8")
        val endpoints = listOf(
            "https://overpass-api.de/api/interpreter?data=$encoded",
            "https://overpass.kumi.systems/api/interpreter?data=$encoded",
        )
        var online: Pair<Int, String>? = null
        for (urlStr in endpoints) {
            online = runCatching {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Accept", "application/json")
                    connectTimeout = 4000
                    readTimeout = 4500
                }
                try {
                    if (conn.responseCode !in 200..299) return@runCatching null
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val elements = JSONObject(body).optJSONArray("elements") ?: return@runCatching null
                    var bestLimit: Int? = null
                    var bestRoadName = fallbackRoadName
                    var bestPriority = -1

                    for (i in 0 until elements.length()) {
                        val tags = elements.getJSONObject(i).optJSONObject("tags") ?: continue
                        val highway = tags.optString("highway", "")
                        val maxspeedStr = tags.optString("maxspeed", "")
                        val name = tags.optString("name", "").ifBlank { tags.optString("ref", "") }
                        val parsedMax = maxspeedStr.filter(Char::isDigit).toIntOrNull()?.takeIf { it in 10..150 }
                        val priority = when {
                            parsedMax != null -> 100
                            highway in listOf("motorway", "trunk", "primary", "secondary") -> 50
                            highway in listOf("tertiary", "unclassified", "residential", "living_street") -> 25
                            else -> 5
                        }
                        if (priority > bestPriority) {
                            bestPriority = priority
                            bestLimit = parsedMax ?: inferTurkeySpeedLimitByHighway(highway, name)
                            if (name.isNotBlank()) bestRoadName = name
                        }
                    }
                    if (bestLimit != null) bestLimit to bestRoadName else null
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
            if (online != null) break
        }

        online ?: (inferLimitFromRoadName(fallbackRoadName) to fallbackRoadName)
    }

    private fun inferTurkeySpeedLimitByHighway(highway: String, roadName: String): Int {
        return when (highway) {
            "motorway", "motorway_link" -> 120
            "trunk", "trunk_link" -> 110
            "primary", "primary_link" -> 90
            "secondary", "secondary_link" -> 70
            "tertiary", "tertiary_link", "unclassified" -> 50
            "residential", "living_street", "service" -> 30
            else -> inferTurkeySpeedLimit(roadName, "", 0f, "")
        }
    }

    private fun inferTurkeySpeedLimit(
        roadName: String,
        ref: String,
        avgSpeedKmh: Float,
        maneuverType: String,
    ): Int {
        val combined = normalizeTr("$ref $roadName")
        val hasMotorwayCode = Regex("\\bo\\s*-?\\s*\\d{1,2}\\b").containsMatchIn(combined)
        val hasStateHighwayCode = Regex("\\b[de]\\s*-?\\s*\\d{2,3}\\b").containsMatchIn(combined)
        val isIntercityRoad = combined.contains("yolu") &&
            (combined.contains("-") || hasStateHighwayCode || combined.contains("karayol"))
        return when {
            maneuverType == "roundabout" || maneuverType == "rotary" -> 30
            hasMotorwayCode || combined.contains("otoyol") || combined.contains("otoban") ||
                combined.contains("avrupa") || combined.contains("anadolu otoyol") || avgSpeedKmh >= 98f -> 120
            combined.contains("cevreyol") || combined.contains("cevre yolu") ||
                hasStateHighwayCode || isIntercityRoad || combined.contains("karayol") ||
                avgSpeedKmh >= 72f -> 90
            combined.contains("bulvar") || combined.contains("sahil") || combined.contains("kopru") ||
                combined.contains("cadde") && avgSpeedKmh >= 50f || avgSpeedKmh >= 52f -> 70
            combined.contains("sokak") || combined.contains("mahalle") || combined.contains("park") ||
                (avgSpeedKmh in 1f..25f) -> 30
            else -> 50
        }
    }

    private fun translateManeuver(type: String, modifier: String): Triple<String, Boolean, Int> {
        return when {
            type == "roundabout" || type == "rotary" -> Triple("Dönel kavşaktan çık", true, 1)
            type == "arrive" -> Triple("Hedefe varıyorsunuz", true, 0)
            modifier.contains("slight right") -> Triple("Hafif sağa yönel", true, 1)
            modifier.contains("slight left") -> Triple("Hafif sola yönel", false, -1)
            modifier.contains("sharp right") -> Triple("Keskin sağa dön", true, 1)
            modifier.contains("sharp left") -> Triple("Keskin sola dön", false, -1)
            modifier.contains("right") -> Triple("Sağa dön", true, 1)
            modifier.contains("left") -> Triple("Sola dön", false, -1)
            modifier.contains("uturn") -> Triple("U dönüşü yap", false, -1)
            else -> Triple("Düz devam et", true, 0)
        }
    }

    /**
     * Generates natural Turkish turn-by-turn voice instructions for car navigation.
     * Returns null for non-actionable plain straight segments during distance triggers.
     */
    fun buildVoiceManeuverPhrase(
        type: String,
        modifier: String,
        roadName: String,
        distanceMeters: Int,
        isImmediate: Boolean,
        includeStraightFallback: Boolean = false,
    ): String? {
        val action = when {
            type == "arrive" -> "hedefe ulaşıyorsunuz"
            type == "roundabout" || type == "rotary" -> "dönel kavşaktan çıkın"
            modifier.contains("uturn") -> "U dönüşü yapın"
            modifier.contains("sharp right") -> "keskin sağa dönün"
            modifier.contains("sharp left") -> "keskin sola dönün"
            modifier.contains("slight right") -> "hafif sağa yönelin"
            modifier.contains("slight left") -> "hafif sola yönelin"
            modifier.contains("right") -> "sağa dönün"
            modifier.contains("left") -> "sola dönün"
            includeStraightFallback -> "düz devam edin"
            else -> return null
        }

        val cleanRoad = roadName.trim().takeIf {
            it.isNotBlank() && !it.equals("Ana Yol", ignoreCase = true) && !it.equals("Mevcut Yol", ignoreCase = true)
        }
        val roundedDist = when {
            distanceMeters >= 450 -> (distanceMeters / 50) * 50
            distanceMeters >= 100 -> (distanceMeters / 20) * 20
            else -> (distanceMeters / 10) * 10
        }.coerceAtLeast(10)

        return if (isImmediate) {
            if (type == "arrive") "Hedefe ulaşıyorsunuz."
            else "Şimdi $action."
        } else {
            val roadClause = if (cleanRoad != null && distanceMeters >= 160 && type != "arrive") {
                " $cleanRoad yönüne."
            } else {
                ""
            }
            "$roundedDist metre sonra $action.$roadClause"
        }
    }

    fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    fun bearingDegrees(from: LatLon, to: LatLon): Float {
        val lat1 = Math.toRadians(from.lat)
        val lat2 = Math.toRadians(to.lat)
        val dLon = Math.toRadians(to.lon - from.lon)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        return ((Math.toDegrees(atan2(y, x)) + 360.0) % 360.0).toFloat()
    }

    fun formatDistance(distanceKm: Double): String {
        return if (distanceKm < 1.0) {
            val meters = (distanceKm * 1000.0).toInt().coerceAtLeast(10)
            "$meters m"
        } else {
            String.format(Locale.US, "%.1f km", distanceKm)
        }
    }

    fun normalizeTr(text: String): String {
        return text.lowercase(trLocale)
            .replace('ı', 'i')
            .replace('ğ', 'g')
            .replace('ü', 'u')
            .replace('ş', 's')
            .replace('ö', 'o')
            .replace('ç', 'c')
            .trim()
    }
}
