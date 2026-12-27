package com.example.data

import com.example.model.NavigationDestination
import com.example.model.RadarPoint
import com.example.model.RadarType

object CockpitFixtures {

    // Turkey map bounding center
    const val TURKEY_CENTER_LAT = 39.05
    const val TURKEY_CENTER_LON = 35.15

    // Real geographic coordinates of known EDS / corridor radar checkpoints across Turkey
    val initialRadars = listOf(
        RadarPoint(
            id = "rad_1",
            title = "15 Temmuz Köprüsü Girişi EDS",
            type = RadarType.FIXED_CAMERA,
            speedLimitKmh = 70,
            lat = 41.0445,
            lon = 29.0268,
        ),
        RadarPoint(
            id = "rad_2",
            title = "O-1 Viyadük EDS Kontrol",
            type = RadarType.FIXED_CAMERA,
            speedLimitKmh = 90,
            lat = 41.0642,
            lon = 28.9965,
        ),
        RadarPoint(
            id = "rad_3",
            title = "O-4 Ortalama Hız Koridoru (Bolu)",
            type = RadarType.AVERAGE_CORRIDOR,
            speedLimitKmh = 110,
            lat = 40.7610,
            lon = 31.3940,
        ),
        RadarPoint(
            id = "rad_4",
            title = "Bağdat Caddesi Kırmızı Işık EDS",
            type = RadarType.RED_LIGHT,
            speedLimitKmh = 50,
            lat = 40.9675,
            lon = 29.0645,
        ),
        RadarPoint(
            id = "rad_5",
            title = "Ankara Eskişehir Yolu Sabit EDS",
            type = RadarType.FIXED_CAMERA,
            speedLimitKmh = 90,
            lat = 39.9082,
            lon = 32.7320,
        ),
        RadarPoint(
            id = "rad_6",
            title = "İzmir Çevreyolu Hız Koridoru",
            type = RadarType.AVERAGE_CORRIDOR,
            speedLimitKmh = 110,
            lat = 38.4580,
            lon = 27.1850,
        ),
        RadarPoint(
            id = "rad_7",
            title = "O-7 Kuzey Marmara Hız Koridoru",
            type = RadarType.AVERAGE_CORRIDOR,
            speedLimitKmh = 130,
            lat = 41.1880,
            lon = 28.8820,
        ),
        RadarPoint(
            id = "rad_8",
            title = "Bursa Çevreyolu EDS",
            type = RadarType.FIXED_CAMERA,
            speedLimitKmh = 110,
            lat = 40.2360,
            lon = 29.0240,
        ),
        RadarPoint(
            id = "rad_9",
            title = "Antalya Bulvarı Kırmızı Işık EDS",
            type = RadarType.RED_LIGHT,
            speedLimitKmh = 50,
            lat = 36.9125,
            lon = 30.6920,
        ),
    )

    data class QuickPoiCategory(
        val id: String,
        val label: String,
        val query: String,
        val category: String,
    )

    val quickPoiCategories = listOf(
        QuickPoiCategory("fuel", "Yakıt", "akaryakıt benzin istasyonu", "fuel"),
        QuickPoiCategory("parking", "Otopark", "otopark", "parking"),
        QuickPoiCategory("hospital", "Hastane", "hastane", "hospital"),
        QuickPoiCategory("pharmacy", "Eczane", "eczane", "pharmacy"),
        QuickPoiCategory("charging", "EV Şarj", "elektrikli araç şarj istasyonu", "charging"),
        QuickPoiCategory("food", "Restoran", "restoran", "food"),
    )

    val destinations = listOf(
        NavigationDestination(
            id = "taksim",
            name = "Taksim",
            subtitle = "Beyoğlu, İstanbul",
            geoQuery = "Taksim Meydanı, İstanbul",
            lat = 41.0369,
            lon = 28.9851,
            totalDistanceKm = 0f,
            etaMinutes = 0,
            nextManeuver = "Ana yoldan devam et",
            maneuverDistanceM = 0,
            nextStreet = "Taksim",
            isRightTurn = true,
        ),
        NavigationDestination(
            id = "kadikoy",
            name = "Kadıköy",
            subtitle = "Moda Sahil, İstanbul",
            geoQuery = "Kadıköy, İstanbul",
            lat = 40.9904,
            lon = 29.0291,
            totalDistanceKm = 0f,
            etaMinutes = 0,
            nextManeuver = "Ana yoldan devam et",
            maneuverDistanceM = 0,
            nextStreet = "Kadıköy",
            isRightTurn = true,
        ),
        NavigationDestination(
            id = "ankara",
            name = "Ankara",
            subtitle = "Kızılay, Çankaya",
            geoQuery = "Kızılay, Ankara",
            lat = 39.9208,
            lon = 32.8541,
            totalDistanceKm = 0f,
            etaMinutes = 0,
            nextManeuver = "Ana yoldan devam et",
            maneuverDistanceM = 0,
            nextStreet = "Ankara",
            isRightTurn = true,
        ),
        NavigationDestination(
            id = "izmir",
            name = "İzmir",
            subtitle = "Konak Meydanı, İzmir",
            geoQuery = "Konak, İzmir",
            lat = 38.4192,
            lon = 27.1287,
            totalDistanceKm = 0f,
            etaMinutes = 0,
            nextManeuver = "Ana yoldan devam et",
            maneuverDistanceM = 0,
            nextStreet = "İzmir",
            isRightTurn = false,
        ),
        NavigationDestination(
            id = "airport",
            name = "IST Havalimanı",
            subtitle = "Arnavutköy, İstanbul",
            geoQuery = "İstanbul Havalimanı",
            lat = 41.2753,
            lon = 28.7519,
            totalDistanceKm = 0f,
            etaMinutes = 0,
            nextManeuver = "Ana yoldan devam et",
            maneuverDistanceM = 0,
            nextStreet = "IST Havalimanı",
            isRightTurn = false,
        ),
        NavigationDestination(
            id = "antalya",
            name = "Antalya",
            subtitle = "Muratpaşa, Antalya",
            geoQuery = "Antalya Merkez",
            lat = 36.8969,
            lon = 30.7133,
            totalDistanceKm = 0f,
            etaMinutes = 0,
            nextManeuver = "Ana yoldan devam et",
            maneuverDistanceM = 0,
            nextStreet = "Antalya",
            isRightTurn = true,
        ),
    )

    val quickVoiceCommands = listOf(
        "En yakın yakıt",
        "En yakın otopark",
        "En yakın hastane",
        "En yakın eczane",
        "Sonraki dönüş",
        "Neredeyim",
        "Radar durumu",
        "Hız sınırı kaç",
        "Radar bildir",
        "Türkiye haritası",
        "Rotayı durdur",
    )
}
