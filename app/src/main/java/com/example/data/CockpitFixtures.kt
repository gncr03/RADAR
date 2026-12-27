package com.example.data

import com.example.model.NavigationDestination
import com.example.model.RadarPoint
import com.example.model.RadarType
import com.example.model.RouteAlternative
import com.example.model.SpeedZone

object CockpitFixtures {

    const val LOOP_DISTANCE_METERS = 5200f

    // Turkey map bounding center
    const val TURKEY_CENTER_LAT = 39.05
    const val TURKEY_CENTER_LON = 35.15

    val speedZones = listOf(
        SpeedZone(0f, 1400f, 70, "Boğaziçi Bulvarı"),
        SpeedZone(1400f, 2900f, 90, "O-1 Çevreyolu"),
        SpeedZone(2900f, 4100f, 110, "Avrasya Bağlantı Yolu"),
        SpeedZone(4100f, 5200f, 50, "Sahil Şeridi · Şehir İçi"),
    )

    // Realistic radar markers across major Turkey corridors
    val initialRadars = listOf(
        RadarPoint(
            id = "rad_1",
            title = "15 Temmuz Köprüsü Girişi EDS",
            type = RadarType.FIXED_CAMERA,
            speedLimitKmh = 70,
            roadPositionMeters = 520f,
            laneOffset = 0.92f,
            lat = 41.0445,
            lon = 29.0268,
        ),
        RadarPoint(
            id = "rad_2",
            title = "O-1 Viyadük Mobil Kontrol",
            type = RadarType.MOBILE_RADAR,
            speedLimitKmh = 90,
            roadPositionMeters = 1780f,
            laneOffset = -0.95f,
            lat = 41.0642,
            lon = 28.9965,
        ),
        RadarPoint(
            id = "rad_3",
            title = "O-4 Ortalama Hız Koridoru (Bolu)",
            type = RadarType.AVERAGE_CORRIDOR,
            speedLimitKmh = 110,
            roadPositionMeters = 3150f,
            laneOffset = 0.90f,
            lat = 40.7610,
            lon = 31.3940,
        ),
        RadarPoint(
            id = "rad_4",
            title = "Bağdat Caddesi Kırmızı Işık EDS",
            type = RadarType.RED_LIGHT,
            speedLimitKmh = 50,
            roadPositionMeters = 4450f,
            laneOffset = 0.96f,
            lat = 40.9675,
            lon = 29.0645,
        ),
        RadarPoint(
            id = "rad_5",
            title = "Ankara Eskişehir Yolu Sabit EDS",
            type = RadarType.FIXED_CAMERA,
            speedLimitKmh = 90,
            roadPositionMeters = 2250f,
            laneOffset = 0.88f,
            lat = 39.9082,
            lon = 32.7320,
        ),
        RadarPoint(
            id = "rad_6",
            title = "İzmir Çevreyolu Hız Koridoru",
            type = RadarType.AVERAGE_CORRIDOR,
            speedLimitKmh = 110,
            roadPositionMeters = 3720f,
            laneOffset = -0.88f,
            lat = 38.4580,
            lon = 27.1850,
        ),
    )

    val destinations = listOf(
        NavigationDestination(
            id = "home",
            name = "Ev (Kadıköy)",
            subtitle = "Moda Sahil Yolu, İstanbul",
            geoQuery = "Moda Sahil, Kadıköy, İstanbul",
            lat = 40.9803,
            lon = 29.0252,
            totalDistanceKm = 8.4f,
            etaMinutes = 16,
            nextManeuver = "Sağa dön",
            maneuverDistanceM = 380,
            nextStreet = "Bağdat Caddesi",
            isRightTurn = true,
        ),
        NavigationDestination(
            id = "work",
            name = "İş (Levent)",
            subtitle = "Levent Finans Merkezi, İstanbul",
            geoQuery = "Levent, Beşiktaş, İstanbul",
            lat = 41.0819,
            lon = 29.0124,
            totalDistanceKm = 11.2f,
            etaMinutes = 19,
            nextManeuver = "Soldan devam et",
            maneuverDistanceM = 620,
            nextStreet = "Büyükdere Caddesi",
            isRightTurn = false,
        ),
        NavigationDestination(
            id = "ankara",
            name = "Ankara",
            subtitle = "Kızılay Meydanı, Çankaya",
            geoQuery = "Kızılay, Ankara",
            lat = 39.9208,
            lon = 32.8541,
            totalDistanceKm = 448f,
            etaMinutes = 290,
            nextManeuver = "O-4 otoyoluna bağlan",
            maneuverDistanceM = 900,
            nextStreet = "Anadolu Otoyolu",
            isRightTurn = true,
        ),
        NavigationDestination(
            id = "izmir",
            name = "İzmir",
            subtitle = "Konak Meydanı, İzmir",
            geoQuery = "Konak, İzmir",
            lat = 38.4192,
            lon = 27.1287,
            totalDistanceKm = 479f,
            etaMinutes = 310,
            nextManeuver = "O-5 yönüne devam et",
            maneuverDistanceM = 750,
            nextStreet = "İstanbul-İzmir Otoyolu",
            isRightTurn = false,
        ),
        NavigationDestination(
            id = "airport",
            name = "Havalimanı",
            subtitle = "İstanbul Havalimanı (IST)",
            geoQuery = "İstanbul Havalimanı",
            lat = 41.2753,
            lon = 28.7519,
            totalDistanceKm = 38.6f,
            etaMinutes = 34,
            nextManeuver = "Kuzey Marmara'ya bağlan",
            maneuverDistanceM = 850,
            nextStreet = "O-7 Otoyolu",
            isRightTurn = false,
        ),
        NavigationDestination(
            id = "antalya",
            name = "Antalya",
            subtitle = "Muratpaşa Sahil, Antalya",
            geoQuery = "Antalya Merkez",
            lat = 36.8969,
            lon = 30.7133,
            totalDistanceKm = 696f,
            etaMinutes = 460,
            nextManeuver = "D650 güney yönü",
            maneuverDistanceM = 640,
            nextStreet = "Antalya Bulvarı",
            isRightTurn = true,
        ),
    )

    val routes = listOf(
        RouteAlternative(
            id = "fast",
            label = "En Hızlı",
            durationMin = 16,
            distanceKm = 8.4f,
            radarCount = 4,
            trafficNote = "Akıcı trafik",
        ),
        RouteAlternative(
            id = "low_radar",
            label = "Az Radar",
            durationMin = 19,
            distanceKm = 9.7f,
            radarCount = 1,
            trafficNote = "Alternatif bulvar",
        ),
        RouteAlternative(
            id = "eco",
            label = "Ekonomik",
            durationMin = 21,
            distanceKm = 7.9f,
            radarCount = 2,
            trafficNote = "%14 yakıt tasarrufu",
        ),
    )

    val quickVoiceCommands = listOf(
        "Taksim'e git",
        "Ankara'ya rota",
        "En yakın hastane",
        "En yakın yakıt",
        "Türkiye haritası",
        "Radar durumu",
        "Hız sınırı kaç",
        "Radar bildir",
        "Açık mod",
        "3D görünüm",
    )
}
