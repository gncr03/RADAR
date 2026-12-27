package com.example.viewmodel

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CockpitFixtures
import com.example.data.CockpitPreferences
import com.example.model.AlertLevel
import com.example.model.CameraMode
import com.example.model.CockpitSettings
import com.example.model.CockpitTab
import com.example.model.CockpitUiState
import com.example.model.DrivingMode
import com.example.model.GeocodedPlace
import com.example.model.LatLon
import com.example.model.NavigationDestination
import com.example.model.RadarPoint
import com.example.model.RadarType
import com.example.model.RouteAlternative
import com.example.model.RouteStep
import com.example.model.SpeedUnit
import com.example.model.ThemeMode
import com.example.BuildConfig
import com.example.model.UpdateUiState
import com.example.model.UpcomingRadarUi
import com.example.model.VoiceUiState
import com.example.service.AppUpdateChecker
import com.example.service.GpsReading
import com.example.service.SpeedLocationManager
import com.example.service.TurkeyGeoService
import com.example.service.VoiceAndAlertManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

class CockpitViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = CockpitPreferences(application)
    private val radars = mutableListOf<RadarPoint>().apply {
        addAll(CockpitFixtures.initialRadars)
    }

    private val _uiState = MutableStateFlow(
        CockpitUiState(
            activeDestination = CockpitFixtures.destinations.first(),
            routeAlternatives = CockpitFixtures.routes,
            routePolyline = listOf(
                LatLon(41.0082, 28.9784),
                LatLon(41.0020, 29.0050),
                LatLon(40.9904, 29.0291),
                LatLon(40.9803, 29.0252),
            ),
            radarVersion = 1,
            routeVersion = 1,
        )
    )
    val uiState: StateFlow<CockpitUiState> = _uiState.asStateFlow()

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
        onStatusChange = { status ->
            _uiState.update { it.copy(gpsStatusText = status) }
        },
    )

    private var lastOverspeedVoiceMs = 0L
    private var lastNextLimitAnnouncedKey: String? = null
    private val announcedRadarIds = mutableSetOf<String>()
    private var lastLoopProgress = 0f
    private var corridorSamples = mutableListOf<Float>()
    private var userReportCounter = 1
    private var toastTimestampMs = 0L
    private var routeTotalMeters = 8400f
    private var routeOriginLat = 41.0082
    private var routeOriginLon = 28.9784

    private var didAutoCheckUpdates = false

    init {
        viewModelScope.launch {
            prefs.settingsFlow.collect { saved ->
                _uiState.update { it.copy(settings = saved) }
                if (!didAutoCheckUpdates && saved.autoCheckUpdates && saved.githubRepo.isNotBlank()) {
                    didAutoCheckUpdates = true
                    checkForUpdates(saved.githubRepo, silentIfUpToDate = true)
                }
            }
        }

        CockpitFixtures.destinations.firstOrNull()?.let { initial ->
            fetchAndApplyRoute(initial, announce = false, zoomToRoute = false)
        }

        viewModelScope.launch {
            startSmoothDrivingLoop()
        }
    }

    /**
     * Tuned 120ms telemetry tick (~8.3 Hz) keeps animations silky-smooth while
     * preventing Compose/OSMDroid flooding and GC lag on real devices & emulators.
     */
    private suspend fun startSmoothDrivingLoop() {
        val tickMs = 120L
        val dtSec = tickMs / 1000f
        while (true) {
            delay(tickMs)
            val state = _uiState.value
            val nowMs = SystemClock.elapsedRealtime()

            val activeToast = if (state.lastToastMessage != null && nowMs - toastTimestampMs < 3500L) {
                state.lastToastMessage
            } else {
                null
            }

            val nextSpeed = if (state.drivingMode == DrivingMode.SIMULATION) {
                val diff = state.targetSimSpeedKmh - state.currentSpeedKmh
                (state.currentSpeedKmh + diff * (dtSec * 2.5f)).coerceIn(0f, 190f)
            } else {
                state.currentSpeedKmh
            }

            val deltaMeters = (nextSpeed / 3.6f) * dtSec
            val rawProgress = state.roadProgressMeters + deltaMeters
            val safeRouteLen = routeTotalMeters.coerceAtLeast(800f)
            val loopMeters = rawProgress % safeRouteLen

            if (loopMeters < lastLoopProgress) {
                announcedRadarIds.clear()
                corridorSamples.clear()
                lastNextLimitAnnouncedKey = null
            }
            lastLoopProgress = loopMeters

            // Follow REAL route polyline coordinates & bearing in Simulation mode!
            val (nextLat, nextLon, nextHeading) = if (
                state.drivingMode == DrivingMode.SIMULATION && state.routePolyline.size >= 2
            ) {
                val (pos, bearing) = TurkeyGeoService.interpolateAlongPolyline(
                    state.routePolyline,
                    loopMeters,
                )
                Triple(pos.lat, pos.lon, bearing)
            } else {
                Triple(state.currentLat, state.currentLon, state.headingDegrees)
            }

            // Determine CURRENT step & NEXT ROAD SPEED LIMIT preview from real route steps!
            val stepInfo = resolveStepAndNextLimit(
                steps = state.routeSteps,
                progressM = loopMeters,
                fallbackZones = CockpitFixtures.speedZones,
            )

            // Subtle curve cue for lane visuals
            val curve = ((nextHeading - state.headingDegrees) / 25f).coerceIn(-1f, 1f)

            // Upcoming radars relative to loop distance
            val upcoming = radars.map { radar ->
                val rawDist = radar.roadPositionMeters - (loopMeters % CockpitFixtures.LOOP_DISTANCE_METERS)
                val wrappedDist = if (rawDist >= -20f) rawDist else rawDist + CockpitFixtures.LOOP_DISTANCE_METERS
                UpcomingRadarUi(radar = radar, distanceMeters = wrappedDist.toInt().coerceAtLeast(0))
            }.sortedBy { it.distanceMeters }

            val nearest = upcoming.firstOrNull()
            val alertDistance = state.settings.radarAlertDistanceM
            val isApproachingRadar = nearest != null && nearest.distanceMeters in 15..alertDistance

            // Corridor average speed tracking
            val corridorRadar = nearest?.takeIf {
                it.radar.type == RadarType.AVERAGE_CORRIDOR && it.distanceMeters < 900
            }
            val avgCorridor = if (corridorRadar != null) {
                corridorSamples.add(nextSpeed)
                if (corridorSamples.size > 90) corridorSamples.removeAt(0)
                corridorSamples.average().toFloat()
            } else {
                if (corridorSamples.isNotEmpty() && nearest?.radar?.type != RadarType.AVERAGE_CORRIDOR) {
                    corridorSamples.clear()
                }
                null
            }
            val corridorProg = corridorRadar?.let {
                (1f - (it.distanceMeters / 900f)).coerceIn(0f, 1f)
            } ?: 0f

            // Overspeed check against CURRENT real road limit
            val limit = stepInfo.currentLimit
            val tolerance = state.settings.speedToleranceKmh
            val isOverspeed = nextSpeed > (limit + tolerance)
            val overspeedDur = if (isOverspeed) state.overspeedDurationSec + dtSec else 0f

            val alertLevel = when {
                isOverspeed -> AlertLevel.OVERSPEED
                isApproachingRadar -> AlertLevel.APPROACHING_RADAR
                else -> AlertLevel.NORMAL
            }

            val bannerMsg = when (alertLevel) {
                AlertLevel.OVERSPEED ->
                    "Hız sınırı aşıldı! Mevcut limit $limit ${state.settings.speedUnit.label}."
                AlertLevel.APPROACHING_RADAR ->
                    nearest?.let { "${it.radar.type.label} · ${it.distanceMeters} m ileride" }
                AlertLevel.NORMAL -> null
            }

            // Advance notice when approaching a LOWER speed limit (< 450 m ahead)
            val nextLim = stepInfo.nextLimit
            val nextLimDist = stepInfo.nextLimitDistM
            if (nextLim != null && nextLimDist != null && nextLim < limit && nextLimDist in 80..450) {
                val key = "${stepInfo.nextLimitRoadName}_$nextLim"
                if (lastNextLimitAnnouncedKey != key) {
                    lastNextLimitAnnouncedKey = key
                    if (state.settings.voiceAlertsEnabled) {
                        voiceManager.speak(
                            "Yaklaşık $nextLimDist metre sonra hız sınırı $nextLim kilometre."
                        )
                    }
                }
            }

            // Radar alert voice/chime once per radar
            if (isApproachingRadar && nearest != null && nearest.distanceMeters <= alertDistance) {
                if (announcedRadarIds.add(nearest.radar.id)) {
                    val tr = Locale.forLanguageTag("tr")
                    triggerAlertFeedback(
                        isUrgent = false,
                        spoken = "Dikkat, ${nearest.distanceMeters} metre ileride ${nearest.radar.type.label.lowercase(tr)}. Hız sınırı ${nearest.radar.speedLimitKmh}.",
                        settings = state.settings,
                    )
                }
            }

            // Overspeed voice/chime with cooldown
            if (isOverspeed && nowMs - lastOverspeedVoiceMs > 7500L) {
                lastOverspeedVoiceMs = nowMs
                triggerAlertFeedback(
                    isUrgent = true,
                    spoken = "Hız sınırını aştınız. Limit $limit kilometre.",
                    settings = state.settings,
                )
            }

            val dest = state.activeDestination
            val remKm = ((safeRouteLen - loopMeters) / 1000f).coerceAtLeast(0.1f)
            val etaMin = if (dest != null) {
                val effectiveKmh = if (remKm > 80f) 94f else nextSpeed.coerceAtLeast(35f)
                ((remKm / effectiveKmh) * 60f).toInt().coerceAtLeast(1)
            } else {
                0
            }

            _uiState.update {
                it.copy(
                    currentLat = nextLat,
                    currentLon = nextLon,
                    currentSpeedKmh = nextSpeed,
                    roadProgressMeters = loopMeters,
                    speedLimitKmh = limit,
                    nextSpeedLimitKmh = nextLim,
                    nextSpeedLimitDistanceM = nextLimDist,
                    nextSpeedLimitRoadName = stepInfo.nextLimitRoadName,
                    currentRoadName = stepInfo.currentRoadName,
                    currentManeuverText = stepInfo.maneuverText,
                    nextLaneHint = stepInfo.laneHint,
                    isRightTurnNext = stepInfo.isRightTurn,
                    roadCurve = curve,
                    headingDegrees = nextHeading,
                    alertLevel = alertLevel,
                    nearestRadar = nearest,
                    upcomingRadars = upcoming,
                    averageCorridorSpeedKmh = avgCorridor,
                    corridorProgress = corridorProg,
                    overspeedDurationSec = overspeedDur,
                    alertBannerMessage = bannerMsg,
                    remainingDistanceKm = remKm,
                    maneuverDistanceM = stepInfo.maneuverDistM,
                    etaMinutes = etaMin,
                    lastToastMessage = activeToast,
                )
            }
        }
    }

    private data class StepResolution(
        val currentRoadName: String,
        val currentLimit: Int,
        val maneuverText: String,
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
        fallbackZones: List<com.example.model.SpeedZone>,
    ): StepResolution {
        if (steps.isNotEmpty()) {
            val curIdx = steps.indexOfFirst { progressM >= it.startOffsetMeters && progressM <= it.endOffsetMeters }
                .takeIf { it >= 0 } ?: 0
            val cur = steps[curIdx]
            val nextTurn = steps.getOrNull(curIdx + 1) ?: cur
            val distToTurn = (cur.endOffsetMeters - progressM).toInt().coerceAtLeast(20)

            // Look ahead for the FIRST upcoming step whose speed limit DIFFERS from current limit!
            val nextDifferent = steps.drop(curIdx + 1).firstOrNull { it.speedLimitKmh != cur.speedLimitKmh }
            val nextLimitDist = nextDifferent?.let { (it.startOffsetMeters - progressM).toInt().coerceAtLeast(20) }

            return StepResolution(
                currentRoadName = cur.roadName,
                currentLimit = cur.speedLimitKmh,
                maneuverText = nextTurn.maneuverText,
                maneuverDistM = distToTurn,
                isRightTurn = nextTurn.isRightTurn,
                laneHint = nextTurn.laneHint,
                nextLimit = nextDifferent?.speedLimitKmh,
                nextLimitDistM = nextLimitDist,
                nextLimitRoadName = nextDifferent?.roadName,
            )
        }

        // Fallback to looped speed zones
        val lp = progressM % CockpitFixtures.LOOP_DISTANCE_METERS
        val zIdx = fallbackZones.indexOfFirst { lp >= it.startMeters && lp < it.endMeters }
            .takeIf { it >= 0 } ?: 0
        val z = fallbackZones[zIdx]
        val nextZ = fallbackZones[(zIdx + 1) % fallbackZones.size]
        val distToNext = (z.endMeters - lp).toInt().coerceAtLeast(20)
        return StepResolution(
            currentRoadName = z.roadName,
            currentLimit = z.limitKmh,
            maneuverText = "Düz devam et",
            maneuverDistM = distToNext,
            isRightTurn = true,
            laneHint = 0,
            nextLimit = nextZ.limitKmh,
            nextLimitDistM = distToNext,
            nextLimitRoadName = nextZ.roadName,
        )
    }

    private fun triggerAlertFeedback(isUrgent: Boolean, spoken: String, settings: CockpitSettings) {
        if (settings.soundAlertsEnabled) voiceManager.playRadarChime(isUrgent)
        if (settings.hapticAlertsEnabled) voiceManager.vibrateAlert(isUrgent)
        if (settings.voiceAlertsEnabled) voiceManager.speak(spoken)
    }

    private fun handleGpsReading(reading: GpsReading) {
        _uiState.update { state ->
            if (state.drivingMode != DrivingMode.LIVE_GPS) return@update state
            state.copy(
                gpsActive = true,
                currentLat = reading.latitude,
                currentLon = reading.longitude,
                currentSpeedKmh = reading.speedKmh,
                headingDegrees = if (reading.bearing > 0f) reading.bearing else state.headingDegrees,
                gpsCoordinates = SpeedLocationManager.formatCoords(reading.latitude, reading.longitude),
            )
        }
    }

    // --- Navigation & Shell Actions ---

    fun selectTab(tab: CockpitTab) {
        _uiState.update { it.copy(selectedTab = tab) }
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

    fun setDrivingMode(mode: DrivingMode) {
        if (mode == DrivingMode.LIVE_GPS) {
            val started = locationManager.startUpdates()
            _uiState.update {
                it.copy(
                    drivingMode = if (started) DrivingMode.LIVE_GPS else DrivingMode.SIMULATION,
                    gpsActive = started,
                )
            }
            if (started) showToast("Canlı GPS hız ve konum takibi aktif")
        } else {
            locationManager.stopUpdates()
            _uiState.update {
                it.copy(
                    drivingMode = DrivingMode.SIMULATION,
                    gpsActive = false,
                    gpsStatusText = "Hazır",
                )
            }
            showToast("Güvenli sürüş simülasyonu aktif")
        }
    }

    fun adjustSimSpeed(deltaKmh: Float) {
        _uiState.update { state ->
            val target = (state.targetSimSpeedKmh + deltaKmh).coerceIn(0f, 180f)
            state.copy(targetSimSpeedKmh = target)
        }
    }

    fun setSimSpeed(speedKmh: Float) {
        _uiState.update { it.copy(targetSimSpeedKmh = speedKmh.coerceIn(0f, 180f)) }
    }

    // --- Turkey Geocoding & Nearest-Location Auto-Routing ---

    fun searchAndRouteNearest(query: String, openMapTab: Boolean = false) {
        val clean = query.trim()
        if (clean.isBlank()) return
        val originLat = _uiState.value.currentLat
        val originLon = _uiState.value.currentLon

        _uiState.update {
            it.copy(
                isSearchingAddress = true,
                searchStatusMessage = "Türkiye'de en yakın konum aranıyor…",
                selectedTab = if (openMapTab) CockpitTab.NAVIGATION else it.selectedTab,
            )
        }

        viewModelScope.launch {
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
                    searchStatusMessage = if (nearest.fromOnlineSearch) {
                        "En yakın konum bulundu (OpenStreetMap Türkiye)"
                    } else {
                        "En yakın konum bulundu (Türkiye veri tabanı)"
                    },
                )
            }
            routeToGeocodedPlace(nearest, announce = true)
        }
    }

    fun clearSearchResults() {
        _uiState.update {
            it.copy(
                searchResults = emptyList(),
                searchStatusMessage = null,
            )
        }
    }

    fun routeToGeocodedPlace(place: GeocodedPlace, announce: Boolean = true) {
        val dest = NavigationDestination(
            id = place.id,
            name = place.name,
            subtitle = place.subtitle,
            geoQuery = "${place.name}, ${place.subtitle}, Türkiye",
            lat = place.lat,
            lon = place.lon,
            totalDistanceKm = place.distanceKm.toFloat().coerceAtLeast(0.5f),
            etaMinutes = ((place.distanceKm / 55.0) * 60.0).toInt().coerceAtLeast(2),
            nextManeuver = "Ana yoldan devam et",
            maneuverDistanceM = 350,
            nextStreet = place.name,
            isRightTurn = place.lon >= _uiState.value.currentLon,
        )
        fetchAndApplyRoute(dest, announce = announce, zoomToRoute = true)
    }

    fun selectDestination(destination: NavigationDestination) {
        fetchAndApplyRoute(destination, announce = true, zoomToRoute = true)
    }

    private fun fetchAndApplyRoute(
        destination: NavigationDestination,
        announce: Boolean,
        zoomToRoute: Boolean,
    ) {
        val originLat = if (_uiState.value.drivingMode == DrivingMode.LIVE_GPS) {
            _uiState.value.currentLat
        } else {
            routeOriginLat
        }
        val originLon = if (_uiState.value.drivingMode == DrivingMode.LIVE_GPS) {
            _uiState.value.currentLon
        } else {
            routeOriginLon
        }
        _uiState.update {
            it.copy(
                activeDestination = destination,
                isCalculatingRoute = true,
            )
        }

        viewModelScope.launch {
            val computed = TurkeyGeoService.calculateDrivingRoute(
                originLat = originLat,
                originLon = originLon,
                destLat = destination.lat,
                destLon = destination.lon,
                destName = destination.name,
            )
            routeTotalMeters = (computed.distanceKm * 1000f).coerceAtLeast(800f)
            lastLoopProgress = 0f
            lastNextLimitAnnouncedKey = null

            val updatedDest = destination.copy(
                totalDistanceKm = computed.distanceKm,
                etaMinutes = computed.etaMinutes,
                nextManeuver = computed.nextManeuver,
                maneuverDistanceM = computed.maneuverDistanceM,
                nextStreet = computed.nextStreet,
                isRightTurn = computed.isRightTurn,
                isLiveRoute = computed.isLiveOsrm,
            )

            val alternatives = listOf(
                RouteAlternative(
                    id = "fast",
                    label = "En Hızlı",
                    durationMin = computed.etaMinutes,
                    distanceKm = computed.distanceKm,
                    radarCount = if (computed.distanceKm > 80f) 6 else 3,
                    trafficNote = if (computed.isLiveOsrm) "Gerçek rota" else "Tahmini rota",
                ),
                RouteAlternative(
                    id = "low_radar",
                    label = "Az Radar",
                    durationMin = (computed.etaMinutes * 1.14f).toInt().coerceAtLeast(computed.etaMinutes + 2),
                    distanceKm = computed.distanceKm * 1.09f,
                    radarCount = 1,
                    trafficNote = "Alternatif yol",
                ),
                RouteAlternative(
                    id = "eco",
                    label = "Ekonomik",
                    durationMin = (computed.etaMinutes * 1.2f).toInt().coerceAtLeast(computed.etaMinutes + 3),
                    distanceKm = computed.distanceKm * 0.96f,
                    radarCount = 2,
                    trafficNote = "%12 yakıt tasarrufu",
                ),
            )

            _uiState.update {
                it.copy(
                    activeDestination = updatedDest,
                    routePolyline = computed.polyline,
                    routeSteps = computed.steps,
                    routeVersion = it.routeVersion + 1,
                    roadProgressMeters = 0f,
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
                val distLabel = String.format(Locale.US, "%.1f km", computed.distanceKm)
                showToast("Rota hazır: ${updatedDest.name} ($distLabel · ${computed.etaMinutes} dk)")
                if (_uiState.value.settings.voiceAlertsEnabled) {
                    voiceManager.speak(
                        "En yakın konum ${updatedDest.name} seçildi. Mesafe $distLabel, tahmini varış ${computed.etaMinutes} dakika."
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
        showToast("${route.label} rota seçildi")
    }

    // --- Radar Actions ---

    fun reportMobileRadar() {
        val state = _uiState.value
        val aheadPos = (state.roadProgressMeters + 440f) % CockpitFixtures.LOOP_DISTANCE_METERS
        val newRadar = RadarPoint(
            id = "user_rad_${userReportCounter++}",
            title = "Kullanıcı Bildirimi · Mobil Radar",
            type = RadarType.MOBILE_RADAR,
            speedLimitKmh = state.speedLimitKmh,
            roadPositionMeters = aheadPos,
            laneOffset = if (userReportCounter % 2 == 0) 0.90f else -0.90f,
            lat = state.currentLat + 0.004 * (if (userReportCounter % 2 == 0) 1 else -1),
            lon = state.currentLon + 0.005,
            userReported = true,
        )
        radars.add(newRadar)
        _uiState.update { it.copy(radarVersion = it.radarVersion + 1) }
        showToast("Mobil radar bildirildi (440 m ileride).")
        if (state.settings.voiceAlertsEnabled) {
            voiceManager.speak("Mobil radar bildirildi ve rotaya eklendi.")
        }
    }

    fun removeUserRadar(radarId: String) {
        radars.removeAll { it.id == radarId && it.userReported }
        announcedRadarIds.remove(radarId)
        _uiState.update { it.copy(radarVersion = it.radarVersion + 1) }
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

    // --- GitHub Release Update Checker (Creator Program-compliant) ---

    fun checkForUpdates(
        repoOverride: String? = null,
        silentIfUpToDate: Boolean = false,
    ) {
        val repo = (repoOverride ?: _uiState.value.settings.githubRepo).trim()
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
        _uiState.update { it.copy(updateState = UpdateUiState.Checking) }
        viewModelScope.launch {
            val result = AppUpdateChecker.checkLatestRelease(repo)
            result.onSuccess { release ->
                if (release.isNewer) {
                    _uiState.update {
                        it.copy(
                            updateState = UpdateUiState.Available(
                                tagName = release.tagName,
                                notes = release.notes,
                                downloadUrl = release.downloadUrl,
                            )
                        )
                    }
                    AppUpdateChecker.postUpdateNotification(getApplication(), release)
                    showToast("Yeni güncelleme hazır: ${release.tagName}")
                } else {
                    _uiState.update {
                        it.copy(
                            updateState = UpdateUiState.UpToDate("v${BuildConfig.VERSION_NAME}")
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
            cmd.contains("türkiye haritası") || cmd.contains("turkiye haritasi") || cmd.contains("tüm türkiye") -> {
                selectTab(CockpitTab.NAVIGATION)
                focusTurkeyOverview()
                "Tüm Türkiye haritası açılıyor."
            }
            cmd.contains("radar bildir") || cmd.contains("report radar") -> {
                reportMobileRadar()
                "Mobil radar bildirildi ve haritaya eklendi."
            }
            cmd.contains("radar") -> {
                selectTab(CockpitTab.RADAR)
                val nearest = state.nearestRadar
                if (nearest != null) {
                    "En yakın ${nearest.radar.type.label.lowercase(tr)} ${nearest.distanceMeters} metre ileride. Limit ${nearest.radar.speedLimitKmh}."
                } else {
                    "Rotada yaklaşan radar bulunmuyor."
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
            cmd.contains("yavaşla") || cmd.contains("yavasla") -> {
                adjustSimSpeed(-20f)
                "Hız düşürülüyor."
            }
            cmd.contains("hızlan") || cmd.contains("hizlan") -> {
                adjustSimSpeed(20f)
                "Simülasyon hızı artırılıyor."
            }
            else -> {
                val cleanedQuery = rawText
                    .replace(Regex("(?i)(['’]?(e|a|ye|ya|de|da|te|ta))?\\s*(git|rota|götür|gotur|bul|yönlendir|yonlendir)$"), "")
                    .replace(Regex("(?i)^en\\s+yakın\\s+"), "")
                    .replace(Regex("(?i)^en\\s+yakin\\s+"), "")
                    .trim()
                    .ifBlank { rawText.trim() }
                searchAndRouteNearest(cleanedQuery, openMapTab = false)
                "Türkiye'de \"$cleanedQuery\" için en yakın konum aranıyor ve rota başlatılıyor."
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

    private fun showToast(message: String) {
        toastTimestampMs = SystemClock.elapsedRealtime()
        _uiState.update { it.copy(lastToastMessage = message) }
    }

    override fun onCleared() {
        super.onCleared()
        locationManager.stopUpdates()
        voiceManager.release()
    }
}
