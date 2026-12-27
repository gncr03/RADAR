package com.example.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.Locale

data class ParsedSharedLocation(
    val title: String,
    val lat: Double,
    val lon: Double,
    val rawText: String,
    val senderLabel: String,
)

/**
 * Parses WhatsApp shared locations, geo: URIs, Google Maps links (including
 * shortened maps.app.goo.gl / goo.gl/maps redirects), raw coordinates, and
 * plain Turkish address text into actionable destination coordinates.
 */
object LocationLinkParser {

    private const val USER_AGENT = "VeloDrive-TurkeyNav/1.0"
    private val URL_REGEX = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val LAT_LON_PAIR_REGEX = Regex("""(-?\d{1,2}\.\d{3,})\s*,\s*(-?\d{1,3}\.\d{3,})""")
    private val GEO_URI_REGEX = Regex("""geo:(-?\d{1,2}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)""", RegexOption.IGNORE_CASE)
    private val AT_COORDS_REGEX = Regex("""@(-?\d{1,2}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)""")
    private val QUERY_COORDS_REGEX = Regex("""(?:q|query|ll|daddr|destination|loc:)(?:=|:|\s)*(-?\d{1,2}\.\d+)\s*(?:,|%2C|\s+)\s*(-?\d{1,3}\.\d+)""", RegexOption.IGNORE_CASE)
    private val BANG_COORDS_REGEX = Regex("""!3d(-?\d{1,2}\.\d+)!4d(-?\d{1,3}\.\d+)""")

    suspend fun parse(
        rawInput: String,
        originLat: Double,
        originLon: Double,
        defaultSenderLabel: String = "Telefon",
    ): ParsedSharedLocation? = withContext(Dispatchers.IO) {
        val raw = rawInput.trim()
        if (raw.isEmpty()) return@withContext null

        val sourceLabel = detectSenderLabel(raw, defaultSenderLabel)

        // 1. Direct geo: URI (e.g., geo:40.9904,29.0291?q=40.9904,29.0291(Kadikoy))
        extractGeoUri(raw)?.let { (lat, lon, label) ->
            return@withContext ParsedSharedLocation(
                title = sanitizeTitle(label, lat, lon),
                lat = lat,
                lon = lon,
                rawText = raw.take(1000),
                senderLabel = sourceLabel,
            )
        }

        // 2. Direct coordinate extraction from raw text/URL
        extractCoords(raw)?.let { (lat, lon) ->
            val title = extractLabelFromText(raw)
            return@withContext ParsedSharedLocation(
                title = sanitizeTitle(title, lat, lon),
                lat = lat,
                lon = lon,
                rawText = raw.take(1000),
                senderLabel = sourceLabel,
            )
        }

        // 3. Expand shortened Google Maps URLs (maps.app.goo.gl / goo.gl/maps)
        val foundUrl = URL_REGEX.find(raw)?.value
        if (foundUrl != null && isShortMapsUrl(foundUrl)) {
            val expanded = followRedirects(foundUrl)
            if (expanded != null) {
                extractCoords(expanded)?.let { (lat, lon) ->
                    val title = extractLabelFromText(raw).ifBlank { extractLabelFromMapsUrl(expanded) }
                    return@withContext ParsedSharedLocation(
                        title = sanitizeTitle(title, lat, lon),
                        lat = lat,
                        lon = lon,
                        rawText = raw.take(1000),
                        senderLabel = sourceLabel,
                    )
                }
                val placeQuery = extractPlaceQueryFromMapsUrl(expanded)
                if (!placeQuery.isNullOrBlank()) {
                    val found = TurkeyGeoService.searchNearestInTurkey(placeQuery, originLat, originLon).firstOrNull()
                    if (found != null) {
                        return@withContext ParsedSharedLocation(
                            title = sanitizeTitle(found.name, found.lat, found.lon),
                            lat = found.lat,
                            lon = found.lon,
                            rawText = raw.take(1000),
                            senderLabel = sourceLabel,
                        )
                    }
                }
            }
        }

        // 4. Fallback: geocode plain address/place text (remove URLs first if any)
        val cleanedQuery = raw
            .replace(URL_REGEX, " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleanedQuery.length >= 2) {
            val match = TurkeyGeoService.searchNearestInTurkey(cleanedQuery, originLat, originLon).firstOrNull()
            if (match != null) {
                return@withContext ParsedSharedLocation(
                    title = sanitizeTitle(match.name, match.lat, match.lon),
                    lat = match.lat,
                    lon = match.lon,
                    rawText = raw.take(1000),
                    senderLabel = sourceLabel,
                )
            }
        }

        null
    }

    private fun extractGeoUri(text: String): Triple<Double, Double, String>? {
        val m = GEO_URI_REGEX.find(text) ?: return null
        val lat = m.groupValues[1].toDoubleOrNull() ?: return null
        val lon = m.groupValues[2].toDoubleOrNull() ?: return null
        if (!isValidCoord(lat, lon)) return null
        val parenLabel = Regex("""\(([^)]+)\)""").find(text)?.groupValues?.get(1)?.let { decodeSafe(it) }.orEmpty()
        val queryLabel = if (parenLabel.isBlank()) {
            Regex("""[?&]q=([^&]+)""").find(text)?.groupValues?.get(1)?.let { q ->
                val dec = decodeSafe(q)
                if (LAT_LON_PAIR_REGEX.matches(dec.trim())) "" else dec
            }.orEmpty()
        } else {
            ""
        }
        return Triple(lat, lon, parenLabel.ifBlank { queryLabel })
    }

    private fun extractCoords(text: String): Pair<Double, Double>? {
        val decoded = decodeSafe(text)
        listOf(BANG_COORDS_REGEX, AT_COORDS_REGEX, QUERY_COORDS_REGEX, LAT_LON_PAIR_REGEX).forEach { regex ->
            val m = regex.find(decoded)
            if (m != null) {
                val lat = m.groupValues[1].toDoubleOrNull()
                val lon = m.groupValues[2].toDoubleOrNull()
                if (lat != null && lon != null && isValidCoord(lat, lon)) {
                    return lat to lon
                }
            }
        }
        return null
    }

    private fun isShortMapsUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        return lower.contains("maps.app.goo.gl") ||
            lower.contains("goo.gl/maps") ||
            lower.contains("g.co/kgs")
    }

    private fun followRedirects(initialUrl: String): String? {
        var current = initialUrl
        repeat(5) {
            val conn = runCatching {
                (URL(current).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", USER_AGENT)
                    connectTimeout = 5000
                    readTimeout = 5000
                }
            }.getOrNull() ?: return current
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: return current
                    current = if (loc.startsWith("http", ignoreCase = true)) {
                        loc
                    } else {
                        URL(URL(current), loc).toString()
                    }
                    if (extractCoords(current) != null) return current
                } else {
                    val bodySnippet = runCatching {
                        conn.inputStream.bufferedReader().use { r ->
                            val buf = CharArray(4096)
                            val n = r.read(buf)
                            if (n > 0) String(buf, 0, n) else ""
                        }
                    }.getOrDefault("")
                    return if (extractCoords(bodySnippet) != null) "$current $bodySnippet" else current
                }
            } catch (_: Exception) {
                return current
            } finally {
                conn.disconnect()
            }
        }
        return current
    }

    private fun extractLabelFromText(raw: String): String {
        val withoutUrls = raw.replace(URL_REGEX, " ")
            .replace(LAT_LON_PAIR_REGEX, " ")
            .replace(Regex("""geo:[^\s]+""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""[:\-–•|]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return if (withoutUrls.length in 2..90) withoutUrls else ""
    }

    private fun extractLabelFromMapsUrl(url: String): String {
        val placeMatch = Regex("""/maps/place/([^/@?]+)""", RegexOption.IGNORE_CASE).find(url)
        if (placeMatch != null) {
            return decodeSafe(placeMatch.groupValues[1]).replace('+', ' ').trim()
        }
        return extractPlaceQueryFromMapsUrl(url).orEmpty()
    }

    private fun extractPlaceQueryFromMapsUrl(url: String): String? {
        val m = Regex("""[?&](?:q|query|destination)=([^&]+)""", RegexOption.IGNORE_CASE).find(url) ?: return null
        val decoded = decodeSafe(m.groupValues[1]).replace('+', ' ').trim()
        return if (LAT_LON_PAIR_REGEX.matches(decoded) || decoded.isBlank()) null else decoded
    }

    private fun detectSenderLabel(raw: String, fallback: String): String {
        val lower = raw.lowercase(Locale.US)
        return when {
            lower.contains("whatsapp") || lower.contains("wa.me") -> "WhatsApp Konumu"
            lower.contains("maps.google") || lower.contains("goo.gl") || lower.contains("google.com/maps") -> "Google Haritalar"
            lower.startsWith("geo:") -> "Harita Paylaşımı"
            else -> fallback
        }.take(80)
    }

    private fun sanitizeTitle(candidate: String, lat: Double, lon: Double): String {
        val trimmed = candidate.trim().take(120)
        return if (trimmed.length >= 2) {
            trimmed
        } else {
            String.format(Locale.US, "Paylaşılan Konum (%.4f, %.4f)", lat, lon)
        }
    }

    private fun decodeSafe(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    private fun isValidCoord(lat: Double, lon: Double): Boolean =
        lat in -90.0..90.0 && lon in -180.0..180.0 && !(lat == 0.0 && lon == 0.0)
}
