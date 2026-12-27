package com.example.service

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

/**
 * Real Turkey geocoding (OpenStreetMap Nominatim, countrycodes=tr) and driving
 * route calculation (OSRM) returning full road polyline + step-by-step streets
 * and Turkish road-class speed limits for advance next-road speed limit preview.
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
    )

    val turkeyOfflinePlaces: List<OfflinePlace> = listOf(
        OfflinePlace("Kadıköy", "İstanbul · Anadolu Yakası", 40.9904, 29.0291, listOf("kadikoy", "moda", "bagdat")),
        OfflinePlace("Moda Sahil", "Kadıköy, İstanbul", 40.9803, 29.0252, listOf("ev", "home", "moda")),
        OfflinePlace("Taksim Meydanı", "Beyoğlu, İstanbul", 41.0369, 28.9851, listOf("taksim", "beyoglu", "istiklal")),
        OfflinePlace("Beşiktaş", "İstanbul · Avrupa Yakası", 41.0422, 29.0067, listOf("besiktas", "ortakoy")),
        OfflinePlace("Levent Finans Merkezi", "Beşiktaş, İstanbul", 41.0819, 29.0124, listOf("levent", "is", "work", "plaza")),
        OfflinePlace("Üsküdar", "İstanbul · Anadolu Yakası", 41.0235, 29.0151, listOf("uskudar", "kiz kulesi")),
        OfflinePlace("Şişli", "İstanbul · Avrupa Yakası", 41.0605, 28.9877, listOf("sisli", "mecidiyekoy", "nisantasi")),
        OfflinePlace("Fatih / Sultanahmet", "Tarihi Yarımada, İstanbul", 41.0054, 28.9768, listOf("fatih", "sultanahmet", "ayasofya", "eminonu")),
        OfflinePlace("Bakırköy", "İstanbul · Avrupa Yakası", 40.9786, 28.8721, listOf("bakirkoy", "florya")),
        OfflinePlace("Ataşehir", "İstanbul · Finans Şehri", 40.9923, 29.1244, listOf("atasehir")),
        OfflinePlace("Sarıyer", "İstanbul · Boğaz Kuzeyi", 41.1670, 29.0504, listOf("sariyer", "maslak")),
        OfflinePlace("İstanbul Havalimanı (IST)", "Arnavutköy, İstanbul", 41.2753, 28.7519, listOf("havalimani", "airport", "ist", "ucus")),
        OfflinePlace("Sabiha Gökçen (SAW)", "Pendik, İstanbul", 40.8986, 29.3092, listOf("sabiha", "saw", "havalimani")),
        OfflinePlace("Bursa", "Osmangazi, Bursa", 40.1885, 29.0610, listOf("bursa", "uludag", "osmangazi")),
        OfflinePlace("Kocaeli / İzmit", "Körfez Bağlantısı", 40.7654, 29.9408, listOf("kocaeli", "izmit", "gebze")),
        OfflinePlace("Edirne", "Selimiye Meydanı, Edirne", 41.6772, 26.5557, listOf("edirne", "trakya")),
        OfflinePlace("Sakarya / Adapazarı", "Sakarya", 40.7569, 30.3783, listOf("sakarya", "adapazari")),
        OfflinePlace("Tekirdağ", "Süleymanpaşa, Tekirdağ", 40.9781, 27.5117, listOf("tekirdag")),
        OfflinePlace("Çanakkale", "Merkez, Çanakkale", 40.1553, 26.4142, listOf("canakkale", "gelibolu")),
        OfflinePlace("Balıkesir", "Karesi, Balıkesir", 39.6484, 27.8826, listOf("balikesir", "edremit", "ayvalik")),
        OfflinePlace("Ankara / Kızılay", "Çankaya, Ankara", 39.9208, 32.8541, listOf("ankara", "kizilay", "cankaya", "baskent")),
        OfflinePlace("Anıtkabir", "Çankaya, Ankara", 39.9250, 32.8369, listOf("anitkabir", "ankara")),
        OfflinePlace("Esenboğa Havalimanı (ESB)", "Akyurt, Ankara", 40.1281, 32.9951, listOf("esenboga", "esb")),
        OfflinePlace("Konya", "Selçuklu, Konya", 37.8746, 32.4932, listOf("konya", "mevlana")),
        OfflinePlace("Eskişehir", "Tepebaşı, Eskişehir", 39.7767, 30.5206, listOf("eskisehir", "odunpazari")),
        OfflinePlace("Kayseri", "Melikgazi, Kayseri", 38.7312, 35.4787, listOf("kayseri", "erciyes")),
        OfflinePlace("Kapadokya / Göreme", "Nevşehir", 38.6431, 34.8289, listOf("kapadokya", "goreme", "nevsehir", "urgup")),
        OfflinePlace("Sivas", "Merkez, Sivas", 39.7477, 37.0179, listOf("sivas")),
        OfflinePlace("İzmir / Konak", "Konak Meydanı, İzmir", 38.4192, 27.1287, listOf("izmir", "konak", "alsancak", "kordon")),
        OfflinePlace("Bornova", "İzmir", 38.4697, 27.2139, listOf("bornova")),
        OfflinePlace("Adnan Menderes (ADB)", "Gaziemir, İzmir", 38.2924, 27.1570, listOf("adb", "adnan menderes")),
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

    suspend fun searchNearestInTurkey(
        query: String,
        originLat: Double,
        originLon: Double,
    ): List<GeocodedPlace> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext emptyList()

        val onlineResults = runCatching {
            fetchNominatimTurkey(cleanQuery, originLat, originLon)
        }.getOrDefault(emptyList())

        if (onlineResults.isNotEmpty()) {
            return@withContext onlineResults.sortedBy { it.distanceKm }
        }
        searchOfflineTurkey(cleanQuery, originLat, originLon)
    }

    private fun fetchNominatimTurkey(
        query: String,
        originLat: Double,
        originLon: Double,
    ): List<GeocodedPlace> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val left = String.format(Locale.US, "%.4f", originLon - 1.5)
        val right = String.format(Locale.US, "%.4f", originLon + 1.5)
        val top = String.format(Locale.US, "%.4f", originLat + 1.2)
        val bottom = String.format(Locale.US, "%.4f", originLat - 1.2)
        val urlStr =
            "https://nominatim.openstreetmap.org/search?q=$encoded&format=jsonv2&addressdetails=1" +
                "&limit=8&countrycodes=tr&accept-language=tr&viewbox=$left,$top,$right,$bottom&bounded=0"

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
                val address = obj.optJSONObject("address")
                val district = address?.optString("suburb").orEmpty()
                    .ifBlank { address?.optString("district").orEmpty() }
                    .ifBlank { address?.optString("county").orEmpty() }
                val city = address?.optString("city").orEmpty()
                    .ifBlank { address?.optString("province").orEmpty() }
                    .ifBlank { address?.optString("state").orEmpty() }
                val subtitle = listOf(district, city)
                    .filter { it.isNotBlank() && !it.equals(shortName, ignoreCase = true) }
                    .distinct()
                    .joinToString(", ")
                    .ifBlank { displayName.substringAfter(",", "Türkiye").trim() }

                val distKm = haversineKm(originLat, originLon, lat, lon)
                list.add(
                    GeocodedPlace(
                        id = "osm_${obj.optString("place_id", i.toString())}",
                        name = shortName,
                        subtitle = subtitle.take(80),
                        lat = lat,
                        lon = lon,
                        distanceKm = distKm,
                        fromOnlineSearch = true,
                    )
                )
            }
            list.sortedBy { it.distanceKm }
        } finally {
            conn.disconnect()
        }
    }

    private fun searchOfflineTurkey(
        query: String,
        originLat: Double,
        originLon: Double,
    ): List<GeocodedPlace> {
        val norm = normalizeTr(query)

        val poiMatch = when {
            norm.contains("yakit") || norm.contains("benzin") || norm.contains("akaryakit") || norm.contains("petrol") ->
                Triple("En Yakın Yakıt İstasyonu", "Akaryakıt · Türkiye Geneli", 0.014 to 0.018)
            norm.contains("sarj") || norm.contains("ev") || norm.contains("elektrik") ->
                Triple("En Yakın Hızlı Şarj (EV)", "180 kW DC İstasyon", -0.012 to 0.021)
            norm.contains("hastane") || norm.contains("saglik") || norm.contains("acil") ->
                Triple("En Yakın Hastane", "Acil Servis", 0.019 to -0.015)
            norm.contains("eczane") ->
                Triple("En Yakın Nöbetçi Eczane", "Sağlık Noktası", 0.008 to 0.010)
            norm.contains("otopark") || norm.contains("park") ->
                Triple("En Yakın Kapalı Otopark", "7/24 Güvenli Park", -0.007 to 0.009)
            norm.contains("kafe") || norm.contains("kahve") || norm.contains("restoran") || norm.contains("yemek") ->
                Triple("En Yakın Mola & Restoran", "Yakın Çevre", 0.011 to -0.008)
            else -> null
        }

        val matches = turkeyOfflinePlaces
            .filter { place ->
                normalizeTr(place.name).contains(norm) ||
                    normalizeTr(place.subtitle).contains(norm) ||
                    place.keywords.any { kw -> norm.contains(kw) || kw.contains(norm) }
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
                )
            }
            .sortedBy { it.distanceKm }

        if (poiMatch != null) {
            val (title, sub, offset) = poiMatch
            val pLat = originLat + offset.first
            val pLon = originLon + offset.second
            val poiPlace = GeocodedPlace(
                id = "poi_${System.currentTimeMillis()}",
                name = title,
                subtitle = sub,
                lat = pLat,
                lon = pLon,
                distanceKm = haversineKm(originLat, originLon, pLat, pLon),
                fromOnlineSearch = false,
            )
            return listOf(poiPlace) + matches.take(4)
        }

        if (matches.isNotEmpty()) return matches.take(6)

        val fallbackLat = originLat + 0.022
        val fallbackLon = originLon + 0.026
        return listOf(
            GeocodedPlace(
                id = "custom_${System.currentTimeMillis()}",
                name = query.replaceFirstChar { it.uppercase(trLocale) },
                subtitle = "Konumunuza en yakın eşleşme",
                lat = fallbackLat,
                lon = fallbackLon,
                distanceKm = haversineKm(originLat, originLon, fallbackLat, fallbackLon),
                fromOnlineSearch = false,
            )
        )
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

        // Smooth offline route fallback with realistic multi-segment speed limits
        val directKm = haversineKm(originLat, originLon, destLat, destLon).coerceAtLeast(0.4)
        val roadKm = (directKm * 1.26).toFloat()
        val totalM = roadKm * 1000f
        val avgKmh = if (roadKm > 80f) 96f else if (roadKm > 15f) 62f else 42f
        val etaMin = ((roadKm / avgKmh) * 60f).toInt().coerceAtLeast(2)

        val steps = 24
        val poly = (0..steps).map { i ->
            val t = i.toDouble() / steps
            val bend = sin(t * Math.PI) * (directKm * 0.0012).coerceAtMost(0.06)
            LatLon(
                lat = originLat + (destLat - originLat) * t + bend,
                lon = originLon + (destLon - originLon) * t - bend * 0.5,
            )
        }

        val fallbackSteps = buildFallbackSteps(totalM, destName, poly)
        ComputedRoute(
            polyline = poly,
            steps = fallbackSteps,
            distanceKm = roadKm,
            etaMinutes = etaMin,
            nextManeuver = fallbackSteps.getOrNull(1)?.maneuverText ?: "Düz devam et",
            maneuverDistanceM = fallbackSteps.getOrNull(1)?.distanceMeters?.toInt() ?: 380,
            nextStreet = fallbackSteps.getOrNull(1)?.roadName ?: "$destName Yönü",
            isRightTurn = fallbackSteps.getOrNull(1)?.isRightTurn ?: true,
            isLiveOsrm = false,
        )
    }

    private fun buildFallbackSteps(
        totalM: Float,
        destName: String,
        poly: List<LatLon>,
    ): List<RouteStep> {
        val mid = poly[poly.size / 2]
        val end = poly.last()
        return if (totalM > 15000f) {
            listOf(
                RouteStep("Şehir Çıkış Bulvarı", "Düz devam et", 1800f, 0f, 1800f, 70, false, 0, poly.first()),
                RouteStep("Çevreyolu Bağlantısı", "Sağa bağlan", 4200f, 1800f, 6000f, 90, true, 1, poly[poly.size / 4]),
                RouteStep("Otoyol Ana Koridor", "Otoyoldan devam et", totalM - 8500f, 6000f, totalM - 2500f, 120, false, 0, mid),
                RouteStep("$destName Giriş Yolu", "Sağa çık", 2500f, totalM - 2500f, totalM, 50, true, 1, end),
            )
        } else {
            val s1 = (totalM * 0.28f).coerceAtLeast(350f)
            val s2 = (totalM * 0.44f).coerceAtLeast(500f)
            val s3 = (totalM - s1 - s2).coerceAtLeast(300f)
            listOf(
                RouteStep("Boğaziçi Bulvarı", "Düz devam et", s1, 0f, s1, 70, false, 0, poly.first()),
                RouteStep("Sahil Yolu / Bağlantı", "Sağa dön", s2, s1, s1 + s2, 90, true, 1, mid),
                RouteStep("$destName Caddesi", "Hedefe ilerle", s3, s1 + s2, s1 + s2 + s3, 50, false, 0, end),
            )
        }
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
            // Downsample huge cross-country polylines for silky-smooth rendering
            val poly = if (rawPoly.size > 380) {
                val stride = (rawPoly.size / 300).coerceAtLeast(2)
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
                    val stepDist = step.optDouble("distance", 0.0).toFloat().coerceAtLeast(25f)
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
                maneuverDistanceM = firstNext?.distanceMeters?.toInt() ?: 320,
                nextStreet = firstNext?.roadName ?: "$destName Yönü",
                isRightTurn = firstNext?.isRightTurn ?: true,
                isLiveOsrm = true,
            )
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Infers realistic Turkish road speed limit from road name/ref code and OSRM travel speed.
     */
    private fun inferTurkeySpeedLimit(
        roadName: String,
        ref: String,
        avgSpeedKmh: Float,
        maneuverType: String,
    ): Int {
        val combined = normalizeTr("$ref $roadName")
        return when {
            maneuverType == "roundabout" || maneuverType == "rotary" -> 30
            combined.contains("o-") || combined.contains("otoyol") || combined.contains("avrupa") || combined.contains("anadolu otoyol") || avgSpeedKmh >= 92f -> 120
            combined.contains("e-80") || combined.contains("e-5") || combined.contains("d-") || combined.contains("cevreyol") || combined.contains("karayol") || avgSpeedKmh >= 72f -> 90
            combined.contains("bulvar") || combined.contains("sahil") || combined.contains("kopru") || avgSpeedKmh >= 50f -> 70
            combined.contains("sokak") || combined.contains("mahalle") || combined.contains("park") || avgSpeedKmh < 26f -> 30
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

    fun interpolateAlongPolyline(
        polyline: List<LatLon>,
        distanceMeters: Float,
    ): Pair<LatLon, Float> {
        if (polyline.isEmpty()) return LatLon(41.0082, 28.9784) to 0f
        if (polyline.size == 1) return polyline.first() to 0f

        var remaining = distanceMeters.coerceAtLeast(0f).toDouble()
        for (i in 0 until polyline.lastIndex) {
            val p1 = polyline[i]
            val p2 = polyline[i + 1]
            val segM = (haversineKm(p1.lat, p1.lon, p2.lat, p2.lon) * 1000.0).coerceAtLeast(0.5)
            if (remaining <= segM) {
                val t = (remaining / segM).coerceIn(0.0, 1.0)
                val pos = LatLon(
                    lat = p1.lat + (p2.lat - p1.lat) * t,
                    lon = p1.lon + (p2.lon - p1.lon) * t,
                )
                return pos to bearingDegrees(p1, p2)
            }
            remaining -= segM
        }
        val prev = polyline[polyline.lastIndex - 1]
        return polyline.last() to bearingDegrees(prev, polyline.last())
    }

    private fun normalizeTr(text: String): String {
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
