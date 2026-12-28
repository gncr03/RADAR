package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAlert
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.LocalParking
import androidx.compose.material.icons.rounded.LocalPharmacy
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.RoundaboutRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TurnLeft
import androidx.compose.material.icons.rounded.TurnRight
import androidx.compose.material.icons.rounded.TurnSharpLeft
import androidx.compose.material.icons.rounded.TurnSharpRight
import androidx.compose.material.icons.rounded.TurnSlightLeft
import androidx.compose.material.icons.rounded.TurnSlightRight
import androidx.compose.material.icons.rounded.UTurnLeft
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CockpitFixtures
import com.example.model.CameraMode
import com.example.model.CockpitUiState
import com.example.model.GpsStatus
import com.example.service.TurkeyGeoService
import com.example.ui.components.CurrentRoadBadge
import com.example.ui.components.HighwayGantryBanner
import com.example.ui.components.NextSpeedLimitBadge
import com.example.ui.components.OverspeedEdgeGlow
import com.example.ui.components.RadarAlertBanner
import com.example.ui.components.SpeedLimitSign3D
import com.example.ui.components.Speedometer3DGauge
import com.example.ui.components.TripTelemetryPanel
import com.example.ui.components.TurkeyMapView
import com.example.ui.theme.CockpitTheme
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily
import java.util.Locale

@Composable
fun CockpitHomeScreen(
    state: CockpitUiState,
    isControlsVisible: Boolean,
    onToggleControls: () -> Unit,
    onToggleCameraMode: () -> Unit,
    onReportRadar: () -> Unit,
    onOpenTurkeyMap: () -> Unit,
    onOpenSearch: () -> Unit,
    onQuickPoiSearch: (String, String) -> Unit,
    onStopNavigation: () -> Unit,
    onRequestLocationAction: () -> Unit,
    onRecenterVehicle: () -> Unit,
    topChromePadding: Dp = 0.dp,
    bottomChromePadding: Dp = 0.dp,
    startChromePadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val palette = CockpitTheme.palette
    val is3D = state.settings.cameraMode == CameraMode.PERSPECTIVE_3D
    val showRoadStrip = state.currentRoadName.isNotBlank() || state.isNavigating

    // Smoothly glide gauges & gantry toward screen edges when system/app bars hide
    val animatedTopChrome by animateDpAsState(targetValue = topChromePadding, label = "top_chrome")
    val animatedBottomChrome by animateDpAsState(targetValue = bottomChromePadding, label = "bottom_chrome")
    val animatedStartChrome by animateDpAsState(targetValue = startChromePadding, label = "start_chrome")

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 640.dp
        val speedGaugeSize by animateDpAsState(
            targetValue = when {
                isWide && !isControlsVisible -> 132.dp
                isWide -> 124.dp
                !isControlsVisible -> 114.dp
                else -> 98.dp
            },
            label = "speed_gauge_size",
        )
        val limitSignSize by animateDpAsState(
            targetValue = when {
                isWide && !isControlsVisible -> 106.dp
                isWide -> 98.dp
                !isControlsVisible -> 96.dp
                else -> 90.dp
            },
            label = "limit_sign_size",
        )

        // 1. Real Turkey high-contrast Sygic-style 3D driving map (tap toggles ALL HUD controls & bars)
        TurkeyMapView(
            state = state,
            isSygic3DMode = is3D,
            onMapTap = onToggleControls,
            modifier = Modifier.fillMaxSize(),
        )

        // 2. Overspeed full-edge crimson vignette
        OverspeedEdgeGlow(isOverspeed = state.isOverspeed)

        // 3. Top HUD: Turkish green gantry (when navigating) OR toggleable standby card,
        //    plus always-visible TOP-RIGHT upcoming speed limit badge (SONRAKİ) and safety radar banner.
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(
                    top = animatedTopChrome + 10.dp,
                    start = animatedStartChrome + 12.dp,
                    end = 12.dp,
                ),
        ) {
            if (state.isNavigating && state.activeDestination != null) {
                HighwayGantryBanner(
                    state = state,
                    isWide = isWide,
                    onOpenMap = onOpenTurkeyMap,
                    onStopNavigation = onStopNavigation,
                )
            } else {
                AnimatedVisibility(
                    visible = isControlsVisible,
                    enter = slideInVertically { -it / 2 } + fadeIn(),
                    exit = slideOutVertically { -it / 2 } + fadeOut(),
                ) {
                    StandbyLocationCard(
                        state = state,
                        isWide = isWide,
                        onOpenSearch = {
                            if (isControlsVisible) onToggleControls()
                            onOpenSearch()
                        },
                        onQuickPoiSearch = { query, label ->
                            if (isControlsVisible) onToggleControls()
                            onQuickPoiSearch(query, label)
                        },
                        onRequestLocationAction = onRequestLocationAction,
                        onCollapse = onToggleControls,
                    )
                }
            }

            // TOP-RIGHT: Always-visible next speed limit preview (SONRAKİ)
            state.displayNextSpeedLimit?.let { nextLim ->
                Box(modifier = Modifier.fillMaxWidth()) {
                    NextSpeedLimitBadge(
                        nextLimit = nextLim,
                        distanceMeters = state.nextSpeedLimitDistanceM ?: 0,
                        isLowerThanCurrent = state.isUpcomingLimitLower,
                        modifier = Modifier.align(Alignment.CenterEnd),
                    )
                }
            }

            // Safety-critical radar approach banner remains visible whenever approaching a radar
            RadarAlertBanner(
                state = state,
                onReportRadar = onReportRadar,
            )
        }

        // 4. Toggleable map tool controls (hidden in sleek fullscreen driving mode, toggled on map tap)
        val roadStripClearance = if (showRoadStrip) 56.dp else 0.dp
        val signHeightClearance = limitSignSize + 24.dp
        val rightControlsBottomOffset = animatedBottomChrome + 10.dp + roadStripClearance + signHeightClearance + 14.dp
        AnimatedVisibility(
            visible = isControlsVisible,
            enter = fadeIn() + slideInVertically { it / 3 },
            exit = fadeOut() + slideOutVertically { it / 3 },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(end = 12.dp, bottom = rightControlsBottomOffset),
        ) {
            FloatingMapToolButtons(
                is3D = is3D,
                isHorizontal = isWide,
                onOpenTurkeyMap = onOpenTurkeyMap,
                onRecenterVehicle = onRecenterVehicle,
                onToggleCameraMode = onToggleCameraMode,
                onReportRadar = onReportRadar,
            )
        }

        // 5. Bottom Driving Dock:
        //    - BOTTOM-LEFT:  Vehicle Speedometer (ALWAYS visible)
        //    - CENTER:       Toggleable Radar pill / Trip Telemetry / Compass (tap map to hide/show)
        //    - BOTTOM-RIGHT: Flashing Circular Red Speed Limit Sign (ALWAYS visible)
        //    - BOTTOM STRIP: Toggleable Geri button + Turkish Road Name Shield plaque
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(
                    start = animatedStartChrome + 12.dp,
                    end = 12.dp,
                    bottom = animatedBottomChrome + 10.dp,
                ),
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                // BOTTOM-LEFT: Vehicle Speedometer
                Speedometer3DGauge(
                    speed = state.displaySpeed,
                    speedLimit = state.displaySpeedLimit,
                    unitLabel = state.settings.speedUnit.label,
                    alertLevel = state.alertLevel,
                    sizeDp = speedGaugeSize,
                )

                // CENTER: Toggleable secondary driving info (kept inside a fixed weight Box so corners never shift)
                Box(
                    contentAlignment = Alignment.BottomCenter,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp),
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isControlsVisible,
                        enter = fadeIn() + slideInVertically { it / 2 },
                        exit = fadeOut() + slideOutVertically { it / 2 },
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            state.nearestRadar?.let { nearest ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = palette.glassSurface,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    border = BorderStroke(
                                        width = 1.2.dp,
                                        color = if (nearest.distanceMeters <= state.settings.radarAlertDistanceM) {
                                            palette.cautionAccent
                                        } else {
                                            palette.cautionAccent.copy(alpha = 0.65f)
                                        },
                                    ),
                                    shadowElevation = 10.dp,
                                    modifier = Modifier.testTag("bottom_radar_pill"),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    ) {
                                        Text(
                                            text = nearest.radar.type.shortLabel.uppercase(Locale("tr", "TR")),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.cautionAccent,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                        Text(
                                            text = TurkeyGeoService.formatDistance(nearest.distanceMeters / 1000.0),
                                            fontFamily = JetBrainsMonoFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }

                            if (state.isNavigating && state.activeDestination != null) {
                                TripTelemetryPanel(
                                    remainingDistanceKm = state.remainingDistanceKm,
                                    etaMinutes = state.etaMinutes,
                                )
                            } else if (state.hasLocationFix) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = palette.glassSurface,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = palette.navRibbon.copy(alpha = 0.6f),
                                    ),
                                    shadowElevation = 10.dp,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Explore,
                                            contentDescription = "Pusula yönü",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = TurkeyGeoService.compassDirection(state.headingDegrees),
                                            fontFamily = JetBrainsMonoFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                        state.altitudeMeters?.let { alt ->
                                            Text(
                                                text = "· ${alt.toInt()}m",
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // BOTTOM-RIGHT: Flashing Circular Red Speed Limit Sign
                SpeedLimitSign3D(
                    limit = state.displaySpeedLimit,
                    isOverspeed = state.isOverspeed,
                    sizeDp = limitSignSize,
                )
            }

            // Toggleable bottom strip: "Geri" button (when navigating) + centered Road Name Shield plaque
            AnimatedVisibility(
                visible = isControlsVisible && showRoadStrip,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.isNavigating) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xF5F1F5F9),
                            border = BorderStroke(1.5.dp, Color(0xFF475569)),
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("home_stop_route_button")
                                .clickable(onClick = onStopNavigation),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 18.dp),
                            ) {
                                Text(
                                    text = "Geri",
                                    fontFamily = SpaceGroteskFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = Color(0xFF0F172A),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.weight(1f),
                    ) {
                        CurrentRoadBadge(roadName = state.currentRoadName)
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingMapToolButtons(
    is3D: Boolean,
    isHorizontal: Boolean,
    onOpenTurkeyMap: () -> Unit,
    onRecenterVehicle: () -> Unit,
    onToggleCameraMode: () -> Unit,
    onReportRadar: () -> Unit,
) {
    val palette = CockpitTheme.palette
    val content: @Composable () -> Unit = {
        Surface(
            shape = CircleShape,
            color = palette.glassSurface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(
                width = 1.2.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        palette.navRibbon.copy(alpha = 0.85f),
                        palette.navRibbon.copy(alpha = 0.25f),
                    ),
                ),
            ),
            shadowElevation = 12.dp,
            modifier = Modifier
                .size(50.dp)
                .testTag("home_open_turkey_map_button")
                .clickable(onClick = onOpenTurkeyMap),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Map,
                    contentDescription = "Türkiye haritasını aç",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        Surface(
            shape = CircleShape,
            color = palette.glassSurface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(
                width = 1.2.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        palette.navRibbon.copy(alpha = 0.62f),
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                    ),
                ),
            ),
            shadowElevation = 12.dp,
            modifier = Modifier
                .size(50.dp)
                .testTag("home_recenter_button")
                .clickable(onClick = onRecenterVehicle),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.MyLocation,
                    contentDescription = "Konumuma odaklan",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(23.dp),
                )
            }
        }

        Surface(
            shape = CircleShape,
            color = palette.glassSurface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(
                width = 1.2.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        palette.navRibbon.copy(alpha = if (is3D) 0.78f else 0.45f),
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                    ),
                ),
            ),
            shadowElevation = 12.dp,
            modifier = Modifier
                .size(50.dp)
                .testTag("camera_toggle_button")
                .clickable(onClick = onToggleCameraMode),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = if (is3D) Icons.Rounded.ViewInAr else Icons.Rounded.Layers,
                        contentDescription = "3D veya 2D görünüm değiştir",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = if (is3D) "3D" else "2D",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        Surface(
            shape = CircleShape,
            color = palette.cautionContainer.copy(alpha = 0.94f),
            contentColor = palette.cautionAccent,
            border = BorderStroke(
                width = 1.5.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        palette.cautionAccent,
                        palette.cautionAccent.copy(alpha = 0.48f),
                    ),
                ),
            ),
            shadowElevation = 14.dp,
            modifier = Modifier
                .size(50.dp)
                .testTag("fab_report_radar")
                .clickable(onClick = onReportRadar),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.AddAlert,
                    contentDescription = "Radar bildir",
                    tint = palette.cautionAccent,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }

    if (isHorizontal) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { content() }
    } else {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.End,
        ) { content() }
    }
}

@Composable
private fun StandbyLocationCard(
    state: CockpitUiState,
    isWide: Boolean,
    onOpenSearch: () -> Unit,
    onQuickPoiSearch: (String, String) -> Unit,
    onRequestLocationAction: () -> Unit,
    onCollapse: () -> Unit,
) {
    val palette = CockpitTheme.palette
    val needsAction = state.gpsStatus == GpsStatus.PERMISSION_NEEDED ||
        state.gpsStatus == GpsStatus.PROVIDER_OFF

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = palette.glassSurface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            width = 1.2.dp,
            color = if (needsAction) palette.cautionAccent.copy(alpha = 0.85f)
            else palette.navRibbon.copy(alpha = 0.55f),
        ),
        shadowElevation = 12.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("standby_location_card"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = if (isWide) 10.dp else 14.dp),
        ) {
            if (isWide) {
                // Wide car head unit: sleek single horizontal row for Address + Search trigger!
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    LocationBadgeIcon(state = state, needsAction = needsAction)
                    Column(modifier = Modifier.weight(0.95f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "BULUNDUĞUNUZ YER",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (needsAction) palette.cautionAccent else palette.safeAccent,
                            )
                            state.gpsAccuracyMeters?.let { acc ->
                                Text(
                                    text = "±${acc.toInt()}m",
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            text = if (needsAction) state.gpsStatusText else state.currentAddress.title,
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (needsAction) "GPS erişimini açın" else state.currentAddress.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Side-by-side "Nereye?" search trigger on car dash
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .weight(1.0f)
                            .height(48.dp)
                            .testTag("standby_search_trigger")
                            .clickable(onClick = onOpenSearch),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Adres ara",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Nereye gitmek istersiniz?",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    IconButton(
                        onClick = onCollapse,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("standby_collapse_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = "Arama panelini gizle",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                // Compact phone layout
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LocationBadgeIcon(state = state, needsAction = needsAction)
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "BULUNDUĞUNUZ YER",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (needsAction) palette.cautionAccent else palette.safeAccent,
                            )
                            state.gpsAccuracyMeters?.let { acc ->
                                Text(
                                    text = "±${acc.toInt()}m",
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            text = if (needsAction) state.gpsStatusText else state.currentAddress.title,
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (needsAction) {
                                "Gerçek konum ve hız için GPS erişimini açın"
                            } else {
                                state.currentAddress.subtitle
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onCollapse,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("standby_collapse_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = "Arama panelini gizle",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("standby_search_trigger")
                        .clickable(onClick = onOpenSearch),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Adres ara",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Nereye gitmek istersiniz?",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (needsAction) {
                Button(
                    onClick = onRequestLocationAction,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("standby_enable_gps_button"),
                ) {
                    Text(
                        text = if (state.gpsStatus == GpsStatus.PERMISSION_NEEDED) {
                            "Konum İznini Aç"
                        } else {
                            "Konum Servisini Aç"
                        },
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // Quick nearby POI chips
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                CockpitFixtures.quickPoiCategories.forEach { poi ->
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("standby_poi_${poi.id}")
                            .clickable { onQuickPoiSearch(poi.query, poi.label) },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 14.dp),
                        ) {
                            Icon(
                                imageVector = poiIcon(poi.category),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = poi.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocationBadgeIcon(
    state: CockpitUiState,
    needsAction: Boolean,
) {
    val palette = CockpitTheme.palette
    Surface(
        shape = CircleShape,
        color = if (needsAction) palette.cautionContainer else palette.safeContainer,
        modifier = Modifier.size(44.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (state.isResolvingAddress || (state.gpsStatus == GpsStatus.SEARCHING && !state.hasLocationFix)) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Icon(
                    imageVector = when (state.gpsStatus) {
                        GpsStatus.ACTIVE -> Icons.Rounded.LocationOn
                        GpsStatus.SEARCHING -> Icons.Rounded.GpsFixed
                        else -> Icons.Rounded.GpsOff
                    },
                    contentDescription = null,
                    tint = if (needsAction) palette.cautionAccent else palette.safeAccent,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

internal fun maneuverIcon(
    type: String,
    modifier: String,
    fallbackRight: Boolean,
    text: String,
): ImageVector = when {
    type == "arrive" -> Icons.Rounded.Flag
    type == "roundabout" || type == "rotary" -> Icons.Rounded.RoundaboutRight
    modifier.contains("uturn") -> Icons.Rounded.UTurnLeft
    modifier.contains("sharp right") -> Icons.Rounded.TurnSharpRight
    modifier.contains("sharp left") -> Icons.Rounded.TurnSharpLeft
    modifier.contains("slight right") -> Icons.Rounded.TurnSlightRight
    modifier.contains("slight left") -> Icons.Rounded.TurnSlightLeft
    modifier.contains("right") -> Icons.Rounded.TurnRight
    modifier.contains("left") -> Icons.Rounded.TurnLeft
    text.contains("Düz", ignoreCase = true) || text.contains("ilerle", ignoreCase = true) -> Icons.Rounded.ArrowUpward
    fallbackRight -> Icons.Rounded.TurnRight
    else -> Icons.Rounded.TurnLeft
}

internal fun poiIcon(category: String): ImageVector = when (category) {
    "fuel" -> Icons.Rounded.LocalGasStation
    "hospital" -> Icons.Rounded.LocalHospital
    "pharmacy" -> Icons.Rounded.LocalPharmacy
    "parking" -> Icons.Rounded.LocalParking
    "charging" -> Icons.Rounded.EvStation
    "food" -> Icons.Rounded.Restaurant
    else -> Icons.Rounded.LocationOn
}
