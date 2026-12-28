package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.CockpitFixtures
import com.example.data.CockpitPreferences
import com.example.model.AlertLevel
import com.example.model.CameraMode
import com.example.model.CockpitSettings
import com.example.model.CockpitTab
import com.example.model.CockpitUiState
import com.example.model.GeocodedPlace
import com.example.model.GpsStatus
import com.example.model.LatLon
import com.example.model.NavigationDestination
import com.example.model.OfflineMapDownloadState
import com.example.model.OfflineMapPack
import com.example.model.RadarPoint
import com.example.model.RadarSyncState
import com.example.model.RadarType
import com.example.model.RouteAlternative
import com.example.model.RouteStep
import com.example.model.SpeedUnit
import com.example.model.ThemeMode
import com.example.model.UpcomingRadarUi
import com.example.model.UpdateUiState
import com.example.model.VoiceUiState
import com.example.service.AppUpdateChecker
import com.example.service.GpsReading
import com.example.service.LiveRadarSyncService
import com.example.service.LocationLinkParser
import com.example.service.OfflineTurkeyMapManager
import com.example.service.ReleaseInfo
import com.example.service.SpeedLocationManager
import com.example.service.TurkeyGeoService
import com.example.service.UpdateCheckJobService
import com.example.service.VoiceAndAlertManager
import com.example.model.SharedLocation
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

class CockpitViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = CockpitPreferences(application)
    private val userRadars = mutableListOf<RadarPoint>()
    private val liveRadars = mutableListOf<RadarPoint>()
    private val radars = mutableListOf<RadarPoint>().apply {
        addAll(LiveRadarSyncService.mergeAndDeduplicate(emptyList(), emptyList(), CockpitFixtures.initialRadars))
    }

    private val _uiState = MutableStateFlow(
        CockpitUiState(
            radarVersion = 1,
            routeVersion = 0,
        )
    )
    val uiState: StateFlow<CockpitUiState> = _uiState.asStateFlow()

    private val _pendingExternalShare = MutableStateFlow<String?>(null)
    val pendingExternalShare: StateFlow<String?> = _pendingExternalShare.asStateFlow()

    private val _incomingCloudLocation = MutableStateFlow<SharedLocation?>(null)
    val incomingCloudLocation: StateFlow<SharedLocation?> = _incomingCloudLocation.asStateFlow()

    val voiceManager = VoiceAndAlertManager(
        context = application,
        onRmsChanged = { db ->
            _uiState.update { it.copy(voiceRmsDb = db.coerceIn(-2f, 12f)) }
        },
        onPartialResult = { partial ->
            _uiState.update { it.copy(voiceState = VoiceUiState.Processing(partial)) }
        },
        onFinalResult = { transcript ->
            processVoiceCommand(transcript)
        },
        onSpeechError = { err ->
            _uiState.update { it.copy(voiceState = VoiceUiState.Error(err)) }
        },
    )

    val locationManager = SpeedLocationManager(
        context = application,
        onLocationUpdate = { reading -> handleGpsReading(reading) },
        onStatusChange = { status, statusText ->
            _uiState.update { it.copy(gpsStatus = status, gpsStatusText = statusText) }
        },
        onLiveHeading = { heading ->
            val prev = _uiState.value
            val delta = kotlin.math.abs(SpeedLocationManager.shortestAngleDelta(prev.headingDegrees, heading))
            if (delta >= 1.2f) {
                _uiState.update { it.copy(headingDegrees = heading) }
            }
        },
    )

    private var lastOverspeedVoiceMs = 0L
    private var lastNextLimitAnnouncedKey: String? = null
    private val announcedRadarIds = mutableSetOf<String>()
    private val announcedRadarUrgentIds = mutableSetOf<String>()
    private val announcedManeuverKeys = mutableSetOf<String>()
    private var dismissedBigAlertKey: String? = null
    private var userReportCounter = 1
    private var toastTimestampMs = 0L
    private var routeTotalMeters = 0f
    private var lastReverseGeoLat = Double.NaN
    private var lastReverseGeoLon = Double.NaN
    private var lastReverseGeoMs = 0L
    private var lastSnapQueryLat = Double.NaN
    private var lastSnapQueryLon = Double.NaN
    private var lastSnapQueryMs = 0L
    private var lastSnapDeltaLat = 0.0
    private var lastSnapDeltaLon = 0.0
    private var lastSnappedLat = Double.NaN
    private var lastSnappedLon = Double.NaN
    private var lastSnapRoadBearing: Float? = null
    private var lastSnapValidMs = 0L
    private var lastRerouteMs = 0L
    private var didAutoCenterFirstFix = false
    private var didAutoCheckUpdates = false
    private var lastUpdateCheckMs = 0L

    private var autocompleteJob: Job? = null
    private var reverseGeoJob: Job? = null
    private var roadSnapJob: Job? = null
    private var routeJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var offlineMapJob: Job? = null
    private var radarSyncJob: Job? = null
    private var latestReleaseInfo: ReleaseInfo? = null
    private var lastRadarSyncLat = Double.NaN
    private var lastRadarSyncLon = Double.NaN
    private var lastRadarSyncWallMs = 0L
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    init {
        viewModelScope.launch {
            prefs.settingsFlow.collect { saved ->
                _uiState.update { it.copy(settings = saved) }
                val effectiveRepo = AppUpdateChecker.resolveEffectiveRepo(saved.githubRepo)
                if (saved.autoCheckUpdates && effectiveRepo.isNotBlank()) {
                    UpdateCheckJobService.schedule(getApplication())
                    if (!didAutoCheckUpdates) {
                        didAutoCheckUpdates = true
                        checkForUpdates(effectiveRepo, silentIfUpToDate = true)
                    }
                } else {
                    UpdateCheckJobService.cancel(getApplication())
                }
            }
        }

        // Start real GPS tracking immediately if permission is already granted
        refreshLocationTracking()

        // Configure persistent offline map storage & load initial storage/connectivity status
        OfflineTurkeyMapManager.configurePersistentStorage(application)
        refreshOfflineMapStatus()
        registerConnectivityMonitor(application)

        // Load persisted live EDS cache + user-reported mobile radars immediately for offline safety
        val cachedLive = LiveRadarSyncService.loadLiveCache(application)
        val cachedUser = LiveRadarSyncService.loadUserRadars(application)
        if (cachedLive != null) {
            liveRadars.clear()
            liveRadars.addAll(cachedLive.points)
            lastRadarSyncLat = cachedLive.centerLat
            lastRadarSyncLon = cachedLive.centerLon
            lastRadarSyncWallMs = cachedLive.syncedAtMs
        }
        if (cachedUser.isNotEmpty()) {
            userRadars.clear()
            userRadars.addAll(cachedUser)
        }
        rebuildMergedRadars(
            isFromCache = cachedLive != null && cachedLive.points.isNotEmpty(),
            syncedAtMs = cachedLive?.syncedAtMs ?: 0L,
        )

        // Continuous online EDS & radar updater: keeps data fresh every 3 minutes whenever online
        viewModelScope.launch {
            delay(1_200L)
            syncLiveRadarsNow(force = false)
            while (true) {
                delay(180_000L)
                val st = _uiState.value
                if (!st.isDeviceOffline && !st.settings.offlineMapMode) {
                    syncLiveRadarsNow(force = true)
                }
            }
        }

        // Initialize radar distances around default/initial coordinate
        recomputeNearbyRadars(
            lat = _uiState.value.currentLat,
            lon = _uiState.value.currentLon,
            speedKmh = 0f,
            speedLimitKmh = _uiState.value.speedLimitKmh,
        )

        // Lightweight timer only for clearing expired toast banners
        viewModelScope.launch {
            while (true) {
                delay(500L)
                val state = _uiState.value
                if (state.lastToastMessage != null &&
                    SystemClock.elapsedRealtime() - toastTimestampMs >= 3500L
                ) {
                    _uiState.update { it.copy(lastToastMessage = null) }
                }
            }
        }
    }

    fun refreshLocationTracking() {
        val started = locationManager.startUpdates()
        if (!started && !locationManager.hasLocationPermission()) {
            _uiState.update {
                it.copy(
                    gpsStatus = GpsStatus.PERMISSION_NEEDED,
                    gpsStatusText = "Konum izni gerekli",
                )
            }
        }
    }

    private fun handleGpsReading(reading: GpsReading) {
        val nowMs = SystemClock.elapsedRealtime()
        val prev = _uiState.value

        val newHeading = if (reading.hasBearing) reading.bearing else prev.headingDegrees
        val coordsText = SpeedLocationManager.formatCoords(reading.latitude, reading.longitude)

        // Real route guidance projection when actively navigating
        var currentRoadName = if (prev.currentAddress.road.isNotBlank()) prev.currentAddress.road else prev.currentRoadName
        var currentLimit = prev.speedLimitKmh
        var nextLimit = prev.nextSpeedLimitKmh
        var nextLimitDistM = prev.nextSpeedLimitDistanceM
        var nextLimitRoad = prev.nextSpeedLimitRoadName
        var maneuverText = prev.currentManeuverText
        var maneuverType = prev.currentManeuverType
        var maneuverModifier = prev.currentManeuverModifier
        var maneuverDistM = prev.maneuverDistanceM
        var isRightTurn = prev.isRightTurnNext
        var laneHint = prev.nextLaneHint
        var remKm = prev.remainingDistanceKm
        var etaMin = prev.etaMinutes
        var progressM = prev.roadProgressMeters
        var shouldReroute = false
        var arrived = false

        var displayLat = reading.latitude
        var displayLon = reading.longitude
        var effectiveHeading = newHeading

        val activeDest = prev.activeDestination
        if (prev.isNavigating && activeDest != null && prev.routePolyline.size >= 2) {
            val proj = TurkeyGeoService.projectOntoPolyline(
                polyline = prev.routePolyline,
                lat = reading.latitude,
                lon = reading.longitude,
            )
            progressM = proj.progressMeters
            // Strong automotive map-matching: keep vehicle arrow locked onto the active route ribbon
            if (proj.distanceFromRouteMeters <= 50f && !proj.snappedLat.isNaN() && !proj.snappedLon.isNaN()) {
                displayLat = proj.snappedLat
                displayLon = proj.snappedLon
                if (reading.speedKmh >= 4f) {
                    effectiveHeading = proj.segmentBearing
                }
            }
            val safeTotal = routeTotalMeters.coerceAtLeast(100f)
            val distToDestM = TurkeyGeoService.haversineKm(
                reading.latitude,
                reading.longitude,
                activeDest.lat,
                activeDest.lon,
            ) * 1000.0

            if (distToDestM <= 45.0 && safeTotal > 120f) {
                arrived = true
            } else if (proj.distanceFromRouteMeters > 160f && nowMs - lastRerouteMs > 18_000L) {
                shouldReroute = true
            }

            val stepInfo = resolveStepAndNextLimit(prev.routeSteps, progressM)
            if (stepInfo != null) {
                currentRoadName = stepInfo.currentRoadName
                currentLimit = stepInfo.currentLimit
                maneuverText = stepInfo.maneuverText
                maneuverType = stepInfo.maneuverType
                maneuverModifier = stepInfo.maneuverModifier
                maneuverDistM = stepInfo.maneuverDistM
                isRightTurn = stepInfo.isRightTurn
                laneHint = stepInfo.laneHint
                nextLimit = stepInfo.nextLimit
                nextLimitDistM = stepInfo.nextLimitDistM
                nextLimitRoad = stepInfo.nextLimitRoadName

                // Multi-stage Turkish turn-by-turn voice instructions (sağa dön / sola dön / kavşak)
                if (prev.settings.voiceAlertsEnabled && !arrived) {
                    maybeSpeakTurnInstruction(stepInfo)
                }

                if (nextLimit != null && nextLimitDistM != null && nextLimitDistM in 60..500) {
                    val key = "${nextLimitRoad}_$nextLimit"
                    if (lastNextLimitAnnouncedKey != key) {
                        lastNextLimitAnnouncedKey = key
                        if (prev.settings.voiceAlertsEnabled) {
                            val spoken = if (nextLimit < currentLimit) {
                                "Dikkat, yaklaşık $nextLimitDistM metre sonra hız sınırı $nextLimit kilometreye düşüyor."
                            } else {
                                "Yaklaşık $nextLimitDistM metre sonra hız sınırı $nextLimit kilometre."
                            }
                            voiceManager.speak(spoken, flush = false)
                        }
                    }
                }
            }

            remKm = ((safeTotal - progressM) / 1000f).coerceAtLeast(0.05f)
            val effectiveKmh = if (reading.speedKmh >= 12f) reading.speedKmh else 42f
            etaMin = ((remKm / effectiveKmh) * 60f).toInt().coerceAtLeast(1)
        } else {
            // Free-cruising: apply latest cached OSRM road-snap offset synchronously to live GPS so the arrow stays on the road without jumping back
            if (lastSnapValidMs > 0L && nowMs - lastSnapValidMs <= 6_000L) {
                displayLat = reading.latitude + lastSnapDeltaLat
                displayLon = reading.longitude + lastSnapDeltaLon
                if (reading.speedKmh >= 6f && !reading.hasBearing) {
                    lastSnapRoadBearing?.let { effectiveHeading = it }
                }
            }
            maybeSnapToNearestRoad(reading.latitude, reading.longitude, reading.speedKmh, nowMs)
        }

        val recenterVer = if (!didAutoCenterFirstFix) {
            didAutoCenterFirstFix = true
            prev.mapRecenterVehicleVersion + 1
        } else {
            prev.mapRecenterVehicleVersion
        }

        _uiState.update {
            it.copy(
                hasLocationFix = true,
                gpsStatus = GpsStatus.ACTIVE,
                gpsAccuracyMeters = reading.accuracyMeters,
                altitudeMeters = reading.altitudeMeters,
                currentLat = displayLat,
                currentLon = displayLon,
                currentSpeedKmh = reading.speedKmh,
                headingDegrees = effectiveHeading,
                gpsCoordinates = coordsText,
                currentRoadName = currentRoadName,
                speedLimitKmh = currentLimit,
                nextSpeedLimitKmh = nextLimit,
                nextSpeedLimitDistanceM = nextLimitDistM,
                nextSpeedLimitRoadName = nextLimitRoad,
                currentManeuverText = maneuverText,
                currentManeuverType = maneuverType,
                currentManeuverModifier = maneuverModifier,
                maneuverDistanceM = maneuverDistM,
                isRightTurnNext = isRightTurn,
                nextLaneHint = laneHint,
                roadProgressMeters = progressM,
                remainingDistanceKm = remKm,
                etaMinutes = etaMin,
                mapRecenterVehicleVersion = recenterVer,
            )
        }

        // Update real Haversine radar distances and trigger real alerts
        recomputeNearbyRadars(
            lat = reading.latitude,
            lon = reading.longitude,
            speedKmh = reading.speedKmh,
            speedLimitKmh = currentLimit,
        )

        // Reverse geocode driver's real street/district/city when moved enough or periodically
        maybeReverseGeocode(reading.latitude, reading.longitude, nowMs)

        // Keep EDS / radar points continuously up-to-date while moving across Turkey online
        maybeAutoSyncRadarsForLocation(reading.latitude, reading.longitude)

        if (arrived && activeDest != null) {
            stopNavigation(announce = false)
            val msg = "Hedefe ulaştınız: ${activeDest.name}"
            showToast(msg)
            if (_uiState.value.settings.voiceAlertsEnabled) {
                voiceManager.speak(msg)
            }
        } else if (shouldReroute && activeDest != null) {
            lastRerouteMs = nowMs
            showToast("Rota dışına çıkıldı, yeniden hesaplanıyor…")
            fetchAndApplyRoute(activeDest, announce = false, zoomToRoute = false)
        }
    }

    private fun maybeSnapToNearestRoad(rawLat: Double, rawLon: Double, speedKmh: Float, nowMs: Long) {
        if (_uiState.value.settings.offlineMapMode || _uiState.value.isDeviceOffline) return
        val movedM = if (lastSnapQueryLat.isNaN() || lastSnapQueryLon.isNaN()) {
            Double.MAX_VALUE
        } else {
            TurkeyGeoService.haversineKm(lastSnapQueryLat, lastSnapQueryLon, rawLat, rawLon) * 1000.0
        }
        val elapsedMs = nowMs - lastSnapQueryMs
        val minIntervalMs = if (speedKmh >= 15f) 1100L else 2200L
        val minMovedM = if (speedKmh >= 15f) 8.0 else 6.0
        if (movedM < minMovedM && elapsedMs < minIntervalMs) return
        if (roadSnapJob?.isActive == true && elapsedMs < 4500L) return

        lastSnapQueryLat = rawLat
        lastSnapQueryLon = rawLon
        lastSnapQueryMs = nowMs

        roadSnapJob?.cancel()
        roadSnapJob = viewModelScope.launch {
            val snapped = TurkeyGeoService.snapToNearestRoad(rawLat, rawLon) ?: return@launch
            if (snapped.distanceMeters > 35f) {
                // Likely genuinely off-road (large parking lot / ferry) — clear snap offset
                lastSnapDeltaLat = 0.0
                lastSnapDeltaLon = 0.0
                lastSnapValidMs = 0L
                return@launch
            }
            // Clamp applied road-snap offset so stale HTTP responses can never pull the arrow significantly
            val rawDeltaLat = snapped.lat - rawLat
            val rawDeltaLon = snapped.lon - rawLon
            val maxOffsetM = 22.0
            val offsetScale = if (snapped.distanceMeters > maxOffsetM && snapped.distanceMeters > 0.1f) {
                maxOffsetM / snapped.distanceMeters.toDouble()
            } else {
                1.0
            }
            lastSnapDeltaLat = rawDeltaLat * offsetScale
            lastSnapDeltaLon = rawDeltaLon * offsetScale
            lastSnapValidMs = SystemClock.elapsedRealtime()

            // Derive smooth road-aligned bearing when moving along the snapped street
            if (!lastSnappedLat.isNaN() && !lastSnappedLon.isNaN()) {
                val segM = TurkeyGeoService.haversineKm(lastSnappedLat, lastSnappedLon, snapped.lat, snapped.lon) * 1000.0
                if (segM in 6.0..180.0 && speedKmh >= 6f) {
                    lastSnapRoadBearing = TurkeyGeoService.bearingDegrees(
                        LatLon(lastSnappedLat, lastSnappedLon),
                        LatLon(snapped.lat, snapped.lon),
                    )
                }
            }
            lastSnappedLat = snapped.lat
            lastSnappedLon = snapped.lon

            // NEVER overwrite live currentLat/currentLon from an async HTTP callback (prevents backward jumping / "git gel").
            // Live GPS readings apply lastSnapDeltaLat/Lon synchronously in handleGpsReading.
            _uiState.update { state ->
                if (state.isNavigating) {
                    state
                } else {
                    val updatedRoad = snapped.roadName.takeIf { it.isNotBlank() } ?: state.currentRoadName
                    val inferredLimit = if (snapped.roadName.isNotBlank()) {
                        TurkeyGeoService.inferLimitFromRoadName(snapped.roadName)
                    } else {
                        state.speedLimitKmh
                    }
                    val updatedLimit = if (state.speedLimitKmh <= 50 && inferredLimit > 50) {
                        inferredLimit
                    } else {
                        state.speedLimitKmh
                    }
                    state.copy(
                        currentRoadName = updatedRoad,
                        speedLimitKmh = updatedLimit,
                    )
                }
            }
        }
    }

    private fun maybeReverseGeocode(lat: Double, lon: Double, nowMs: Long) {
        if (_uiState.value.settings.offlineMapMode || _uiState.value.isDeviceOffline) return
        val movedKm = if (lastReverseGeoLat.isNaN() || lastReverseGeoLon.isNaN()) {
            Double.MAX_VALUE
        } else {
            TurkeyGeoService.haversineKm(lastReverseGeoLat, lastReverseGeoLon, lat, lon)
        }
        val elapsedMs = nowMs - lastReverseGeoMs
        if (movedKm < 0.06 && elapsedMs < 25_000L) return

        lastReverseGeoLat = lat
        lastReverseGeoLon = lon
        lastReverseGeoMs = nowMs

        reverseGeoJob?.cancel()
        reverseGeoJob = viewModelScope.launch {
            _uiState.update { it.copy(isResolvingAddress = true) }
            val info = TurkeyGeoService.reverseGeocode(lat, lon)
            val instantStreetLimit = TurkeyGeoService.inferLimitFromRoadName(
                info.road.ifBlank { info.title }
            )
            _uiState.update { state ->
                state.copy(
                    currentAddress = info,
                    isResolvingAddress = false,
                    currentRoadName = if (!state.isNavigating && info.road.isNotBlank()) info.road
                    else state.currentRoadName.ifBlank { info.title },
                    speedLimitKmh = if (!state.isNavigating) instantStreetLimit else state.speedLimitKmh,
                )
            }

            // Refine standby road speed limit from real OSM maxspeed/highway class
            if (!_uiState.value.isNavigating) {
                val (osmLimit, osmRoad) = TurkeyGeoService.fetchOsmRoadSpeedLimit(
                    lat = lat,
                    lon = lon,
                    fallbackRoadName = info.road.ifBlank { info.title },
                )
                _uiState.update { state ->
                    if (!state.isNavigating) {
                        state.copy(
                            speedLimitKmh = osmLimit,
                            currentRoadName = osmRoad.ifBlank { state.currentRoadName },
                        )
                    } else {
                        state
                    }
                }

                // Look ahead ~220m along heading when moving to preview upcoming road speed limit
                val curSpeed = _uiState.value.currentSpeedKmh
                val curHeading = _uiState.value.headingDegrees
                if (curSpeed >= 12f) {
                    val ahead = TurkeyGeoService.offsetCoordinate(lat, lon, curHeading, 220.0)
                    val (aheadLimit, aheadRoad) = TurkeyGeoService.fetchOsmRoadSpeedLimit(
                        lat = ahead.lat,
                        lon = ahead.lon,
                        fallbackRoadName = "",
                    )
                    if (aheadLimit != osmLimit) {
                        _uiState.update { state ->
                            if (!state.isNavigating) {
                                state.copy(
                                    nextSpeedLimitKmh = aheadLimit,
                                    nextSpeedLimitDistanceM = 220,
                                    nextSpeedLimitRoadName = aheadRoad.ifBlank { "Önümüzdeki Yol" },
                                )
                            } else {
                                state
                            }
                        }
                        val key = "ahead_${aheadRoad}_$aheadLimit"
                        if (lastNextLimitAnnouncedKey != key && _uiState.value.settings.voiceAlertsEnabled) {
                            lastNextLimitAnnouncedKey = key
                            val spoken = if (aheadLimit < osmLimit) {
                                "Dikkat, yaklaşık 220 metre sonra hız sınırı $aheadLimit kilometreye düşüyor."
                            } else {
                                "Yaklaşık 220 metre sonra hız sınırı $aheadLimit kilometre."
                            }
                            voiceManager.speak(spoken)
                        }
                    } else {
                        _uiState.update { state ->
                            if (!state.isNavigating) {
                                state.copy(
                                    nextSpeedLimitKmh = null,
                                    nextSpeedLimitDistanceM = null,
                                    nextSpeedLimitRoadName = null,
                                )
                            } else {
                                state
                            }
                        }
                    }
                }
            }
        }
    }

    private fun recomputeNearbyRadars(
        lat: Double,
        lon: Double,
        speedKmh: Float,
        speedLimitKmh: Int,
    ) {
        val state = _uiState.value
        val nowMs = SystemClock.elapsedRealtime()
        val upcoming = radars.map { radar ->
            val distM = (TurkeyGeoService.haversineKm(lat, lon, radar.lat, radar.lon) * 1000.0)
                .toInt()
                .coerceAtLeast(0)
            UpcomingRadarUi(radar = radar, distanceMeters = distM)
        }.sortedBy { it.distanceMeters }

        val nearest = upcoming.firstOrNull()
        // Speed-adaptive early-warning distance: extend automatically up to 1200 m at highway speeds
        val baseAlertDistance = state.settings.radarAlertDistanceM.coerceAtLeast(300)
        val effectiveAlertDistance = when {
            speedKmh >= 100f -> maxOf(baseAlertDistance, 1200)
            speedKmh >= 75f -> maxOf(baseAlertDistance, 950)
            else -> baseAlertDistance
        }
        val isApproachingRadar = state.hasLocationFix &&
            nearest != null &&
            nearest.distanceMeters <= effectiveAlertDistance

        // Re-arm radars once driver moves far past them
        upcoming.forEach { entry ->
            if (entry.distanceMeters > effectiveAlertDistance + 450) {
                announcedRadarIds.remove(entry.radar.id)
                announcedRadarUrgentIds.remove(entry.radar.id)
            }
        }

        val urgentThresholdM = if (speedKmh >= 90f) 360 else 260
        val isUrgentRadar = isApproachingRadar && nearest != null && nearest.distanceMeters <= urgentThresholdM

        val tolerance = state.settings.speedToleranceKmh
        val isOverspeed = speedKmh > (speedLimitKmh + tolerance) && speedKmh >= 10f

        val alertLevel = when {
            isOverspeed -> AlertLevel.OVERSPEED
            isApproachingRadar -> AlertLevel.APPROACHING_RADAR
            else -> AlertLevel.NORMAL
        }

        val radarTypeText = nearest?.let { radarEdsDisplayTitle(it.radar.type) }.orEmpty()
        val radarPenaltyHint = nearest?.let {
            it.radar.penaltyHint.ifBlank { LiveRadarSyncService.defaultPenaltyHint(it.radar.type) }
        }
        val bannerMsg = when (alertLevel) {
            AlertLevel.OVERSPEED ->
                "Hız sınırı aşıldı! Mevcut limit $speedLimitKmh ${state.settings.speedUnit.label}."
            AlertLevel.APPROACHING_RADAR ->
                nearest?.let { "$radarTypeText · ${it.distanceMeters} m · Limit ${it.radar.speedLimitKmh}" }
            AlertLevel.NORMAL -> null
        }

        val activeAlertKey = when (alertLevel) {
            AlertLevel.OVERSPEED -> "overspeed_$speedLimitKmh"
            AlertLevel.APPROACHING_RADAR -> if (isUrgentRadar) {
                "radar_urgent_${nearest?.radar?.id}"
            } else {
                "radar_far_${nearest?.radar?.id}"
            }
            AlertLevel.NORMAL -> null
        }
        if (activeAlertKey == null) {
            dismissedBigAlertKey = null
        }
        val showBigOverlay = activeAlertKey != null && activeAlertKey != dismissedBigAlertKey

        if (isApproachingRadar && nearest != null) {
            val spokenType = radarEdsSpokenLabel(nearest.radar.type)
            val penaltyReminder = LiveRadarSyncService.spokenPenaltyReminder(nearest.radar.type)
            if (isUrgentRadar) {
                if (announcedRadarUrgentIds.add(nearest.radar.id)) {
                    announcedRadarIds.add(nearest.radar.id)
                    triggerAlertFeedback(
                        isUrgent = true,
                        spoken = "Dikkat! $spokenType çok yaklaştı, ${nearest.distanceMeters} metre. $penaltyReminder Hız sınırı ${nearest.radar.speedLimitKmh} kilometre.",
                        settings = state.settings,
                    )
                }
            } else if (announcedRadarIds.add(nearest.radar.id)) {
                triggerAlertFeedback(
                    isUrgent = false,
                    spoken = "Dikkat, ${nearest.distanceMeters} metre ileride $spokenType. $penaltyReminder Hız sınırı ${nearest.radar.speedLimitKmh} kilometre.",
                    settings = state.settings,
                )
            }
        }

        if (isOverspeed) {
            if (nowMs - lastOverspeedVoiceMs > 6000L) {
                lastOverspeedVoiceMs = nowMs
                triggerAlertFeedback(
                    isUrgent = true,
                    spoken = "Dikkat! Hız sınırını aştınız. Ceza riski ve güvenliğiniz için yavaşlayın. Limit $speedLimitKmh kilometre.",
                    settings = state.settings,
                )
            }
        } else {
            lastOverspeedVoiceMs = 0L
        }

        _uiState.update {
            it.copy(
                nearestRadar = nearest,
                upcomingRadars = upcoming,
                alertLevel = alertLevel,
                alertBannerMessage = bannerMsg,
                isBigRadarOverlayVisible = showBigOverlay,
                activeRadarAlertTitle = if (isApproachingRadar) radarTypeText else null,
                activeRadarLimitKmh = if (isApproachingRadar) nearest?.radar?.speedLimitKmh else null,
                activeRadarPenaltyHint = if (isApproachingRadar) radarPenaltyHint else null,
                isUrgentRadarAlert = isUrgentRadar || isOverspeed,
            )
        }
    }

    fun dismissBigRadarAlert() {
        val state = _uiState.value
        val activeKey = when (state.alertLevel) {
            AlertLevel.OVERSPEED -> "overspeed_${state.speedLimitKmh}"
            AlertLevel.APPROACHING_RADAR -> if (state.isUrgentRadarAlert) {
                "radar_urgent_${state.nearestRadar?.radar?.id}"
            } else {
                "radar_far_${state.nearestRadar?.radar?.id}"
            }
            AlertLevel.NORMAL -> null
        }
        dismissedBigAlertKey = activeKey
        _uiState.update { it.copy(isBigRadarOverlayVisible = false) }
    }

    private fun radarEdsDisplayTitle(type: RadarType): String = when (type) {
        RadarType.FIXED_CAMERA -> "EDS / SABİT RADAR"
        RadarType.AVERAGE_CORRIDOR -> "EDS / HIZ KORİDORU"
        RadarType.RED_LIGHT -> "EDS / KIRMIZI IŞIK"
        RadarType.MOBILE_RADAR -> "MOBİL RADAR"
        RadarType.TRAFFIC_CHECK -> "TRAFİK / POLİS KONTROLÜ"
        RadarType.SAFETY_ZONE -> "OKUL / YAYA GÜVENLİK BÖLGESİ"
    }

    private fun radarEdsSpokenLabel(type: RadarType): String = when (type) {
        RadarType.FIXED_CAMERA -> "sabit E D S hız radarı"
        RadarType.AVERAGE_CORRIDOR -> "E D S ortalama hız koridoru"
        RadarType.RED_LIGHT -> "kırmızı ışık E D S kamerası"
        RadarType.MOBILE_RADAR -> "mobil radar"
        RadarType.TRAFFIC_CHECK -> "trafik ve polis kontrol noktası"
        RadarType.SAFETY_ZONE -> "okul ve yaya güvenlik bölgesi"
    }

    private fun maybeSpeakTurnInstruction(stepInfo: StepResolution) {
        val stage = when {
            stepInfo.maneuverDistM <= 65 -> "now"
            stepInfo.maneuverDistM in 140..260 -> "near"
            stepInfo.maneuverDistM in 420..620 -> "far"
            else -> return
        }
        val key = "${stepInfo.stepIndex}_${stage}_${stepInfo.maneuverModifier}"
        if (!announcedManeuverKeys.add(key)) return

        val phrase = TurkeyGeoService.buildVoiceManeuverPhrase(
            type = stepInfo.maneuverType,
            modifier = stepInfo.maneuverModifier,
            roadName = stepInfo.nextRoadName,
            distanceMeters = stepInfo.maneuverDistM,
            isImmediate = stage == "now",
            includeStraightFallback = false,
        ) ?: return

        voiceManager.speak(phrase, flush = stage == "now")
    }

    private data class StepResolution(
        val stepIndex: Int,
        val currentRoadName: String,
        val nextRoadName: String,
        val currentLimit: Int,
        val maneuverText: String,
        val maneuverType: String,
        val maneuverModifier: String,
        val maneuverDistM: Int,
        val isRightTurn: Boolean,
        val laneHint: Int,
        val nextLimit: Int?,
        val nextLimitDistM: Int?,
        val nextLimitRoadName: String?,
    )

    private fun resolveStepAndNextLimit(
        steps: List<RouteStep>,
        progressM: Float,
    ): StepResolution? {
        if (steps.isEmpty()) return null
        val curIdx = steps.indexOfFirst { progressM >= it.startOffsetMeters && progressM <= it.endOffsetMeters }
            .takeIf { it >= 0 } ?: if (progressM > steps.last().endOffsetMeters) steps.lastIndex else 0
        val cur = steps[curIdx]
        val nextIdx = (curIdx + 1).coerceAtMost(steps.lastIndex)
        val nextTurn = steps[nextIdx]
        val distToTurn = (cur.endOffsetMeters - progressM).toInt().coerceAtLeast(10)

        val nextDifferent = steps.drop(curIdx + 1).firstOrNull { it.speedLimitKmh != cur.speedLimitKmh }
        val nextLimitDist = nextDifferent?.let { (it.startOffsetMeters - progressM).toInt().coerceAtLeast(10) }

        return StepResolution(
            stepIndex = nextIdx,
            currentRoadName = cur.roadName,
            nextRoadName = nextTurn.roadName,
            currentLimit = cur.speedLimitKmh,
            maneuverText = nextTurn.maneuverText,
            maneuverType = nextTurn.maneuverType,
            maneuverModifier = nextTurn.maneuverModifier,
            maneuverDistM = distToTurn,
            isRightTurn = nextTurn.isRightTurn,
            laneHint = nextTurn.laneHint,
            nextLimit = nextDifferent?.speedLimitKmh,
            nextLimitDistM = nextLimitDist,
            nextLimitRoadName = nextDifferent?.roadName,
        )
    }

    private fun triggerAlertFeedback(isUrgent: Boolean, spoken: String, settings: CockpitSettings) {
        if (settings.soundAlertsEnabled) voiceManager.playRadarChime(isUrgent)
        if (settings.hapticAlertsEnabled) voiceManager.vibrateAlert(isUrgent)
        if (settings.voiceAlertsEnabled) voiceManager.speak(spoken, flush = true)
    }

    // --- Navigation & Shell Actions ---

    fun selectTab(tab: CockpitTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun openSearchScreen() {
        _uiState.update { it.copy(selectedTab = CockpitTab.NAVIGATION) }
    }

    fun toggleThemeMode() {
        val current = _uiState.value.settings.themeMode
        val next = when (current) {
            ThemeMode.DARK -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.DARK
            ThemeMode.SYSTEM -> ThemeMode.LIGHT
        }
        updateSettings { it.copy(themeMode = next) }
        showToast(if (next == ThemeMode.DARK) "Koyu mod aktif" else "Açık mod aktif")
    }

    fun toggleCameraMode() {
        val next = if (_uiState.value.settings.cameraMode == CameraMode.PERSPECTIVE_3D) {
            CameraMode.TOP_DOWN_2D
        } else {
            CameraMode.PERSPECTIVE_3D
        }
        updateSettings { it.copy(cameraMode = next) }
        showToast(if (next == CameraMode.PERSPECTIVE_3D) "Sygic 3D görünüm aktif" else "2D kuşbakışı aktif")
    }

    fun focusTurkeyOverview() {
        _uiState.update { it.copy(mapFocusTurkeyVersion = it.mapFocusTurkeyVersion + 1) }
        showToast("Tüm Türkiye haritası gösteriliyor")
    }

    fun recenterOnVehicle() {
        _uiState.update { it.copy(mapRecenterVehicleVersion = it.mapRecenterVehicleVersion + 1) }
    }

    fun stopNavigation(announce: Boolean = true) {
        routeJob?.cancel()
        routeTotalMeters = 0f
        lastNextLimitAnnouncedKey = null
        announcedManeuverKeys.clear()
        _uiState.update {
            it.copy(
                isNavigating = false,
                activeDestination = null,
                routePolyline = emptyList(),
                routeSteps = emptyList(),
                routeAlternatives = emptyList(),
                routeVersion = it.routeVersion + 1,
                roadProgressMeters = 0f,
                remainingDistanceKm = 0f,
                etaMinutes = 0,
                maneuverDistanceM = 0,
                currentManeuverType = "",
                currentManeuverModifier = "",
                nextSpeedLimitKmh = null,
                nextSpeedLimitDistanceM = null,
                nextSpeedLimitRoadName = null,
                isCalculatingRoute = false,
                currentRoadName = it.currentAddress.road.ifBlank { it.currentAddress.title },
                mapRecenterVehicleVersion = it.mapRecenterVehicleVersion + 1,
            )
        }
        if (announce) {
            showToast("Rota sonlandırıldı · Bekleme modunda")
        }
    }

    // --- Google-Style Live Autocomplete & Real Turkey Routing ---

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        autocompleteJob?.cancel()

        val clean = query.trim()
        if (clean.isEmpty()) {
            _uiState.update {
                it.copy(
                    searchResults = emptyList(),
                    isSearchingAddress = false,
                    searchStatusMessage = null,
                )
            }
            return
        }

        val originLat = _uiState.value.currentLat
        val originLon = _uiState.value.currentLon

        // 1. Show instant zero-latency local suggestions immediately while typing
        val instant = TurkeyGeoService.instantOfflineSuggestions(clean, originLat, originLon)
        _uiState.update {
            it.copy(
                searchResults = instant,
                isSearchingAddress = clean.length >= 2,
                searchStatusMessage = if (clean.length >= 2) "Öneriler aranıyor…" else null,
            )
        }

        if (clean.length < 2) return

        // 2. Debounced live OpenStreetMap Nominatim autocomplete biased to real GPS location
        autocompleteJob = viewModelScope.launch {
            delay(280L)
            val live = TurkeyGeoService.autocompleteInTurkey(
                query = clean,
                originLat = _uiState.value.currentLat,
                originLon = _uiState.value.currentLon,
                boundedNearMe = false,
            )
            // Ignore stale result if query changed
            if (_uiState.value.searchQuery.trim() != clean) return@launch
            _uiState.update {
                it.copy(
                    searchResults = live,
                    isSearchingAddress = false,
                    searchStatusMessage = when {
                        live.isEmpty() -> "Eşleşen adres bulunamadı"
                        live.any { p -> p.fromOnlineSearch } -> "Konumunuza göre öneriler"
                        else -> "Çevrimdışı Türkiye önerileri"
                    },
                )
            }
        }
    }

    fun searchNearbyCategory(query: String, label: String, openMapTab: Boolean = false) {
        autocompleteJob?.cancel()
        val originLat = _uiState.value.currentLat
        val originLon = _uiState.value.currentLon
        _uiState.update {
            it.copy(
                searchQuery = label,
                isSearchingAddress = true,
                searchStatusMessage = "Yakındaki $label aranıyor…",
                selectedTab = if (openMapTab) CockpitTab.NAVIGATION else it.selectedTab,
            )
        }
        autocompleteJob = viewModelScope.launch {
            val nearby = TurkeyGeoService.autocompleteInTurkey(
                query = query,
                originLat = originLat,
                originLon = originLon,
                boundedNearMe = true,
            ).ifEmpty {
                TurkeyGeoService.autocompleteInTurkey(
                    query = query,
                    originLat = originLat,
                    originLon = originLon,
                    boundedNearMe = false,
                )
            }
            _uiState.update {
                it.copy(
                    searchResults = nearby,
                    isSearchingAddress = false,
                    searchStatusMessage = if (nearby.isNotEmpty()) {
                        "Yakındaki $label sonuçları (${nearby.size})"
                    } else {
                        "Yakında $label bulunamadı"
                    },
                )
            }
        }
    }

    fun searchAndRouteNearest(query: String, openMapTab: Boolean = false) {
        val clean = query.trim()
        if (clean.isBlank()) return
        autocompleteJob?.cancel()
        val originLat = _uiState.value.currentLat
        val originLon = _uiState.value.currentLon

        _uiState.update {
            it.copy(
                searchQuery = clean,
                isSearchingAddress = true,
                searchStatusMessage = "En yakın konum aranıyor…",
                selectedTab = if (openMapTab) CockpitTab.NAVIGATION else it.selectedTab,
            )
        }

        autocompleteJob = viewModelScope.launch {
            val results = TurkeyGeoService.searchNearestInTurkey(clean, originLat, originLon)
            val nearest = results.firstOrNull()
            if (nearest == null) {
                _uiState.update {
                    it.copy(
                        isSearchingAddress = false,
                        searchResults = emptyList(),
                        searchStatusMessage = "Konum bulunamadı. Farklı bir adres deneyin.",
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    isSearchingAddress = false,
                    searchResults = results,
                    searchStatusMessage = "En yakın konum seçildi",
                )
            }
            routeToGeocodedPlace(nearest, announce = true)
        }
    }

    fun clearSearchResults() {
        autocompleteJob?.cancel()
        _uiState.update {
            it.copy(
                searchQuery = "",
                searchResults = emptyList(),
                isSearchingAddress = false,
                searchStatusMessage = null,
            )
        }
    }

    fun routeToGeocodedPlace(place: GeocodedPlace, announce: Boolean = true) {
        autocompleteJob?.cancel()
        val dest = NavigationDestination(
            id = place.id,
            name = place.name,
            subtitle = place.subtitle,
            geoQuery = "${place.name}, ${place.subtitle}, Türkiye",
            lat = place.lat,
            lon = place.lon,
            totalDistanceKm = place.distanceKm.toFloat().coerceAtLeast(0.1f),
            etaMinutes = ((place.distanceKm / 50.0) * 60.0).toInt().coerceAtLeast(1),
            nextManeuver = "Ana yoldan devam et",
            maneuverDistanceM = 0,
            nextStreet = place.name,
            isRightTurn = place.lon >= _uiState.value.currentLon,
        )
        _uiState.update {
            it.copy(
                searchQuery = place.name,
                searchResults = emptyList(),
                searchStatusMessage = null,
            )
        }
        fetchAndApplyRoute(dest, announce = announce, zoomToRoute = true)
    }

    fun selectDestination(destination: NavigationDestination) {
        _uiState.update {
            it.copy(
                searchResults = emptyList(),
                searchStatusMessage = null,
            )
        }
        fetchAndApplyRoute(destination, announce = true, zoomToRoute = true)
    }

    private fun fetchAndApplyRoute(
        destination: NavigationDestination,
        announce: Boolean,
        zoomToRoute: Boolean,
    ) {
        routeJob?.cancel()
        val originLat = _uiState.value.currentLat
        val originLon = _uiState.value.currentLon

        _uiState.update {
            it.copy(
                isNavigating = true,
                activeDestination = destination,
                isCalculatingRoute = true,
            )
        }

        routeJob = viewModelScope.launch {
            val computed = TurkeyGeoService.calculateDrivingRoute(
                originLat = originLat,
                originLon = originLon,
                destLat = destination.lat,
                destLon = destination.lon,
                destName = destination.name,
            )
            routeTotalMeters = (computed.distanceKm * 1000f).coerceAtLeast(100f)
            lastNextLimitAnnouncedKey = null
            announcedManeuverKeys.clear()

            val updatedDest = destination.copy(
                totalDistanceKm = computed.distanceKm,
                etaMinutes = computed.etaMinutes,
                nextManeuver = computed.nextManeuver,
                maneuverDistanceM = computed.maneuverDistanceM,
                nextStreet = computed.nextStreet,
                isRightTurn = computed.isRightTurn,
                isLiveRoute = computed.isLiveOsrm,
            )

            val firstStep = computed.steps.firstOrNull()
            val nextTurnStep = computed.steps.getOrNull(1) ?: firstStep
            val nextDiffLimit = computed.steps.drop(1).firstOrNull {
                it.speedLimitKmh != (firstStep?.speedLimitKmh ?: 50)
            }

            // Count real radar checkpoints within ~2km of the route polyline
            val routeRadarCount = radars.count { radar ->
                val proj = TurkeyGeoService.projectOntoPolyline(computed.polyline, radar.lat, radar.lon)
                proj.distanceFromRouteMeters <= 1200f
            }

            val alternatives = listOf(
                RouteAlternative(
                    id = "fast",
                    label = "En Hızlı",
                    durationMin = computed.etaMinutes,
                    distanceKm = computed.distanceKm,
                    radarCount = routeRadarCount,
                    trafficNote = if (computed.isLiveOsrm) "Gerçek rota" else "Çevrimdışı rota",
                ),
            )

            _uiState.update {
                it.copy(
                    isNavigating = true,
                    activeDestination = updatedDest,
                    routePolyline = computed.polyline,
                    routeSteps = computed.steps,
                    routeVersion = it.routeVersion + 1,
                    roadProgressMeters = 0f,
                    currentRoadName = firstStep?.roadName ?: it.currentAddress.road.ifBlank { destination.name },
                    speedLimitKmh = firstStep?.speedLimitKmh ?: it.speedLimitKmh,
                    nextSpeedLimitKmh = nextDiffLimit?.speedLimitKmh,
                    nextSpeedLimitDistanceM = nextDiffLimit?.startOffsetMeters?.toInt(),
                    nextSpeedLimitRoadName = nextDiffLimit?.roadName,
                    currentManeuverText = computed.nextManeuver,
                    currentManeuverType = nextTurnStep?.maneuverType.orEmpty(),
                    currentManeuverModifier = nextTurnStep?.maneuverModifier.orEmpty(),
                    isRightTurnNext = computed.isRightTurn,
                    nextLaneHint = nextTurnStep?.laneHint ?: 0,
                    remainingDistanceKm = computed.distanceKm,
                    etaMinutes = computed.etaMinutes,
                    maneuverDistanceM = computed.maneuverDistanceM,
                    routeAlternatives = alternatives,
                    selectedRouteId = "fast",
                    isCalculatingRoute = false,
                    mapActionVersion = if (zoomToRoute) it.mapActionVersion + 1 else it.mapActionVersion,
                )
            }

            if (announce) {
                val distLabel = TurkeyGeoService.formatDistance(computed.distanceKm.toDouble())
                showToast("Rota hazır: ${updatedDest.name} ($distLabel · ${computed.etaMinutes} dk)")
                if (_uiState.value.settings.voiceAlertsEnabled) {
                    val firstPhrase = nextTurnStep?.let { step ->
                        TurkeyGeoService.buildVoiceManeuverPhrase(
                            type = step.maneuverType,
                            modifier = step.maneuverModifier,
                            roadName = step.roadName,
                            distanceMeters = computed.maneuverDistanceM.coerceAtLeast(30),
                            isImmediate = false,
                            includeStraightFallback = true,
                        )
                    }.orEmpty()
                    val radarNote = if (routeRadarCount > 0) " Güzergahta $routeRadarCount adet E D S radar noktası var." else ""
                    voiceManager.speak(
                        "${updatedDest.name} için rota hazır. Mesafe $distLabel, tahmini süre ${computed.etaMinutes} dakika.$radarNote $firstPhrase",
                        flush = true,
                    )
                }
            }
        }
    }

    fun selectRouteAlternative(routeId: String) {
        val route = _uiState.value.routeAlternatives.firstOrNull { it.id == routeId } ?: return
        _uiState.update {
            it.copy(
                selectedRouteId = routeId,
                remainingDistanceKm = route.distanceKm,
                etaMinutes = route.durationMin,
            )
        }
    }

    // --- Real GPS & Live Online EDS / Radar Actions ---

    private fun rebuildMergedRadars(
        isFromCache: Boolean = _uiState.value.radarSyncState.isFromCache,
        syncedAtMs: Long = _uiState.value.radarSyncState.lastSyncedAtMs,
        lastError: String? = null,
    ) {
        val merged = LiveRadarSyncService.mergeAndDeduplicate(
            userRadars = userRadars,
            liveRadars = liveRadars,
            baseRadars = CockpitFixtures.initialRadars,
        )
        radars.clear()
        radars.addAll(merged)
        _uiState.update {
            it.copy(
                radarVersion = it.radarVersion + 1,
                radarSyncState = it.radarSyncState.copy(
                    isSyncing = false,
                    liveCount = liveRadars.size + userRadars.size,
                    totalCount = merged.size,
                    lastSyncedAtMs = syncedAtMs,
                    isFromCache = isFromCache,
                    lastError = lastError,
                ),
            )
        }
    }

    private fun maybeAutoSyncRadarsForLocation(lat: Double, lon: Double) {
        val st = _uiState.value
        if (st.isDeviceOffline || st.settings.offlineMapMode) return
        val distMovedKm = if (lastRadarSyncLat.isNaN() || lastRadarSyncLon.isNaN()) {
            Double.MAX_VALUE
        } else {
            TurkeyGeoService.haversineKm(lastRadarSyncLat, lastRadarSyncLon, lat, lon)
        }
        val ageMs = System.currentTimeMillis() - lastRadarSyncWallMs
        if (distMovedKm >= 10.0 || ageMs >= 180_000L) {
            syncLiveRadarsNow(force = false)
        }
    }

    fun syncLiveRadarsNow(force: Boolean = true) {
        if (radarSyncJob?.isActive == true) return
        val st = _uiState.value
        if (st.isDeviceOffline || st.settings.offlineMapMode) {
            if (force) showToast("Çevrimdışı moddasınız. Kayıtlı EDS ve radar noktaları aktif.")
            return
        }
        val targetLat = st.currentLat
        val targetLon = st.currentLon
        val nowWall = System.currentTimeMillis()
        if (!force && !lastRadarSyncLat.isNaN() && !lastRadarSyncLon.isNaN()) {
            val distKm = TurkeyGeoService.haversineKm(lastRadarSyncLat, lastRadarSyncLon, targetLat, targetLon)
            if (distKm < 10.0 && (nowWall - lastRadarSyncWallMs) < 120_000L) return
        }

        _uiState.update {
            it.copy(
                radarSyncState = it.radarSyncState.copy(isSyncing = true, lastError = null)
            )
        }
        radarSyncJob = viewModelScope.launch {
            try {
                val res = LiveRadarSyncService.fetchLiveRadarsAround(targetLat, targetLon)
                res.onSuccess { syncResult ->
                    lastRadarSyncLat = syncResult.centerLat
                    lastRadarSyncLon = syncResult.centerLon
                    lastRadarSyncWallMs = syncResult.syncedAtMs
                    liveRadars.clear()
                    liveRadars.addAll(syncResult.points)
                    LiveRadarSyncService.saveLiveCache(getApplication(), syncResult)
                    rebuildMergedRadars(
                        isFromCache = false,
                        syncedAtMs = syncResult.syncedAtMs,
                        lastError = null,
                    )
                    val cur = _uiState.value
                    recomputeNearbyRadars(cur.currentLat, cur.currentLon, cur.currentSpeedKmh, cur.speedLimitKmh)
                    if (force) {
                        showToast("Canlı EDS ve radar noktaları güncellendi (${syncResult.points.size} nokta).")
                    }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            radarSyncState = it.radarSyncState.copy(
                                isSyncing = false,
                                isFromCache = liveRadars.isNotEmpty(),
                                lastError = "Bağlantı zayıf, önbellek kullanılıyor",
                            )
                        )
                    }
                    if (force) {
                        showToast("Canlı servise ulaşılamadı. Kayıtlı radar noktaları korunuyor.")
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            }
        }
    }

    private fun registerConnectivityMonitor(app: Application) {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val wasOffline = _uiState.value.isDeviceOffline
                _uiState.update { it.copy(isDeviceOffline = false) }
                if (wasOffline && !_uiState.value.settings.offlineMapMode) {
                    viewModelScope.launch { syncLiveRadarsNow(force = false) }
                }
            }

            override fun onLost(network: Network) {
                val stillOnline = OfflineTurkeyMapManager.hasNetworkConnection(app)
                _uiState.update { it.copy(isDeviceOffline = !stillOnline) }
            }
        }
        networkCallback = cb
        runCatching {
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(req, cb)
        }
    }

    fun reportMobileRadar() {
        reportHazard(RadarType.MOBILE_RADAR)
    }

    fun reportHazard(type: RadarType) {
        val state = _uiState.value
        val offsetDist = if (state.currentSpeedKmh >= 10f) 250.0 else 0.0
        val radarCoord = if (offsetDist > 0.0) {
            TurkeyGeoService.offsetCoordinate(state.currentLat, state.currentLon, state.headingDegrees, offsetDist)
        } else {
            com.example.model.LatLon(state.currentLat, state.currentLon)
        }
        val locationLabel = state.currentAddress.road.ifBlank { state.currentAddress.title }
        val newRadar = RadarPoint(
            id = "user_rad_${System.currentTimeMillis()}_${userReportCounter++}",
            title = "${type.shortLabel} · $locationLabel",
            type = type,
            speedLimitKmh = state.speedLimitKmh,
            lat = radarCoord.lat,
            lon = radarCoord.lon,
            userReported = true,
            source = "user",
            penaltyHint = LiveRadarSyncService.defaultPenaltyHint(type),
            reportedAtMs = System.currentTimeMillis(),
        )
        userRadars.add(0, newRadar)
        LiveRadarSyncService.saveUserRadars(getApplication(), userRadars)
        rebuildMergedRadars()
        recomputeNearbyRadars(state.currentLat, state.currentLon, state.currentSpeedKmh, state.speedLimitKmh)
        showToast("${type.label} konumunuza eklendi ve kaydedildi.")
        if (state.settings.voiceAlertsEnabled) {
            voiceManager.speak("${radarEdsSpokenLabel(type)} bildirildi ve haritaya kaydedildi.")
        }
    }

    fun removeUserRadar(radarId: String) {
        val state = _uiState.value
        userRadars.removeAll { it.id == radarId }
        LiveRadarSyncService.saveUserRadars(getApplication(), userRadars)
        announcedRadarIds.remove(radarId)
        announcedRadarUrgentIds.remove(radarId)
        rebuildMergedRadars()
        recomputeNearbyRadars(state.currentLat, state.currentLon, state.currentSpeedKmh, state.speedLimitKmh)
        showToast("Radar bildirimi kaldırıldı.")
    }

    // --- Settings Actions ---

    fun updateSettings(transform: (CockpitSettings) -> CockpitSettings) {
        val updated = transform(_uiState.value.settings)
        _uiState.update { it.copy(settings = updated) }
        viewModelScope.launch { prefs.saveSettings(updated) }
    }

    fun setSpeedUnit(unit: SpeedUnit) {
        updateSettings { it.copy(speedUnit = unit) }
    }

    // --- GitHub Release Auto-Update Downloader & Overwrite Installer ---

    fun onAppResumed() {
        refreshOfflineMapStatus()
        val currentState = _uiState.value
        val us = currentState.updateState
        if (us is UpdateUiState.NeedsInstallPermission &&
            AppUpdateChecker.canRequestPackageInstalls(getApplication())
        ) {
            val file = File(us.apkPath)
            if (file.exists()) {
                _uiState.update {
                    it.copy(
                        updateState = UpdateUiState.ReadyToInstall(
                            tagName = us.tagName,
                            notes = latestReleaseInfo?.notes ?: "Doğrulanmış OTA paketi yüklemeye hazır.",
                            apkPath = us.apkPath,
                            sizeBytes = file.length(),
                            verified = true,
                        )
                    )
                }
                val launched = AppUpdateChecker.launchApkInstaller(getApplication(), file)
                if (launched) {
                    showToast("Kurulum izni alındı, OTA güncelleme başlatılıyor…")
                }
            }
            return
        }

        val effectiveRepo = AppUpdateChecker.resolveEffectiveRepo(currentState.settings.githubRepo)
        val idleForCheck = us is UpdateUiState.Idle || us is UpdateUiState.UpToDate
        val elapsedMs = SystemClock.elapsedRealtime() - lastUpdateCheckMs
        if (currentState.settings.autoCheckUpdates &&
            effectiveRepo.isNotBlank() &&
            idleForCheck &&
            elapsedMs > 5L * 60L * 1000L
        ) {
            checkForUpdates(effectiveRepo, silentIfUpToDate = true)
        }
    }

    fun checkForUpdates(
        repoOverride: String? = null,
        silentIfUpToDate: Boolean = false,
    ) {
        val repo = AppUpdateChecker.resolveEffectiveRepo(repoOverride ?: _uiState.value.settings.githubRepo)
        if (repo.isBlank()) {
            if (!silentIfUpToDate) {
                _uiState.update {
                    it.copy(
                        updateState = UpdateUiState.Error(
                            "Önce GitHub depo adını girin (ör. kullanici/velodrive)."
                        )
                    )
                }
            }
            return
        }
        lastUpdateCheckMs = SystemClock.elapsedRealtime()
        _uiState.update { it.copy(updateState = UpdateUiState.Checking) }
        viewModelScope.launch {
            val result = AppUpdateChecker.checkLatestRelease(repo)
            result.onSuccess { release ->
                if (release.isNewer) {
                    latestReleaseInfo = release
                    _uiState.update {
                        it.copy(
                            updateState = UpdateUiState.Available(
                                tagName = release.tagName,
                                notes = release.notes,
                                downloadUrl = release.downloadUrl,
                                isApkDirectAsset = release.isApkDirectAsset,
                                sizeBytes = release.sizeBytes,
                                sha256 = release.sha256,
                            )
                        )
                    }
                    AppUpdateChecker.postUpdateAvailableNotification(getApplication(), release)
                    showToast("Yeni GitHub derlemesi hazır: ${release.tagName}")

                    // Automatically download the APK when enabled so driver only taps "Yükle"
                    if (release.isApkDirectAsset && _uiState.value.settings.autoDownloadUpdates) {
                        downloadAndInstallUpdate(release, autoLaunchInstaller = true)
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            updateState = UpdateUiState.UpToDate("v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE})")
                        )
                    }
                    if (!silentIfUpToDate) {
                        showToast("Uygulama güncel (v${BuildConfig.VERSION_NAME})")
                    }
                }
            }.onFailure { err ->
                if (!silentIfUpToDate) {
                    _uiState.update {
                        it.copy(
                            updateState = UpdateUiState.Error(
                                err.message ?: "Güncelleme kontrolü yapılamadı."
                            )
                        )
                    }
                } else {
                    _uiState.update { it.copy(updateState = UpdateUiState.Idle) }
                }
            }
        }
    }

    fun startUpdateDownload() {
        val release = latestReleaseInfo
        if (release != null) {
            downloadAndInstallUpdate(release, autoLaunchInstaller = true)
        } else {
            checkForUpdates(silentIfUpToDate = false)
        }
    }

    private fun downloadAndInstallUpdate(
        release: ReleaseInfo,
        autoLaunchInstaller: Boolean,
    ) {
        updateDownloadJob?.cancel()
        _uiState.update {
            it.copy(
                updateState = UpdateUiState.Downloading(
                    tagName = release.tagName,
                    progressPercent = 0,
                    downloadedBytes = 0L,
                    totalBytes = release.sizeBytes,
                )
            )
        }
        updateDownloadJob = viewModelScope.launch {
            val result = AppUpdateChecker.downloadApk(
                context = getApplication(),
                release = release,
                onProgress = { pct, downloaded, total ->
                    _uiState.update {
                        it.copy(
                            updateState = UpdateUiState.Downloading(
                                tagName = release.tagName,
                                progressPercent = pct,
                                downloadedBytes = downloaded,
                                totalBytes = total,
                            )
                        )
                    }
                },
            )
            result.onSuccess { apkFile ->
                AppUpdateChecker.postReadyToInstallNotification(getApplication(), release.tagName, apkFile)
                val canInstall = AppUpdateChecker.canRequestPackageInstalls(getApplication())
                if (!canInstall) {
                    _uiState.update {
                        it.copy(
                            updateState = UpdateUiState.NeedsInstallPermission(
                                tagName = release.tagName,
                                apkPath = apkFile.absolutePath,
                            )
                        )
                    }
                    showToast("OTA paketi doğrulandı. Üzerine yüklemek için kurulum izni verin.")
                } else {
                    _uiState.update {
                        it.copy(
                            updateState = UpdateUiState.ReadyToInstall(
                                tagName = release.tagName,
                                notes = release.notes,
                                apkPath = apkFile.absolutePath,
                                sizeBytes = apkFile.length(),
                                verified = true,
                            )
                        )
                    }
                    if (autoLaunchInstaller) {
                        val launched = AppUpdateChecker.launchApkInstaller(getApplication(), apkFile)
                        if (launched) {
                            showToast("OTA güncelleme başlatıldı: Eski uygulama silinmeden üzerine yüklenecek.")
                        }
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        updateState = UpdateUiState.Error(
                            err.message ?: "APK indirilirken hata oluştu."
                        )
                    )
                }
            }
        }
    }

    fun installDownloadedApk(apkPath: String, tagName: String) {
        val file = File(apkPath)
        if (!file.exists()) {
            startUpdateDownload()
            return
        }
        val verification = AppUpdateChecker.verifyApkForUpgrade(
            context = getApplication(),
            apkFile = file,
            expectedSha256 = latestReleaseInfo?.sha256,
        )
        if (verification is com.example.service.ApkVerificationResult.Invalid) {
            _uiState.update { it.copy(updateState = UpdateUiState.Error(verification.reason)) }
            return
        }
        if (!AppUpdateChecker.canRequestPackageInstalls(getApplication())) {
            _uiState.update {
                it.copy(updateState = UpdateUiState.NeedsInstallPermission(tagName, apkPath))
            }
            AppUpdateChecker.openInstallPermissionSettings(getApplication())
            showToast("Kurulum iznini açtığınızda yükleme otomatik başlayacak.")
            return
        }
        val ok = AppUpdateChecker.launchApkInstaller(getApplication(), file)
        if (ok) {
            showToast("Üzerine yükleme ekranı açıldı.")
        } else {
            _uiState.update {
                it.copy(updateState = UpdateUiState.Error("Yükleyici açılamadı. Dosyayı tekrar indirin."))
            }
        }
    }

    fun dismissUpdatePrompt() {
        _uiState.update { it.copy(updateState = UpdateUiState.Idle) }
    }

    // --- Hands-Free Voice Command Actions ---

    fun openVoiceOverlay(autoStartListening: Boolean) {
        _uiState.update {
            it.copy(
                voiceOverlayVisible = true,
                voiceState = if (autoStartListening) VoiceUiState.Listening else VoiceUiState.Idle,
            )
        }
        if (autoStartListening) {
            voiceManager.startListening()
        }
    }

    fun closeVoiceOverlay() {
        voiceManager.stopListening()
        _uiState.update {
            it.copy(
                voiceOverlayVisible = false,
                voiceState = VoiceUiState.Idle,
                voiceRmsDb = 0f,
            )
        }
    }

    fun triggerVoiceListening() {
        _uiState.update { it.copy(voiceState = VoiceUiState.Listening) }
        voiceManager.startListening()
    }

    fun processVoiceCommand(rawText: String) {
        val tr = Locale.forLanguageTag("tr")
        val cmd = rawText.trim().lowercase(tr)
        val state = _uiState.value

        val response: String = when {
            cmd.contains("neredeyim") || cmd.contains("konumum") || cmd.contains("burası neresi") -> {
                val addr = state.currentAddress
                "Bulunduğunuz yer: ${addr.title}, ${addr.subtitle}."
            }
            cmd.contains("rotayı durdur") || cmd.contains("rotayi durdur") || cmd.contains("navigasyonu kapat") || cmd.contains("iptal") -> {
                stopNavigation(announce = false)
                "Rota sonlandırıldı, bekleme moduna dönüldü."
            }
            cmd.contains("türkiye haritası") || cmd.contains("turkiye haritasi") || cmd.contains("tüm türkiye") -> {
                selectTab(CockpitTab.NAVIGATION)
                focusTurkeyOverview()
                "Tüm Türkiye haritası açılıyor."
            }
            cmd.contains("radar bildir") || cmd.contains("report radar") -> {
                reportMobileRadar()
                "Mobil radar konumunuza eklendi."
            }
            cmd.contains("dönüş") || cmd.contains("donus") || cmd.contains("yönlendir") || cmd.contains("yonlendir") || cmd.contains("nereye dön") -> {
                if (state.isNavigating) {
                    TurkeyGeoService.buildVoiceManeuverPhrase(
                        type = state.currentManeuverType,
                        modifier = state.currentManeuverModifier,
                        roadName = state.currentRoadName,
                        distanceMeters = state.maneuverDistanceM.coerceAtLeast(10),
                        isImmediate = state.maneuverDistanceM <= 65,
                        includeStraightFallback = true,
                    ) ?: "${state.maneuverDistanceM} metre sonra ${state.currentManeuverText}."
                } else {
                    "Aktif rota bulunmuyor. Gitmek istediğiniz adresi söyleyin."
                }
            }
            cmd.contains("radar") || cmd.contains("eds") -> {
                selectTab(CockpitTab.RADAR)
                val nearest = state.nearestRadar
                if (nearest != null) {
                    val dist = TurkeyGeoService.formatDistance(nearest.distanceMeters / 1000.0)
                    "En yakın ${radarEdsSpokenLabel(nearest.radar.type)} $dist mesafede. Hız sınırı ${nearest.radar.speedLimitKmh}."
                } else {
                    "Yakında kayıtlı radar veya E D S bulunmuyor."
                }
            }
            cmd.contains("hız sınırı") || cmd.contains("hiz siniri") || cmd.contains("limit") -> {
                val nextText = state.displayNextSpeedLimit?.let { nl ->
                    val d = state.nextSpeedLimitDistanceM ?: 0
                    " Sonraki yol limiti $d metre sonra $nl."
                }.orEmpty()
                "Mevcut hız sınırı ${state.displaySpeedLimit} ${state.settings.speedUnit.label}.$nextText"
            }
            cmd.contains("hızım") || cmd.contains("hizim") -> {
                "Anlık hızınız ${state.displaySpeed} ${state.settings.speedUnit.label}."
            }
            cmd.contains("koyu") || cmd.contains("gece") || cmd.contains("dark") -> {
                updateSettings { it.copy(themeMode = ThemeMode.DARK) }
                "Koyu sürüş modu açıldı."
            }
            cmd.contains("açık") || cmd.contains("acik") || cmd.contains("gündüz") || cmd.contains("gunduz") || cmd.contains("light") -> {
                updateSettings { it.copy(themeMode = ThemeMode.LIGHT) }
                "Açık gündüz modu açıldı."
            }
            cmd.contains("2d") || cmd.contains("kuşbakışı") || cmd.contains("kusbakisi") -> {
                updateSettings { it.copy(cameraMode = CameraMode.TOP_DOWN_2D) }
                "2D kuşbakışı görünüm açıldı."
            }
            cmd.contains("3d") -> {
                selectTab(CockpitTab.COCKPIT)
                updateSettings { it.copy(cameraMode = CameraMode.PERSPECTIVE_3D) }
                "Sygic 3D sürüş görünümü açıldı."
            }
            cmd.contains("harita") || cmd.contains("navigasyon") -> {
                selectTab(CockpitTab.NAVIGATION)
                "Türkiye haritası açıldı."
            }
            cmd.contains("kokpit") || cmd.contains("ana ekran") -> {
                selectTab(CockpitTab.COCKPIT)
                "Ana sürüş ekranına dönüldü."
            }
            cmd.contains("ayarlar") -> {
                selectTab(CockpitTab.SETTINGS)
                "Ayarlar açıldı."
            }
            cmd.contains("yakıt") || cmd.contains("yakit") || cmd.contains("benzin") -> {
                searchNearbyCategory("akaryakıt benzin istasyonu", "Yakıt", openMapTab = true)
                "Yakındaki akaryakıt istasyonları aranıyor."
            }
            cmd.contains("otopark") -> {
                searchNearbyCategory("otopark", "Otopark", openMapTab = true)
                "Yakındaki otoparklar aranıyor."
            }
            cmd.contains("hastane") -> {
                searchNearbyCategory("hastane", "Hastane", openMapTab = true)
                "Yakındaki hastaneler aranıyor."
            }
            cmd.contains("eczane") -> {
                searchNearbyCategory("eczane", "Eczane", openMapTab = true)
                "Yakındaki eczaneler aranıyor."
            }
            else -> {
                val cleanedQuery = rawText
                    .replace(Regex("(?i)(['’]?(e|a|ye|ya|de|da|te|ta))?\\s*(git|rota|götür|gotur|bul|yönlendir|yonlendir)$"), "")
                    .replace(Regex("(?i)^en\\s+yakın\\s+"), "")
                    .replace(Regex("(?i)^en\\s+yakin\\s+"), "")
                    .trim()
                    .ifBlank { rawText.trim() }
                searchAndRouteNearest(cleanedQuery, openMapTab = true)
                "\"$cleanedQuery\" için en yakın konum aranıyor ve rota başlatılıyor."
            }
        }

        _uiState.update {
            it.copy(
                voiceState = VoiceUiState.Result(
                    transcript = rawText,
                    response = response,
                    success = true,
                ),
            )
        }
        if (_uiState.value.settings.voiceAlertsEnabled) {
            voiceManager.speak(response)
        }
    }

    // --- External Share & Cloud Phone-to-Car Routing ---

    fun onExternalShareReceived(rawText: String) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        _pendingExternalShare.value = clean
    }

    fun consumeExternalShare(): String? {
        val value = _pendingExternalShare.value
        _pendingExternalShare.value = null
        return value
    }

    fun routeFromExternalText(rawText: String) {
        val originLat = _uiState.value.currentLat
        val originLon = _uiState.value.currentLon
        showToast("Paylaşılan konum çözümleniyor…")
        viewModelScope.launch {
            val parsed = LocationLinkParser.parse(rawText, originLat, originLon, "WhatsApp Konumu")
            if (parsed == null) {
                showToast("Konum bağlantısı okunamadı. Harita aramasını kullanın.")
                return@launch
            }
            routeToCoordinates(
                lat = parsed.lat,
                lon = parsed.lon,
                title = parsed.title,
                subtitle = parsed.senderLabel,
                announce = true,
            )
        }
    }

    fun onIncomingCloudLocation(location: SharedLocation, autoRoute: Boolean) {
        val settings = _uiState.value.settings
        _incomingCloudLocation.value = location
        if (settings.soundAlertsEnabled) voiceManager.playRadarChime(isUrgent = false)
        if (settings.hapticAlertsEnabled) voiceManager.vibrateAlert(isUrgent = false)

        if (autoRoute) {
            if (settings.voiceAlertsEnabled) {
                voiceManager.speak("Telefondan yeni konum geldi: ${location.title}. Rota başlatılıyor.", flush = true)
            }
            routeToCoordinates(
                lat = location.lat,
                lon = location.lon,
                title = location.title,
                subtitle = location.senderLabel,
                announce = false,
            )
            selectTab(CockpitTab.COCKPIT)
            showToast("Telefondan konum geldi: ${location.title}")
        } else {
            if (settings.voiceAlertsEnabled) {
                voiceManager.speak("Telefondan yeni konum geldi: ${location.title}.", flush = true)
            }
        }
    }

    fun acceptIncomingCloudBanner() {
        val loc = _incomingCloudLocation.value ?: return
        _incomingCloudLocation.value = null
        routeToCoordinates(
            lat = loc.lat,
            lon = loc.lon,
            title = loc.title,
            subtitle = loc.senderLabel,
            announce = true,
        )
        selectTab(CockpitTab.COCKPIT)
    }

    fun dismissIncomingCloudBanner() {
        _incomingCloudLocation.value = null
    }

    fun routeToCoordinates(
        lat: Double,
        lon: Double,
        title: String,
        subtitle: String,
        announce: Boolean = true,
    ) {
        val originLat = _uiState.value.currentLat
        val originLon = _uiState.value.currentLon
        val distKm = TurkeyGeoService.haversineKm(originLat, originLon, lat, lon).toFloat().coerceAtLeast(0.1f)
        val dest = NavigationDestination(
            id = "shared_${lat.toString().take(8)}_${lon.toString().take(8)}",
            name = title.ifBlank { "Paylaşılan Konum" },
            subtitle = subtitle.ifBlank { "Telefondan Gönderildi" },
            geoQuery = "$lat,$lon",
            lat = lat,
            lon = lon,
            totalDistanceKm = distKm,
            etaMinutes = ((distKm / 50f) * 60f).toInt().coerceAtLeast(1),
            nextManeuver = "Ana yoldan devam et",
            maneuverDistanceM = 0,
            nextStreet = title,
            isRightTurn = lon >= originLon,
        )
        _uiState.update {
            it.copy(
                searchQuery = dest.name,
                searchResults = emptyList(),
                searchStatusMessage = null,
            )
        }
        fetchAndApplyRoute(dest, announce = announce, zoomToRoute = true)
    }

    fun notifyToast(message: String) {
        showToast(message)
    }

    private fun showToast(message: String) {
        toastTimestampMs = SystemClock.elapsedRealtime()
        _uiState.update { it.copy(lastToastMessage = message) }
    }

    fun refreshOfflineMapStatus() {
        val app = getApplication<Application>()
        val isOffline = !OfflineTurkeyMapManager.hasNetworkConnection(app)
        _uiState.update { it.copy(isDeviceOffline = isOffline) }
        viewModelScope.launch {
            val info = OfflineTurkeyMapManager.getStorageInfo(app)
            _uiState.update { it.copy(offlineMapStorage = info) }
        }
    }

    fun downloadOfflinePack(pack: OfflineMapPack) {
        if (offlineMapJob?.isActive == true) {
            showToast("Devam eden bir harita indirmesi var.")
            return
        }
        val app = getApplication<Application>()
        offlineMapJob = viewModelScope.launch {
            val result = OfflineTurkeyMapManager.downloadPack(
                context = app,
                pack = pack,
                onProgress = { progressState ->
                    _uiState.update { it.copy(offlineMapDownloadState = progressState) }
                },
            )
            refreshOfflineMapStatus()
            when (result) {
                is OfflineMapDownloadState.Completed -> {
                    showToast("${pack.title} indirildi. İnternetsiz kullanıma hazır!")
                }
                is OfflineMapDownloadState.Error -> {
                    showToast(result.message)
                }
                else -> {}
            }
        }
    }

    fun downloadCurrentAreaOffline() {
        val st = _uiState.value
        val pack = OfflineTurkeyMapManager.buildCurrentAreaPack(st.currentLat, st.currentLon)
        downloadOfflinePack(pack)
    }

    fun cancelOfflineDownload() {
        offlineMapJob?.cancel()
        offlineMapJob = null
        _uiState.update { it.copy(offlineMapDownloadState = OfflineMapDownloadState.Idle) }
        refreshOfflineMapStatus()
        showToast("İndirme durduruldu. Kaydedilen kareler korundu.")
    }

    fun clearOfflineMaps() {
        offlineMapJob?.cancel()
        offlineMapJob = null
        val app = getApplication<Application>()
        viewModelScope.launch {
            OfflineTurkeyMapManager.clearOfflineCache(app)
            _uiState.update { it.copy(offlineMapDownloadState = OfflineMapDownloadState.Idle) }
            refreshOfflineMapStatus()
            showToast("Çevrimdışı harita önbelleği temizlendi.")
        }
    }

    override fun onCleared() {
        super.onCleared()
        offlineMapJob?.cancel()
        radarSyncJob?.cancel()
        networkCallback?.let { cb ->
            val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            runCatching { cm?.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
        locationManager.stopUpdates()
        voiceManager.release()
    }
}
