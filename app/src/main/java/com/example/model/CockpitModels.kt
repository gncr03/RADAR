package com.example.model

enum class CockpitTab(val label: String) {
    COCKPIT("Sürüş 3D"),
    NAVIGATION("Harita"),
    RADAR("Radar"),
    SETTINGS("Ayarlar"),
}

enum class GpsStatus(val badgeLabel: String) {
    PERMISSION_NEEDED("İZİN GEREKLİ"),
    PROVIDER_OFF("GPS KAPALI"),
    SEARCHING("GPS ARANIYOR"),
    ACTIVE("GPS AKTİF"),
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
    FIXED_CAMERA("Sabit Hız Radarı (EDS)", "EDS"),
    AVERAGE_CORRIDOR("Ortalama Hız Koridoru", "Koridor"),
    MOBILE_RADAR("Mobil Radar", "Mobil"),
    RED_LIGHT("Kırmızı Işık EDS", "Işık EDS"),
    TRAFFIC_CHECK("Trafik / Polis Kontrolü", "Kontrol"),
    SAFETY_ZONE("Okul / Yaya Güvenlik Bölgesi", "Güvenlik"),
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
    val maneuverType: String = "",
    val maneuverModifier: String = "",
)

data class GeocodedPlace(
    val id: String,
    val name: String,
    val subtitle: String,
    val lat: Double,
    val lon: Double,
    val distanceKm: Double,
    val fromOnlineSearch: Boolean = true,
    val category: String = "place",
)

data class CurrentAddressInfo(
    val title: String = "Konum belirleniyor…",
    val subtitle: String = "GPS sinyali bekleniyor",
    val road: String = "",
    val district: String = "",
    val city: String = "",
    val isOnline: Boolean = false,
)

data class RadarPoint(
    val id: String,
    val title: String,
    val type: RadarType,
    val speedLimitKmh: Int,
    val lat: Double,
    val lon: Double,
    val userReported: Boolean = false,
    val source: String = "base", // "live_osm", "user", "base"
    val penaltyHint: String = "",
    val directionDegrees: Float? = null,
    val reportedAtMs: Long = 0L,
)

data class RadarSyncState(
    val isSyncing: Boolean = false,
    val liveCount: Int = 0,
    val totalCount: Int = 0,
    val lastSyncedAtMs: Long = 0L,
    val isFromCache: Boolean = false,
    val lastError: String? = null,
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
        val isApkDirectAsset: Boolean = true,
        val sizeBytes: Long = 0L,
        val sha256: String? = null,
    ) : UpdateUiState
    data class Downloading(
        val tagName: String,
        val progressPercent: Int,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = 0L,
    ) : UpdateUiState
    data class ReadyToInstall(
        val tagName: String,
        val notes: String,
        val apkPath: String,
        val sizeBytes: Long = 0L,
        val verified: Boolean = false,
    ) : UpdateUiState
    data class NeedsInstallPermission(
        val tagName: String,
        val apkPath: String,
    ) : UpdateUiState
    data class UpToDate(val versionLabel: String) : UpdateUiState
    data class Error(val message: String) : UpdateUiState
}

data class OfflineMapPack(
    val id: String,
    val title: String,
    val subtitle: String,
    val north: Double,
    val south: Double,
    val east: Double,
    val west: Double,
    val minZoom: Int,
    val maxZoom: Int,
    val isRecommended: Boolean = false,
)

data class OfflineMapStorageInfo(
    val sizeBytes: Long = 0L,
    val tileCount: Long = 0L,
    val isTurkeyOverviewReady: Boolean = false,
)

sealed interface OfflineMapDownloadState {
    data object Idle : OfflineMapDownloadState
    data class Downloading(
        val packId: String,
        val packTitle: String,
        val completedTiles: Int,
        val totalTiles: Int,
        val skippedTiles: Int,
        val downloadedBytes: Long,
    ) : OfflineMapDownloadState {
        val progressPercent: Int
            get() = if (totalTiles <= 0) 0 else ((completedTiles * 100) / totalTiles).coerceIn(0, 100)
    }
    data class Completed(
        val packId: String,
        val packTitle: String,
        val totalTiles: Int,
        val downloadedTiles: Int,
        val skippedTiles: Int,
        val failedTiles: Int,
        val downloadedBytes: Long,
    ) : OfflineMapDownloadState
    data class Error(
        val packId: String,
        val message: String,
    ) : OfflineMapDownloadState
}

data class CockpitSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val speedUnit: SpeedUnit = SpeedUnit.KMH,
    val voiceAlertsEnabled: Boolean = true,
    val soundAlertsEnabled: Boolean = true,
    val hapticAlertsEnabled: Boolean = true,
    val radarAlertDistanceM: Int = 800,
    val speedToleranceKmh: Int = 5,
    val cameraMode: CameraMode = CameraMode.PERSPECTIVE_3D,
    val githubRepo: String = "",
    val autoCheckUpdates: Boolean = true,
    val autoDownloadUpdates: Boolean = true,
    val receiveSharedLocations: Boolean = true,
    val autoRouteSharedLocations: Boolean = true,
    val offlineMapMode: Boolean = false,
)

data class UpcomingRadarUi(
    val radar: RadarPoint,
    val distanceMeters: Int,
)

data class CockpitUiState(
    val selectedTab: CockpitTab = CockpitTab.COCKPIT,
    val gpsStatus: GpsStatus = GpsStatus.SEARCHING,
    val gpsStatusText: String = "GPS aranıyor…",
    val hasLocationFix: Boolean = false,
    val gpsAccuracyMeters: Float? = null,
    val altitudeMeters: Double? = null,
    val currentLat: Double = 39.9208,
    val currentLon: Double = 32.8541,
    val gpsCoordinates: String = "Konum bekleniyor",
    val currentAddress: CurrentAddressInfo = CurrentAddressInfo(),
    val isResolvingAddress: Boolean = false,
    val currentSpeedKmh: Float = 0f,
    val speedLimitKmh: Int = 50,
    val nextSpeedLimitKmh: Int? = null,
    val nextSpeedLimitDistanceM: Int? = null,
    val nextSpeedLimitRoadName: String? = null,
    val roadProgressMeters: Float = 0f,
    val headingDegrees: Float = 0f,
    val currentRoadName: String = "",
    val currentManeuverText: String = "Rotaya devam et",
    val currentManeuverType: String = "",
    val currentManeuverModifier: String = "",
    val nextLaneHint: Int = 0, // -1 left, 0 straight, 1 right
    val isRightTurnNext: Boolean = true,
    val alertLevel: AlertLevel = AlertLevel.NORMAL,
    val nearestRadar: UpcomingRadarUi? = null,
    val upcomingRadars: List<UpcomingRadarUi> = emptyList(),
    val alertBannerMessage: String? = null,
    val isBigRadarOverlayVisible: Boolean = false,
    val activeRadarAlertTitle: String? = null,
    val activeRadarLimitKmh: Int? = null,
    val activeRadarPenaltyHint: String? = null,
    val isUrgentRadarAlert: Boolean = false,
    val radarSyncState: RadarSyncState = RadarSyncState(),
    val isNavigating: Boolean = false,
    val activeDestination: NavigationDestination? = null,
    val routePolyline: List<LatLon> = emptyList(),
    val routeSteps: List<RouteStep> = emptyList(),
    val routeVersion: Int = 0,
    val radarVersion: Int = 0,
    val remainingDistanceKm: Float = 0f,
    val etaMinutes: Int = 0,
    val maneuverDistanceM: Int = 0,
    val routeAlternatives: List<RouteAlternative> = emptyList(),
    val selectedRouteId: String = "fast",
    val searchQuery: String = "",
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
    val offlineMapDownloadState: OfflineMapDownloadState = OfflineMapDownloadState.Idle,
    val offlineMapStorage: OfflineMapStorageInfo = OfflineMapStorageInfo(),
    val isDeviceOffline: Boolean = false,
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
