package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.drawable.BitmapDrawable
import android.view.View
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.CockpitFixtures
import com.example.model.AlertLevel
import com.example.model.CockpitUiState
import com.example.model.RadarType
import com.example.ui.theme.CockpitTheme
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

private const val SYGIC_TILT_DEG = 52f
private const val SYGIC_SCALE_FACTOR = 0.72f
private const val SYGIC_TRANSLATION_Y_RATIO = 0.08f
private const val PUCK_BOTTOM_PADDING_DP = 112f
private const val PUCK_SIZE_DP = 82f
private const val MAX_DEAD_RECKONING_SEC = 0.55

private val CARTO_DARK_MATTER_SOURCE = XYTileSource(
    "CartoDarkMatter",
    0,
    20,
    256,
    ".png",
    arrayOf(
        "https://a.basemaps.cartocdn.com/dark_all/",
        "https://b.basemaps.cartocdn.com/dark_all/",
        "https://c.basemaps.cartocdn.com/dark_all/",
        "https://d.basemaps.cartocdn.com/dark_all/",
    ),
    "© OpenStreetMap © CARTO",
)

private val CARTO_VOYAGER_SOURCE = XYTileSource(
    "CartoVoyager",
    0,
    20,
    256,
    ".png",
    arrayOf(
        "https://a.basemaps.cartocdn.com/rastertiles/voyager/",
        "https://b.basemaps.cartocdn.com/rastertiles/voyager/",
        "https://c.basemaps.cartocdn.com/rastertiles/voyager/",
        "https://d.basemaps.cartocdn.com/rastertiles/voyager/",
    ),
    "© OpenStreetMap © CARTO",
)

/**
 * High-performance real Turkey OpenStreetMap/CARTO view supporting:
 * 1. Sygic-style 3D tilted heading-up navigation (isSygic3DMode = true) with bold high-contrast
 *    roads, a 60fps frame-synced camera smoothing loop, shortest-angle heading interpolation,
 *    bounded dead-reckoning, dynamic speed zoom, and exact forward look-ahead alignment.
 * 2. Full interactive north-up Turkey map overview (isSygic3DMode = false).
 */
@Composable
fun TurkeyMapView(
    state: CockpitUiState,
    isSygic3DMode: Boolean,
    modifier: Modifier = Modifier,
    onMapTap: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val palette = CockpitTheme.palette
    val isDark = palette.isDark
    val latestState by rememberUpdatedState(state)
    val latestOnMapTap by rememberUpdatedState(onMapTap)

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val latestViewportSize by rememberUpdatedState(viewportSize)

    val tiltDeg by animateFloatAsState(
        targetValue = if (isSygic3DMode) SYGIC_TILT_DEG else 0f,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 200f),
        label = "sygic_tilt",
    )
    val latestTiltDeg by rememberUpdatedState(tiltDeg)

    // Pre-build & cache marker drawables ONCE — zero allocations during driving ticks
    val drawables = remember(isDark) {
        val accentInt = if (isDark) AndroidColor.rgb(34, 211, 238) else AndroidColor.rgb(2, 132, 199)
        MapDrawables(
            radarAmber = createCircleBadgeDrawable(context, AndroidColor.rgb(245, 158, 11), AndroidColor.WHITE, 44, "R"),
            radarRed = createCircleBadgeDrawable(context, AndroidColor.rgb(239, 68, 68), AndroidColor.WHITE, 44, "R"),
            radarBlue = createCircleBadgeDrawable(context, AndroidColor.rgb(56, 189, 248), AndroidColor.WHITE, 44, "R"),
            destination = createDestinationPinDrawable(context),
            vehicleDot = createVehicleDotDrawable(context, accentInt),
        )
    }

    // Persistent MapView with tuned disk/memory cache, hardware layer & 3-layer glowing route ribbon
    val mapHolder = remember {
        Configuration.getInstance().apply {
            userAgentValue = "VeloDrive-TurkeyNav/1.0"
            osmdroidTileCache = File(context.cacheDir, "osmdroid_tiles").apply { mkdirs() }
            tileFileSystemCacheMaxBytes = 160L * 1024L * 1024L
            tileFileSystemCacheTrimBytes = 120L * 1024L * 1024L
            tileDownloadThreads = 6
            tileFileSystemThreads = 6
            cacheMapTileCount = 56
            load(context, context.getSharedPreferences("osmdroid_velodrive", Context.MODE_PRIVATE))
        }
        val mv = MapView(context).apply {
            setTileSource(if (isDark) CARTO_DARK_MATTER_SOURCE else CARTO_VOYAGER_SOURCE)
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            setMultiTouchControls(!isSygic3DMode)
            isTilesScaledToDpi = true
            isFlingEnabled = true
            isHorizontalMapRepetitionEnabled = false
            setBuiltInZoomControls(false)
            minZoomLevel = 5.0
            maxZoomLevel = 19.5
            setScrollableAreaLimitDouble(BoundingBox(43.5, 46.5, 34.5, 24.0))
            if (isSygic3DMode) {
                controller.setZoom(16.9)
                controller.setCenter(GeoPoint(state.currentLat, state.currentLon))
            } else {
                controller.setZoom(6.4)
                controller.setCenter(
                    GeoPoint(CockpitFixtures.TURKEY_CENTER_LAT, CockpitFixtures.TURKEY_CENTER_LON)
                )
            }
        }
        val tapOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                val cb = latestOnMapTap
                if (cb != null) {
                    cb()
                    return true
                }
                return false
            }

            override fun longPressHelper(p: GeoPoint?): Boolean = false
        })
        val bloomPoly = Polyline(mv).apply {
            outlinePaint.strokeWidth = 42f
            outlinePaint.strokeCap = Paint.Cap.ROUND
            outlinePaint.strokeJoin = Paint.Join.ROUND
            outlinePaint.isAntiAlias = true
        }
        val casingPoly = Polyline(mv).apply {
            outlinePaint.strokeWidth = 24f
            outlinePaint.strokeCap = Paint.Cap.ROUND
            outlinePaint.strokeJoin = Paint.Join.ROUND
            outlinePaint.isAntiAlias = true
        }
        val routePoly = Polyline(mv).apply {
            outlinePaint.strokeWidth = 12f
            outlinePaint.strokeCap = Paint.Cap.ROUND
            outlinePaint.strokeJoin = Paint.Join.ROUND
            outlinePaint.isAntiAlias = true
        }
        val destMarker = Marker(mv).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            icon = drawables.destination
        }
        val vehicleMarker = Marker(mv).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = drawables.vehicleDot
        }
        mv.overlays.add(tapOverlay)
        mv.overlays.add(bloomPoly)
        mv.overlays.add(casingPoly)
        mv.overlays.add(routePoly)
        mv.overlays.add(destMarker)
        mv.overlays.add(vehicleMarker)
        MapHolder(
            mapView = mv,
            bloomLine = bloomPoly,
            casingLine = casingPoly,
            mainLine = routePoly,
            destMarker = destMarker,
            vehicleMarker = vehicleMarker,
        )
    }

    var lastAppliedRouteVersion by remember { mutableIntStateOf(-1) }
    var lastAppliedRadarVersion by remember { mutableIntStateOf(-1) }
    val cameraState = remember { SmoothCameraState() }

    // Apply Sygic-style high-contrast tile source & bold glowing route ribbon colors
    LaunchedEffect(isDark) {
        val mv = mapHolder.mapView
        val desiredSource = if (isDark) CARTO_DARK_MATTER_SOURCE else CARTO_VOYAGER_SOURCE
        if (mv.tileProvider.tileSource.name() != desiredSource.name()) {
            mv.setTileSource(desiredSource)
        }
        mv.overlayManager.tilesOverlay.setColorFilter(
            if (isDark) createSygicNightRoadBoostFilter() else null
        )
        mapHolder.bloomLine.outlinePaint.color = if (isDark) {
            AndroidColor.argb(95, 34, 211, 238)
        } else {
            AndroidColor.argb(85, 2, 132, 199)
        }
        mapHolder.casingLine.outlinePaint.color = if (isDark) {
            AndroidColor.argb(245, 7, 26, 52)
        } else {
            AndroidColor.argb(230, 3, 105, 161)
        }
        mapHolder.mainLine.outlinePaint.color = if (isDark) {
            AndroidColor.rgb(118, 245, 255)
        } else {
            AndroidColor.rgb(14, 165, 233)
        }
        mapHolder.vehicleMarker.icon = drawables.vehicleDot
        mv.invalidate()
    }

    // Update polyline ONLY when route actually changes (zero per-frame rebuild!)
    LaunchedEffect(state.routeVersion, state.routePolyline, state.isNavigating) {
        if (lastAppliedRouteVersion != state.routeVersion) {
            lastAppliedRouteVersion = state.routeVersion
            if (state.isNavigating && state.routePolyline.size >= 2) {
                val geoPts = state.routePolyline.map { GeoPoint(it.lat, it.lon) }
                mapHolder.bloomLine.setPoints(geoPts)
                mapHolder.casingLine.setPoints(geoPts)
                mapHolder.mainLine.setPoints(geoPts)
                mapHolder.bloomLine.isVisible = true
                mapHolder.casingLine.isVisible = true
                mapHolder.mainLine.isVisible = true
                state.activeDestination?.let { dest ->
                    mapHolder.destMarker.position = GeoPoint(dest.lat, dest.lon)
                    mapHolder.destMarker.title = dest.name
                    mapHolder.destMarker.snippet =
                        "${dest.subtitle} · ${String.format(Locale.US, "%.1f km", state.remainingDistanceKm)}"
                    mapHolder.destMarker.isEnabled = true
                }
            } else {
                mapHolder.bloomLine.setPoints(emptyList())
                mapHolder.casingLine.setPoints(emptyList())
                mapHolder.mainLine.setPoints(emptyList())
                mapHolder.bloomLine.isVisible = false
                mapHolder.casingLine.isVisible = false
                mapHolder.mainLine.isVisible = false
                mapHolder.destMarker.isEnabled = false
            }
            mapHolder.mapView.invalidate()
        }
    }

    // Update radar markers ONLY when radar list changes (zero per-frame rebuild!)
    LaunchedEffect(state.radarVersion, state.upcomingRadars.size, isDark) {
        if (lastAppliedRadarVersion != state.radarVersion) {
            lastAppliedRadarVersion = state.radarVersion
            val mv = mapHolder.mapView
            mapHolder.radarMarkers.forEach { mv.overlays.remove(it) }
            mapHolder.radarMarkers.clear()
            state.upcomingRadars.forEach { item ->
                val icon = when (item.radar.type) {
                    RadarType.RED_LIGHT -> drawables.radarRed
                    RadarType.AVERAGE_CORRIDOR -> drawables.radarBlue
                    RadarType.FIXED_CAMERA, RadarType.MOBILE_RADAR -> drawables.radarAmber
                }
                val marker = Marker(mv).apply {
                    position = GeoPoint(item.radar.lat, item.radar.lon)
                    title = item.radar.title
                    snippet = "${item.radar.type.label} · Limit ${item.radar.speedLimitKmh} km/s"
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    this.icon = icon
                }
                mapHolder.radarMarkers.add(marker)
                // Insert under destination & vehicle markers (after tapOverlay, bloom, casing, main polylines)
                mv.overlays.add(4, marker)
            }
            mv.invalidate()
        }
    }

    // 60 FPS frame-synced camera smoothing loop for Sygic 3D driving mode
    // Zero Compose recomposition per frame — mutates MapView directly!
    LaunchedEffect(isSygic3DMode) {
        val mv = mapHolder.mapView
        if (!isSygic3DMode) {
            mv.setMultiTouchControls(true)
            mv.mapOrientation = 0f
            mapHolder.vehicleMarker.setEnabled(true)
            mv.invalidate()
            return@LaunchedEffect
        }

        mv.setMultiTouchControls(false)
        mapHolder.vehicleMarker.setEnabled(false)

        val initial = latestState
        cameraState.lat = initial.currentLat
        cameraState.lon = initial.currentLon
        cameraState.heading = initial.headingDegrees
        cameraState.zoom = targetZoomForSpeed(initial.currentSpeedKmh)
        cameraState.lastTargetLat = initial.currentLat
        cameraState.lastTargetLon = initial.currentLon
        cameraState.lastTargetChangeNs = 0L
        cameraState.lastFrameNs = 0L
        cameraState.forceApply = true

        val reusableCenter = GeoPoint(initial.currentLat, initial.currentLon)
        val reusableVehicle = GeoPoint(initial.currentLat, initial.currentLon)

        while (true) {
            withFrameNanos { frameNs ->
                val s = latestState
                val prevFrameNs = cameraState.lastFrameNs
                cameraState.lastFrameNs = frameNs
                val dt = if (prevFrameNs == 0L) {
                    1.0 / 60.0
                } else {
                    ((frameNs - prevFrameNs) / 1_000_000_000.0).coerceIn(0.001, 0.05)
                }

                // Track when the underlying GPS coordinate actually updated for bounded dead-reckoning
                if (abs(s.currentLat - cameraState.lastTargetLat) > 1e-7 ||
                    abs(s.currentLon - cameraState.lastTargetLon) > 1e-7
                ) {
                    cameraState.lastTargetLat = s.currentLat
                    cameraState.lastTargetLon = s.currentLon
                    cameraState.lastTargetChangeNs = frameNs
                }

                val ageSec = if (cameraState.lastTargetChangeNs == 0L) {
                    MAX_DEAD_RECKONING_SEC
                } else {
                    ((frameNs - cameraState.lastTargetChangeNs) / 1_000_000_000.0)
                        .coerceIn(0.0, MAX_DEAD_RECKONING_SEC)
                }

                // Bounded forward dead-reckoning between GPS fixes when moving smoothly along road
                var targetLat = s.currentLat
                var targetLon = s.currentLon
                val speedMs = s.currentSpeedKmh / 3.6
                if (s.hasLocationFix && s.currentSpeedKmh >= 8f && ageSec > 0.01 && ageSec < MAX_DEAD_RECKONING_SEC) {
                    val drMeters = (speedMs * ageSec * 0.72).coerceAtMost(14.0)
                    val hRad = Math.toRadians(s.headingDegrees.toDouble())
                    val dLat = (drMeters * cos(hRad)) / 111_320.0
                    val cosLat = cos(Math.toRadians(targetLat)).coerceAtLeast(0.2)
                    val dLon = (drMeters * sin(hRad)) / (111_320.0 * cosLat)
                    targetLat += dLat
                    targetLon += dLon
                }

                // If user jumped far away (e.g. first GPS fix or recenter), snap immediately
                val jumpDeg = abs(targetLat - cameraState.lat) + abs(targetLon - cameraState.lon)
                if (jumpDeg > 0.015) {
                    cameraState.lat = targetLat
                    cameraState.lon = targetLon
                    cameraState.heading = s.headingDegrees
                    cameraState.forceApply = true
                } else {
                    val posAlpha = 1.0 - exp(-dt * 10.5)
                    cameraState.lat += (targetLat - cameraState.lat) * posAlpha
                    cameraState.lon += (targetLon - cameraState.lon) * posAlpha

                    val headingAlpha = (1.0 - exp(-dt * 11.5)).toFloat()
                    val deltaHeading = shortestAngleDelta(cameraState.heading, s.headingDegrees)
                    cameraState.heading = normalizeHeading(cameraState.heading + deltaHeading * headingAlpha)
                }

                val targetZoom = targetZoomForSpeed(s.currentSpeedKmh)
                val zoomAlpha = 1.0 - exp(-dt * 3.8)
                cameraState.zoom += (targetZoom - cameraState.zoom) * zoomAlpha

                // Compute exact forward look-ahead distance so the bottom-anchored Sygic arrow sits
                // dead-center on the actual road & route ribbon across every screen size & zoom
                val vp = latestViewportSize
                val activeTilt = latestTiltDeg
                val forwardMeters = if (vp.height > 0 && activeTilt > 1f) {
                    computeLookAheadMeters(
                        viewportHeightPx = vp.height.toFloat(),
                        density = density,
                        tiltDeg = activeTilt,
                        lat = cameraState.lat,
                        zoom = cameraState.zoom,
                        mapView = mv,
                    )
                } else {
                    0.0
                }

                val hRad = Math.toRadians(cameraState.heading.toDouble())
                val cosLat = cos(Math.toRadians(cameraState.lat)).coerceAtLeast(0.2)
                val centerLat = cameraState.lat + (forwardMeters * cos(hRad)) / 111_320.0
                val centerLon = cameraState.lon + (forwardMeters * sin(hRad)) / (111_320.0 * cosLat)

                val posChanged = abs(centerLat - cameraState.lastAppliedLat) > 1e-6 ||
                    abs(centerLon - cameraState.lastAppliedLon) > 1e-6
                val headingChanged = abs(shortestAngleDelta(cameraState.lastAppliedHeading, cameraState.heading)) > 0.14f
                val zoomChanged = abs(cameraState.zoom - cameraState.lastAppliedZoom) > 0.004

                if (cameraState.forceApply || posChanged || headingChanged || zoomChanged) {
                    cameraState.forceApply = false
                    cameraState.lastAppliedLat = centerLat
                    cameraState.lastAppliedLon = centerLon
                    cameraState.lastAppliedHeading = cameraState.heading
                    cameraState.lastAppliedZoom = cameraState.zoom

                    reusableVehicle.setCoords(cameraState.lat, cameraState.lon)
                    mapHolder.vehicleMarker.position = reusableVehicle

                    if (zoomChanged || mv.zoomLevelDouble < 14.5) {
                        mv.controller.setZoom(cameraState.zoom)
                    }
                    mv.mapOrientation = -cameraState.heading
                    reusableCenter.setCoords(centerLat, centerLon)
                    mv.controller.setCenter(reusableCenter)
                    mv.invalidate()
                }
            }
        }
    }

    // Keep 2D overview vehicle marker synced without disturbing user pan/zoom
    LaunchedEffect(state.currentLat, state.currentLon, isSygic3DMode) {
        if (!isSygic3DMode) {
            mapHolder.vehicleMarker.position = GeoPoint(state.currentLat, state.currentLon)
            mapHolder.vehicleMarker.setEnabled(true)
            mapHolder.mapView.invalidate()
        }
    }

    // Overview Turkey trigger (map tab)
    LaunchedEffect(state.mapFocusTurkeyVersion) {
        if (!isSygic3DMode && state.mapFocusTurkeyVersion > 0) {
            mapHolder.mapView.mapOrientation = 0f
            mapHolder.mapView.controller.animateTo(
                GeoPoint(CockpitFixtures.TURKEY_CENTER_LAT, CockpitFixtures.TURKEY_CENTER_LON),
                6.3,
                650L,
            )
        }
    }

    // Recenter on vehicle trigger (both 3D & 2D)
    LaunchedEffect(state.mapRecenterVehicleVersion) {
        if (state.mapRecenterVehicleVersion > 0) {
            if (isSygic3DMode) {
                cameraState.lat = state.currentLat
                cameraState.lon = state.currentLon
                cameraState.heading = state.headingDegrees
                cameraState.zoom = targetZoomForSpeed(state.currentSpeedKmh)
                cameraState.forceApply = true
            } else {
                mapHolder.mapView.controller.animateTo(
                    GeoPoint(state.currentLat, state.currentLon),
                    14.8,
                    500L,
                )
            }
        }
    }

    // Zoom to route bounding box when a new address is found (map tab)
    LaunchedEffect(state.mapActionVersion) {
        if (!isSygic3DMode && state.mapActionVersion > 0) {
            val pts = state.routePolyline.map { GeoPoint(it.lat, it.lon) }
            if (pts.size >= 2) {
                runCatching {
                    mapHolder.mapView.zoomToBoundingBox(BoundingBox.fromGeoPointsSafe(pts), true, 120)
                }.onFailure {
                    mapHolder.mapView.controller.animateTo(pts.last(), 13.0, 550L)
                }
            }
        }
    }

    DisposableEffect(mapHolder.mapView) {
        mapHolder.mapView.onResume()
        onDispose {
            mapHolder.mapView.onPause()
            mapHolder.mapView.onDetach()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { viewportSize = it },
    ) {
        // Real hardware-tilted OSMDroid Turkey MapView
        AndroidView(
            factory = { mapHolder.mapView },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (isSygic3DMode || tiltDeg > 0.5f) {
                        cameraDistance = 16f * density
                        rotationX = tiltDeg
                        val scale = 1f + (tiltDeg / SYGIC_TILT_DEG) * SYGIC_SCALE_FACTOR
                        scaleX = scale
                        scaleY = scale
                        translationY = -(tiltDeg / SYGIC_TILT_DEG) * size.height * SYGIC_TRANSLATION_Y_RATIO
                    }
                },
        )

        if (isSygic3DMode) {
            // Top atmospheric horizon fog gradient for natural 3D depth
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(215.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                palette.skyTop.copy(alpha = 0.96f),
                                palette.skyHorizon.copy(alpha = 0.64f),
                                palette.skyHorizon.copy(alpha = 0.22f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )

            // Subtle bottom dashboard vignette so speedometer & limit badges pop cleanly at night
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(155.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                (if (isDark) Color(0xFF040812) else palette.skyHorizon).copy(alpha = if (isDark) 0.42f else 0.22f),
                                (if (isDark) Color(0xFF03060E) else palette.skyTop).copy(alpha = if (isDark) 0.72f else 0.38f),
                            ),
                        ),
                    ),
            )

            // Sleek animated 3D navigation arrow puck with sonar ripples & velocity glow
            val arrowColor = when (state.alertLevel) {
                AlertLevel.OVERSPEED -> palette.alertAccent
                AlertLevel.APPROACHING_RADAR -> palette.cautionAccent
                AlertLevel.NORMAL -> palette.navRibbon
            }
            Sygic3DArrowPuck(
                accentColor = arrowColor,
                speedKmh = state.currentSpeedKmh,
                alertLevel = state.alertLevel,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = PUCK_BOTTOM_PADDING_DP.dp)
                    .size(PUCK_SIZE_DP.dp),
            )
        }
    }
}

/**
 * Sleek automotive 3D chevron vehicle marker with dual animated sonar radar pulse rings,
 * velocity-reactive tail thruster glow, contact shadow, and metallic beveled wings.
 */
@Composable
private fun Sygic3DArrowPuck(
    accentColor: Color,
    speedKmh: Float,
    alertLevel: AlertLevel,
    modifier: Modifier = Modifier,
) {
    val speedFactor = (speedKmh / 120f).coerceIn(0f, 1f)
    val pulseDuration = when (alertLevel) {
        AlertLevel.OVERSPEED -> 950
        AlertLevel.APPROACHING_RADAR -> 1300
        AlertLevel.NORMAL -> 1950
    }

    val infinite = rememberInfiniteTransition(label = "puck_effects")
    val sonarPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = pulseDuration, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "sonar_phase",
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.53f

        // 1. Dual concentric expanding sonar/radar pulse rings
        listOf(sonarPhase, (sonarPhase + 0.5f) % 1f).forEach { phase ->
            val ringRadius = w * (0.20f + phase * 0.30f)
            val ringAlpha = (1f - phase) * (0.48f + speedFactor * 0.16f)
            drawOval(
                color = accentColor.copy(alpha = ringAlpha),
                topLeft = Offset(cx - ringRadius, cy - ringRadius * 0.62f),
                size = Size(ringRadius * 2f, ringRadius * 1.24f),
                style = Stroke(width = 2.4f),
            )
        }

        // 2. Soft ambient ground glow pool
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.42f + speedFactor * 0.18f),
                    accentColor.copy(alpha = 0.12f),
                    Color.Transparent,
                ),
                center = Offset(cx, cy),
                radius = w * 0.48f,
            ),
            radius = w * 0.48f,
            center = Offset(cx, cy),
        )

        // 3. Velocity-reactive tail thruster glow beneath chevron
        val trailLength = h * (0.14f + speedFactor * 0.18f)
        drawOval(
            brush = Brush.verticalGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.58f + speedFactor * 0.28f),
                    accentColor.copy(alpha = 0.16f),
                    Color.Transparent,
                ),
                startY = cy + h * 0.06f,
                endY = cy + h * 0.10f + trailLength,
            ),
            topLeft = Offset(cx - w * 0.15f, cy + h * 0.06f),
            size = Size(w * 0.30f, trailLength),
        )

        // 4. Crisp ground contact shadow
        drawOval(
            color = Color.Black.copy(alpha = 0.56f),
            topLeft = Offset(cx - w * 0.28f, cy + h * 0.07f),
            size = Size(w * 0.56f, h * 0.24f),
        )

        // 5. Left metallic wing of 3D arrow (cool luminous white-silver gradient)
        val leftWing = Path().apply {
            moveTo(cx, cy - h * 0.31f)
            lineTo(cx - w * 0.25f, cy + h * 0.22f)
            lineTo(cx, cy + h * 0.10f)
            close()
        }
        drawPath(
            path = leftWing,
            brush = Brush.linearGradient(
                colors = listOf(Color.White, Color(0xFFD5E4F7)),
                start = Offset(cx, cy - h * 0.31f),
                end = Offset(cx - w * 0.25f, cy + h * 0.22f),
            ),
        )

        // 6. Right shaded wing for crisp beveled 3D depth
        val rightWing = Path().apply {
            moveTo(cx, cy - h * 0.31f)
            lineTo(cx + w * 0.25f, cy + h * 0.22f)
            lineTo(cx, cy + h * 0.10f)
            close()
        }
        drawPath(
            path = rightWing,
            brush = Brush.linearGradient(
                colors = listOf(accentColor.copy(alpha = 0.95f), accentColor.copy(alpha = 0.72f)),
                start = Offset(cx, cy - h * 0.31f),
                end = Offset(cx + w * 0.25f, cy + h * 0.22f),
            ),
        )

        // 7. Outer precision rim highlight
        val outline = Path().apply {
            moveTo(cx, cy - h * 0.31f)
            lineTo(cx + w * 0.25f, cy + h * 0.22f)
            lineTo(cx, cy + h * 0.10f)
            lineTo(cx - w * 0.25f, cy + h * 0.22f)
            close()
        }
        drawPath(
            outline,
            color = Color.White.copy(alpha = 0.94f),
            style = Stroke(width = 2.8f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        // 8. Center spine specular glint
        drawLine(
            color = Color.White.copy(alpha = 0.95f),
            start = Offset(cx, cy - h * 0.30f),
            end = Offset(cx, cy + h * 0.09f),
            strokeWidth = 2.2f,
            cap = StrokeCap.Round,
        )

        // 9. Luminous nose tip dot
        drawCircle(
            color = Color.White,
            radius = w * 0.036f,
            center = Offset(cx, cy - h * 0.29f),
        )
    }
}

private class SmoothCameraState {
    var lat: Double = 0.0
    var lon: Double = 0.0
    var heading: Float = 0f
    var zoom: Double = 16.7
    var lastTargetLat: Double = 0.0
    var lastTargetLon: Double = 0.0
    var lastTargetChangeNs: Long = 0L
    var lastFrameNs: Long = 0L
    var lastAppliedLat: Double = Double.NaN
    var lastAppliedLon: Double = Double.NaN
    var lastAppliedHeading: Float = Float.NaN
    var lastAppliedZoom: Double = Double.NaN
    var forceApply: Boolean = true
}

private fun targetZoomForSpeed(speedKmh: Float): Double = when {
    speedKmh < 25f -> 17.3
    speedKmh < 65f -> 16.7
    speedKmh < 100f -> 15.9
    else -> 15.2
}

private fun shortestAngleDelta(fromDeg: Float, toDeg: Float): Float =
    ((toDeg - fromDeg + 540f) % 360f) - 180f

private fun normalizeHeading(deg: Float): Float = ((deg % 360f) + 360f) % 360f

/**
 * Inverts the Compose graphicsLayer perspective transform (rotationX + scale + translationY)
 * to calculate how many meters ahead of the vehicle the MapView center must sit so that the
 * bottom-anchored 3D arrow puck stays directly aligned on the real road and route ribbon.
 */
private fun computeLookAheadMeters(
    viewportHeightPx: Float,
    density: Float,
    tiltDeg: Float,
    lat: Double,
    zoom: Double,
    mapView: MapView,
): Double {
    val tiltRatio = (tiltDeg / SYGIC_TILT_DEG).coerceIn(0f, 1f)
    val scale = 1f + tiltRatio * SYGIC_SCALE_FACTOR
    val translationYPx = -tiltRatio * viewportHeightPx * SYGIC_TRANSLATION_Y_RATIO
    val puckCenterFromBottomPx = (PUCK_BOTTOM_PADDING_DP + PUCK_SIZE_DP * 0.47f) * density
    val puckScreenYPx = viewportHeightPx - puckCenterFromBottomPx
    val cy = viewportHeightPx * 0.5f
    val yRelPx = puckScreenYPx - (cy + translationYPx)
    if (yRelPx <= 0f) return 0.0

    val theta = Math.toRadians(tiltDeg.toDouble())
    val cosT = cos(theta)
    val sinT = sin(theta)
    // Android RenderNode scales graphicsLayer.cameraDistance by 72 dpi
    val camDistPx = (16f * density * 72f).toDouble()
    val denom = cosT * camDistPx + yRelPx * sinT
    if (denom <= 1.0) return 0.0
    val y1Px = (yRelPx * camDistPx) / denom
    val yLocalMapPx = (y1Px / scale).coerceIn(0.0, viewportHeightPx * 0.65)

    val projPxPer100m = runCatching { mapView.projection?.metersToPixels(100f) ?: 0f }.getOrDefault(0f)
    val metersPerPx = if (projPxPer100m > 1f) {
        100.0 / projPxPer100m.toDouble()
    } else {
        (156_543.03392 * cos(Math.toRadians(lat))) / 2.0.pow(zoom)
    }
    return (yLocalMapPx * metersPerPx).coerceIn(0.0, 420.0)
}

private class MapHolder(
    val mapView: MapView,
    val bloomLine: Polyline,
    val casingLine: Polyline,
    val mainLine: Polyline,
    val destMarker: Marker,
    val vehicleMarker: Marker,
    val radarMarkers: MutableList<Marker> = mutableListOf(),
)

private class MapDrawables(
    val radarAmber: BitmapDrawable,
    val radarRed: BitmapDrawable,
    val radarBlue: BitmapDrawable,
    val destination: BitmapDrawable,
    val vehicleDot: BitmapDrawable,
)

private fun createCircleBadgeDrawable(
    context: Context,
    bgColor: Int,
    textColor: Int,
    sizePx: Int,
    label: String,
): BitmapDrawable {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val r = sizePx / 2f
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE }
    canvas.drawCircle(r, r, r, borderPaint)
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
    canvas.drawCircle(r, r, r * 0.84f, fillPaint)
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = textColor
        textSize = sizePx * 0.48f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    val yOffset = (textPaint.descent() + textPaint.ascent()) / 2f
    canvas.drawText(label, r, r - yOffset, textPaint)
    return BitmapDrawable(context.resources, bmp)
}

private fun createDestinationPinDrawable(context: Context): BitmapDrawable {
    val sizeW = 54
    val sizeH = 68
    val bmp = Bitmap.createBitmap(sizeW, sizeH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val cx = sizeW / 2f
    val pinPath = AndroidPath().apply {
        moveTo(cx, sizeH.toFloat() - 2f)
        cubicTo(cx - 12f, sizeH * 0.68f, 4f, sizeH * 0.48f, 4f, sizeW * 0.48f)
        arcTo(4f, 4f, sizeW - 4f, sizeW - 4f, 180f, 180f, false)
        cubicTo(sizeW - 4f, sizeH * 0.48f, cx + 12f, sizeH * 0.68f, cx, sizeH.toFloat() - 2f)
        close()
    }
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.rgb(239, 68, 68) }
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    canvas.drawPath(pinPath, fill)
    canvas.drawPath(pinPath, stroke)
    val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE }
    canvas.drawCircle(cx, sizeW * 0.48f, 8f, inner)
    return BitmapDrawable(context.resources, bmp)
}

private fun createVehicleDotDrawable(context: Context, accentColor: Int): BitmapDrawable {
    val sizePx = 56
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val r = sizePx / 2f
    val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(
            110,
            AndroidColor.red(accentColor),
            AndroidColor.green(accentColor),
            AndroidColor.blue(accentColor),
        )
    }
    canvas.drawCircle(r, r, r, halo)
    val outer = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE }
    canvas.drawCircle(r, r, r * 0.56f, outer)
    val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
    canvas.drawCircle(r, r, r * 0.42f, inner)
    return BitmapDrawable(context.resources, bmp)
}

/**
 * Sygic-style road-boost filter for CartoDB Dark Matter tiles:
 * Keeps land/blocks calm deep midnight-navy while dramatically lifting streets, boulevards,
 * highways, and labels into bright, unmistakable blue-silver tones with zero glare.
 */
private fun createSygicNightRoadBoostFilter(): ColorMatrixColorFilter {
    return ColorMatrixColorFilter(
        ColorMatrix(
            floatArrayOf(
                1.48f, 0f, 0f, 0f, -12f,
                0f, 1.62f, 0f, 0f, -8f,
                0f, 0f, 1.98f, 0f, 6f,
                0f, 0f, 0f, 1f, 0f,
            )
        )
    )
}
