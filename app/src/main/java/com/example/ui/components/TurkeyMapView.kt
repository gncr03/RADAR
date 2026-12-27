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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.CockpitFixtures
import com.example.model.AlertLevel
import com.example.model.CockpitUiState
import com.example.model.RadarType
import com.example.ui.theme.CockpitTheme
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import java.io.File
import java.util.Locale

/**
 * High-performance real Turkey OpenStreetMap view supporting:
 * 1. Sygic-style 3D tilted heading-up navigation (isSygic3DMode = true) over real streets
 * 2. Full interactive north-up Turkey map overview (isSygic3DMode = false)
 *
 * Uses persistent cached overlays and cached bitmaps (NO overlays.clear() per frame)
 * so rendering stays completely smooth without GC churn or freezes.
 */
@Composable
fun TurkeyMapView(
    state: CockpitUiState,
    isSygic3DMode: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val palette = CockpitTheme.palette
    val isDark = palette.isDark

    val tiltDeg by animateFloatAsState(
        targetValue = if (isSygic3DMode) 52f else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 180f),
        label = "sygic_tilt",
    )

    // Pre-build & cache marker drawables ONCE — zero allocations during driving ticks
    val drawables = remember(isDark) {
        val accentInt = if (isDark) AndroidColor.rgb(34, 211, 238) else AndroidColor.rgb(2, 132, 199)
        MapDrawables(
            radarAmber = createCircleBadgeDrawable(context, AndroidColor.rgb(245, 158, 11), AndroidColor.WHITE, 42, "R"),
            radarRed = createCircleBadgeDrawable(context, AndroidColor.rgb(239, 68, 68), AndroidColor.WHITE, 42, "R"),
            radarBlue = createCircleBadgeDrawable(context, AndroidColor.rgb(56, 189, 248), AndroidColor.WHITE, 42, "R"),
            destination = createDestinationPinDrawable(context),
            vehicleDot = createVehicleDotDrawable(context, accentInt),
        )
    }

    // Persistent MapView with tuned disk cache & download threads for smooth scrolling
    val mapHolder = remember {
        Configuration.getInstance().apply {
            userAgentValue = "VeloDrive-TurkeyNav/1.0"
            osmdroidTileCache = File(context.cacheDir, "osmdroid_tiles").apply { mkdirs() }
            tileFileSystemCacheMaxBytes = 128L * 1024L * 1024L
            tileFileSystemCacheTrimBytes = 96L * 1024L * 1024L
            tileDownloadThreads = 4
            tileFileSystemThreads = 4
            load(context, context.getSharedPreferences("osmdroid_velodrive", Context.MODE_PRIVATE))
        }
        val mv = MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(!isSygic3DMode)
            isTilesScaledToDpi = true
            setBuiltInZoomControls(false)
            minZoomLevel = 5.0
            maxZoomLevel = 19.5
            setScrollableAreaLimitDouble(BoundingBox(43.5, 46.5, 34.5, 24.0))
            if (isSygic3DMode) {
                controller.setZoom(16.6)
                controller.setCenter(GeoPoint(state.currentLat, state.currentLon))
            } else {
                controller.setZoom(6.4)
                controller.setCenter(
                    GeoPoint(CockpitFixtures.TURKEY_CENTER_LAT, CockpitFixtures.TURKEY_CENTER_LON)
                )
            }
        }
        val glowPoly = Polyline(mv).apply {
            outlinePaint.strokeWidth = 28f
            outlinePaint.strokeCap = Paint.Cap.ROUND
            outlinePaint.strokeJoin = Paint.Join.ROUND
        }
        val routePoly = Polyline(mv).apply {
            outlinePaint.strokeWidth = 14f
            outlinePaint.strokeCap = Paint.Cap.ROUND
            outlinePaint.strokeJoin = Paint.Join.ROUND
        }
        val destMarker = Marker(mv).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            icon = drawables.destination
        }
        val vehicleMarker = Marker(mv).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = drawables.vehicleDot
        }
        mv.overlays.add(glowPoly)
        mv.overlays.add(routePoly)
        mv.overlays.add(destMarker)
        mv.overlays.add(vehicleMarker)
        MapHolder(
            mapView = mv,
            glowLine = glowPoly,
            mainLine = routePoly,
            destMarker = destMarker,
            vehicleMarker = vehicleMarker,
        )
    }

    var lastAppliedRouteVersion by remember { mutableIntStateOf(-1) }
    var lastAppliedRadarVersion by remember { mutableIntStateOf(-1) }

    // Apply sleek automotive dark-slate color filter (no harsh neon purple parks) & route theme
    LaunchedEffect(isDark) {
        val mv = mapHolder.mapView
        mv.overlayManager.tilesOverlay.setColorFilter(
            if (isDark) createAutomotiveDarkMapFilter() else null
        )
        mapHolder.glowLine.outlinePaint.color = if (isDark) {
            AndroidColor.argb(120, 34, 211, 238)
        } else {
            AndroidColor.argb(115, 2, 132, 199)
        }
        mapHolder.mainLine.outlinePaint.color = if (isDark) {
            AndroidColor.rgb(34, 211, 238)
        } else {
            AndroidColor.rgb(2, 132, 199)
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
                mapHolder.glowLine.setPoints(geoPts)
                mapHolder.mainLine.setPoints(geoPts)
                mapHolder.glowLine.isVisible = true
                mapHolder.mainLine.isVisible = true
                state.activeDestination?.let { dest ->
                    mapHolder.destMarker.position = GeoPoint(dest.lat, dest.lon)
                    mapHolder.destMarker.title = dest.name
                    mapHolder.destMarker.snippet =
                        "${dest.subtitle} · ${String.format(Locale.US, "%.1f km", state.remainingDistanceKm)}"
                    mapHolder.destMarker.isEnabled = true
                }
            } else {
                mapHolder.glowLine.setPoints(emptyList())
                mapHolder.mainLine.setPoints(emptyList())
                mapHolder.glowLine.isVisible = false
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
                // Insert under destination & vehicle markers
                mv.overlays.add(2, marker)
            }
            mv.invalidate()
        }
    }

    // Smoothly track vehicle on the real map in Sygic 3D mode (NO animateTo churn!)
    LaunchedEffect(state.currentLat, state.currentLon, state.headingDegrees, isSygic3DMode) {
        val mv = mapHolder.mapView
        val pt = GeoPoint(state.currentLat, state.currentLon)
        mapHolder.vehicleMarker.position = pt
        mapHolder.vehicleMarker.setEnabled(!isSygic3DMode) // 3D mode draws crisp centered Sygic chevron
        if (isSygic3DMode) {
            mv.setMultiTouchControls(false)
            if (mv.zoomLevelDouble < 15.5) mv.controller.setZoom(16.6)
            mv.mapOrientation = -state.headingDegrees
            mv.controller.setCenter(pt)
        } else {
            mv.setMultiTouchControls(true)
            mv.mapOrientation = 0f
        }
        mv.invalidate()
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

    // Recenter on vehicle trigger (map tab)
    LaunchedEffect(state.mapRecenterVehicleVersion) {
        if (!isSygic3DMode && state.mapRecenterVehicleVersion > 0) {
            mapHolder.mapView.controller.animateTo(
                GeoPoint(state.currentLat, state.currentLon),
                14.5,
                550L,
            )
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

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        // Real hardware-tilted OSMDroid Turkey MapView!
        AndroidView(
            factory = { mapHolder.mapView },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (isSygic3DMode || tiltDeg > 0.5f) {
                        cameraDistance = 16f * density
                        rotationX = tiltDeg
                        val scale = 1f + (tiltDeg / 52f) * 0.72f
                        scaleX = scale
                        scaleY = scale
                        translationY = -(tiltDeg / 52f) * size.height * 0.08f
                    }
                },
        )

        // Sygic-style atmospheric sky/horizon fog gradient for natural 3D depth
        if (isSygic3DMode) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                palette.skyTop.copy(alpha = 0.94f),
                                palette.skyHorizon.copy(alpha = 0.68f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )

            // Crisp floating Sygic 3D navigation arrow puck centered on the real road
            val arrowColor = when (state.alertLevel) {
                AlertLevel.OVERSPEED -> palette.alertAccent
                AlertLevel.APPROACHING_RADAR -> palette.cautionAccent
                AlertLevel.NORMAL -> palette.navRibbon
            }
            Sygic3DArrowPuck(
                accentColor = arrowColor,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 112.dp)
                    .size(72.dp),
            )
        }
    }
}

/**
 * Crisp Sygic-style 3D navigation chevron vehicle marker with contact shadow & glow halo.
 */
@Composable
private fun Sygic3DArrowPuck(
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.54f

        // Outer ambient pulse halo
        drawCircle(
            color = accentColor.copy(alpha = 0.28f),
            radius = w * 0.46f,
            center = Offset(cx, cy),
        )
        // Ground contact shadow
        drawOval(
            color = Color.Black.copy(alpha = 0.48f),
            topLeft = Offset(cx - w * 0.30f, cy + h * 0.06f),
            size = androidx.compose.ui.geometry.Size(w * 0.60f, h * 0.28f),
        )
        // Left metallic wing of 3D arrow
        val leftWing = Path().apply {
            moveTo(cx, cy - h * 0.34f)
            lineTo(cx - w * 0.28f, cy + h * 0.24f)
            lineTo(cx, cy + h * 0.11f)
            close()
        }
        drawPath(leftWing, color = Color.White)

        // Right shaded wing for crisp 3D bevel effect
        val rightWing = Path().apply {
            moveTo(cx, cy - h * 0.34f)
            lineTo(cx + w * 0.28f, cy + h * 0.24f)
            lineTo(cx, cy + h * 0.11f)
            close()
        }
        drawPath(rightWing, color = accentColor)

        val outline = Path().apply {
            moveTo(cx, cy - h * 0.34f)
            lineTo(cx + w * 0.28f, cy + h * 0.24f)
            lineTo(cx, cy + h * 0.11f)
            lineTo(cx - w * 0.28f, cy + h * 0.24f)
            close()
        }
        drawPath(
            outline,
            color = Color.White.copy(alpha = 0.9f),
            style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

private class MapHolder(
    val mapView: MapView,
    val glowLine: Polyline,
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
            95,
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
 * Custom desaturated automotive night-mode color matrix: inverts brightness,
 * tames bright greens/pinks into calm dark charcoal-slate, and shifts slightly cool blue.
 */
private fun createAutomotiveDarkMapFilter(): ColorMatrixColorFilter {
    val invert = ColorMatrix(
        floatArrayOf(
            -0.82f, 0f, 0f, 0f, 215f,
            0f, -0.82f, 0f, 0f, 222f,
            0f, 0f, -0.78f, 0f, 236f,
            0f, 0f, 0f, 1f, 0f,
        )
    )
    val desaturate = ColorMatrix().apply { setSaturation(0.28f) }
    invert.postConcat(desaturate)
    return ColorMatrixColorFilter(invert)
}

