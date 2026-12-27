package com.example.model

enum class CockpitTab(val label: String) {
    COCKPIT("Sürüş 3D"),
    NAVIGATION("Harita"),
    RADAR("Radar"),
    SETTINGS("Ayarlar"),
}

enum class DrivingMode {
    SIMULATION,
    LIVE_GPS,
}

enum class CameraMode {
    PERSPECTIVE_3D,
    TOP_DOWN_2D,
}

enum class SpeedUnit(val label: String, val factorFromKmh: Float) {
    KMH("km/s", 1f),
    MPH("mph", 0.621371f),
}

enum class ThemeMode(val label: String) {
    DARK("Koyu"),
    LIGHT("Açık"),
    SYSTEM("Sistem"),
}

enum class RadarType(val label: String, val shortLabel: String) {
    FIXED_CAMERA("Sabit Hız Radarı", "Sabit"),
    AVERAGE_CORRIDOR("Ortalama Hız Koridoru", "Koridor"),
    MOBILE_RADAR("Mobil Radar", "Mobil"),
    RED_LIGHT("Kırmızı Işık Kamerası", "Işık"),
}

data class LatLon(
    val lat: Double,
    val lon: Double,
)

data class RouteStep(
    val roadName: String,
    val maneuverText: String,
    val distanceMeters: Float,
    val startOffsetMeters: Float,
    val endOffsetMeters: Float,
    val speedLimitKmh: Int,
    val isRightTurn: Boolean,
    val laneHint: Int, // -1 left, 0 straight, 1 right
    val location: LatLon,
)

data class GeocodedPlace(
    val id: String,
    val name: String,
    val subtitle: String,
    val lat: Double,
    val lon: Double,
    val distanceKm: Double,
    val fromOnlineSearch: Boolean = true,
)

data class RadarPoint(
    val id: String,
    val title: String,
    val type: RadarType,
    val speedLimitKmh: Int,
    val roadPositionMeters: Float,
    val laneOffset: Float = 0.85f,
    val lat: Double = 41.015,
    val lon: Double = 28.995,
    val userReported: Boolean = false,
)

data class SpeedZone(
    val startMeters: Float,
    val endMeters: Float,
    val limitKmh: Int,
    val roadName: String,
)

data class RouteAlternative(
    val id: String,
    val label: String,
    val durationMin: Int,
    val distanceKm: Float,
    val radarCount: Int,
    val trafficNote: String,
)

data class NavigationDestination(
    val id: String,
    val name: String,
    val subtitle: String,
    val geoQuery: String,
    val lat: Double,
    val lon: Double,
    val totalDistanceKm: Float,
    val etaMinutes: Int,
    val nextManeuver: String,
    val maneuverDistanceM: Int,
    val nextStreet: String,
    val isRightTurn: Boolean = true,
    val isLiveRoute: Boolean = false,
)

enum class AlertLevel {
    NORMAL,
    APPROACHING_RADAR,
    OVERSPEED,
}

sealed interface VoiceUiState {
    data object Idle : VoiceUiState
    data object Listening : VoiceUiState
    data class Processing(val transcript: String) : VoiceUiState
    data class Result(val transcript: String, val response: String, val success: Boolean = true) : VoiceUiState
    data class Error(val message: String) : VoiceUiState
}

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class Available(
        val tagName: String,
        val notes: String,
        val downloadUrl: String,
    ) : UpdateUiState
    data class UpToDate(val versionLabel: String) : UpdateUiState
    data class Error(val message: String) : UpdateUiState
}

data class CockpitSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val speedUnit: SpeedUnit = SpeedUnit.KMH,
    val voiceAlertsEnabled: Boolean = true,
    val soundAlertsEnabled: Boolean = true,
    val hapticAlertsEnabled: Boolean = true,
    val radarAlertDistanceM: Int = 600,
    val speedToleranceKmh: Int = 5,
    val cameraMode: CameraMode = CameraMode.PERSPECTIVE_3D,
    val githubRepo: String = "",
    val autoCheckUpdates: Boolean = true,
)

data class UpcomingRadarUi(
    val radar: RadarPoint,
    val distanceMeters: Int,
)

data class CockpitUiState(
    val selectedTab: CockpitTab = CockpitTab.COCKPIT,
    val drivingMode: DrivingMode = DrivingMode.SIMULATION,
    val gpsActive: Boolean = false,
    val gpsStatusText: String = "Hazır",
    val currentLat: Double = 41.0082,
    val currentLon: Double = 28.9784,
    val gpsCoordinates: String = "41.0082° K, 28.9784° D",
    val currentSpeedKmh: Float = 66f,
    val targetSimSpeedKmh: Float = 66f,
    val speedLimitKmh: Int = 70,
    val nextSpeedLimitKmh: Int? = 50,
    val nextSpeedLimitDistanceM: Int? = 320,
    val nextSpeedLimitRoadName: String? = "Bağdat Caddesi",
    val roadProgressMeters: Float = 0f,
    val headingDegrees: Float = 90f,
    val roadCurve: Float = 0f,
    val currentRoadName: String = "Boğaziçi Bulvarı",
    val currentManeuverText: String = "Düz devam et",
    val nextLaneHint: Int = 0, // -1 left, 0 straight, 1 right
    val isRightTurnNext: Boolean = true,
    val alertLevel: AlertLevel = AlertLevel.NORMAL,
    val nearestRadar: UpcomingRadarUi? = null,
    val upcomingRadars: List<UpcomingRadarUi> = emptyList(),
    val averageCorridorSpeedKmh: Float? = null,
    val corridorProgress: Float = 0f,
    val overspeedDurationSec: Float = 0f,
    val alertBannerMessage: String? = null,
    val activeDestination: NavigationDestination? = null,
    val routePolyline: List<LatLon> = emptyList(),
    val routeSteps: List<RouteStep> = emptyList(),
    val routeVersion: Int = 0,
    val radarVersion: Int = 0,
    val remainingDistanceKm: Float = 8.4f,
    val etaMinutes: Int = 16,
    val maneuverDistanceM: Int = 380,
    val routeAlternatives: List<RouteAlternative> = emptyList(),
    val selectedRouteId: String = "fast",
    val searchResults: List<GeocodedPlace> = emptyList(),
    val isSearchingAddress: Boolean = false,
    val isCalculatingRoute: Boolean = false,
    val searchStatusMessage: String? = null,
    val mapActionVersion: Int = 0,
    val mapFocusTurkeyVersion: Int = 0,
    val mapRecenterVehicleVersion: Int = 0,
    val voiceOverlayVisible: Boolean = false,
    val voiceState: VoiceUiState = VoiceUiState.Idle,
    val voiceRmsDb: Float = 0f,
    val lastToastMessage: String? = null,
    val updateState: UpdateUiState = UpdateUiState.Idle,
    val settings: CockpitSettings = CockpitSettings(),
) {
    val displaySpeed: Int
        get() = (currentSpeedKmh * settings.speedUnit.factorFromKmh).toInt().coerceAtLeast(0)

    val displaySpeedLimit: Int
        get() = (speedLimitKmh * settings.speedUnit.factorFromKmh).toInt().coerceAtLeast(10)

    val displayNextSpeedLimit: Int?
        get() = nextSpeedLimitKmh?.let { (it * settings.speedUnit.factorFromKmh).toInt().coerceAtLeast(10) }

    val isOverspeed: Boolean
        get() = currentSpeedKmh > (speedLimitKmh + settings.speedToleranceKmh)

    val isUpcomingLimitLower: Boolean
        get() = nextSpeedLimitKmh != null && nextSpeedLimitKmh < speedLimitKmh
}
