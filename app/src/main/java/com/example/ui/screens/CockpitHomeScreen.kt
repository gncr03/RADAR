package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CockpitFixtures
import com.example.model.CameraMode
import com.example.model.CockpitUiState
import com.example.model.GpsStatus
import com.example.service.TurkeyGeoService
import com.example.ui.components.LaneGuidanceStrip
import com.example.ui.components.NextSpeedLimitBadge
import com.example.ui.components.OverspeedEdgeGlow
import com.example.ui.components.RadarAlertBanner
import com.example.ui.components.SpeedLimitSign3D
import com.example.ui.components.Speedometer3DGauge
import com.example.ui.components.TurkeyMapView
import com.example.ui.theme.CockpitTheme
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily
import java.util.Locale

@Composable
fun CockpitHomeScreen(
    state: CockpitUiState,
    onToggleCameraMode: () -> Unit,
    onReportRadar: () -> Unit,
    onOpenTurkeyMap: () -> Unit,
    onOpenSearch: () -> Unit,
    onQuickPoiSearch: (String, String) -> Unit,
    onStopNavigation: () -> Unit,
    onRequestLocationAction: () -> Unit,
    onRecenterVehicle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = CockpitTheme.palette
    val is3D = state.settings.cameraMode == CameraMode.PERSPECTIVE_3D
    var isStandbyCardVisible by rememberSaveable { mutableStateOf(true) }
    var isNavBannerCompact by rememberSaveable { mutableStateOf(false) }

    // Auto-hide the big search/location panel as soon as the vehicle starts moving (>=10 km/h)
    val isDriving = state.currentSpeedKmh >= 10f
    LaunchedEffect(isDriving) {
        if (isDriving) {
            isStandbyCardVisible = false
        }
    }

    // Whenever a new route starts or a search completes, start in clean wide driving view
    LaunchedEffect(state.isNavigating, state.routeVersion) {
        if (state.isNavigating) {
            isStandbyCardVisible = false
            isNavBannerCompact = false
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 640.dp

        // 1. Real Turkey high-contrast Sygic-style 3D driving map (tap toggles wide driving HUD)
        TurkeyMapView(
            state = state,
            isSygic3DMode = is3D,
            onMapTap = {
                if (state.isNavigating) {
                    isNavBannerCompact = !isNavBannerCompact
                } else {
                    isStandbyCardVisible = !isStandbyCardVisible
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // 2. Overspeed full-edge crimson vignette
        OverspeedEdgeGlow(isOverspeed = state.isOverspeed)

        // 3. Top HUD: Active Navigation Turn Banner OR Compact Standby Current Location Card
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            if (state.isNavigating && state.activeDestination != null) {
                val dest = state.activeDestination
                if (isNavBannerCompact) {
                    // Minimal wide-screen driving pill (tap pill or map to expand full turn card)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.glassSurface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.2.dp, palette.navRibbon.copy(alpha = 0.8f)),
                            shadowElevation = 12.dp,
                            modifier = Modifier
                                .testTag("home_nav_compact_pill")
                                .clickable { isNavBannerCompact = false },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Icon(
                                    imageVector = maneuverIcon(
                                        type = state.currentManeuverType,
                                        modifier = state.currentManeuverModifier,
                                        fallbackRight = state.isRightTurnNext,
                                        text = state.currentManeuverText,
                                    ),
                                    contentDescription = state.currentManeuverText,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = TurkeyGeoService.formatDistance(state.maneuverDistanceM / 1000.0),
                                    fontFamily = SpaceGroteskFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "${state.etaMinutes} dk",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        Surface(
                            shape = CircleShape,
                            color = palette.glassSurface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.dp, palette.navRibbon.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("home_compact_search_trigger")
                                .clickable(onClick = onOpenSearch),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "Hedef ara",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = palette.glassSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(
                            width = 1.4.dp,
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    palette.navRibbon.copy(alpha = 0.92f),
                                    Color(0xFF38BDF8).copy(alpha = 0.42f),
                                    palette.navRibbon.copy(alpha = 0.72f),
                                ),
                            ),
                        ),
                        shadowElevation = 16.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_nav_card")
                            .clickable(onClick = onOpenTurkeyMap),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(50.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = maneuverIcon(
                                            type = state.currentManeuverType,
                                            modifier = state.currentManeuverModifier,
                                            fallbackRight = state.isRightTurnNext,
                                            text = state.currentManeuverText,
                                        ),
                                        contentDescription = state.currentManeuverText,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(32.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = TurkeyGeoService.formatDistance(state.maneuverDistanceM / 1000.0),
                                        fontFamily = SpaceGroteskFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 20.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = state.currentManeuverText,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = "${state.currentRoadName.ifBlank { dest.nextStreet }} → ${dest.name}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "${state.etaMinutes} dk",
                                    fontFamily = SpaceGroteskFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = String.format(Locale.US, "%.1f km", state.remainingDistanceKm),
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = onStopNavigation,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("home_stop_route_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Rotayı sonlandır",
                                    tint = palette.alertAccent,
                                )
                            }
                        }
                    }

                    // Lane guidance cleanly tucked under the turn banner (single NextSpeedLimitBadge lives next to the speed limit sign below)
                    LaneGuidanceStrip(laneHint = state.nextLaneHint)
                }
            } else {
                // STANDBY MODE: Auto-collapses when driving or tapped away for full wide-screen road view!
                AnimatedVisibility(
                    visible = isStandbyCardVisible,
                    enter = slideInVertically { -it / 2 } + fadeIn(),
                    exit = slideOutVertically { -it / 2 } + fadeOut(),
                ) {
                    StandbyLocationCard(
                        state = state,
                        isWide = isWide,
                        onOpenSearch = {
                            isStandbyCardVisible = false
                            onOpenSearch()
                        },
                        onQuickPoiSearch = { query, label ->
                            isStandbyCardVisible = false
                            onQuickPoiSearch(query, label)
                        },
                        onRequestLocationAction = onRequestLocationAction,
                        onCollapse = { isStandbyCardVisible = false },
                    )
                }

                AnimatedVisibility(
                    visible = !isStandbyCardVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = palette.glassSurface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(
                                width = 1.2.dp,
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        palette.navRibbon.copy(alpha = 0.85f),
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                    ),
                                ),
                            ),
                            shadowElevation = 12.dp,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("standby_collapsed_pill")
                                .clickable { isStandbyCardVisible = true },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 16.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "Arama panelini aç",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "Nereye?",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            RadarAlertBanner(
                state = state,
                onReportRadar = onReportRadar,
            )
        }

        // 4. Right-side floating controls anchored ABOVE bottom pills so they NEVER overlap the top search card
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.End,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 14.dp, bottom = if (isWide) 128.dp else 148.dp),
        ) {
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
                    .size(52.dp)
                    .testTag("home_open_turkey_map_button")
                    .clickable(onClick = onOpenTurkeyMap),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Map,
                        contentDescription = "Türkiye haritasını aç",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp),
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
                    .size(52.dp)
                    .testTag("home_recenter_button")
                    .clickable(onClick = onRecenterVehicle),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = "Konumuma odaklan",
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
                            palette.navRibbon.copy(alpha = if (is3D) 0.78f else 0.45f),
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                        ),
                    ),
                ),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .size(52.dp)
                    .testTag("camera_toggle_button")
                    .clickable(onClick = onToggleCameraMode),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = if (is3D) Icons.Rounded.ViewInAr else Icons.Rounded.Layers,
                            contentDescription = "3D veya 2D görünüm değiştir",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(21.dp),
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
                    .size(52.dp)
                    .testTag("fab_report_radar")
                    .clickable(onClick = onReportRadar),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.AddAlert,
                        contentDescription = "Radar bildir",
                        tint = palette.cautionAccent,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        }

        // 5. Bottom Docked Real GPS 3D Speedometer, ALWAYS-VISIBLE Speed Limit Sign, Next Limit & Radar Pill
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Speedometer3DGauge(
                    speed = state.displaySpeed,
                    speedLimit = state.displaySpeedLimit,
                    unitLabel = state.settings.speedUnit.label,
                    alertLevel = state.alertLevel,
                    sizeDp = if (isWide) 136.dp else 148.dp,
                )

                // Always show Current Speed Limit Sign & Upcoming Next Speed Limit side-by-side
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    state.displayNextSpeedLimit?.let { nextLim ->
                        NextSpeedLimitBadge(
                            nextLimit = nextLim,
                            distanceMeters = state.nextSpeedLimitDistanceM ?: 0,
                            isLowerThanCurrent = state.isUpcomingLimitLower,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SpeedLimitSign3D(
                            limit = state.displaySpeedLimit,
                            isOverspeed = state.isOverspeed,
                            sizeDp = 74.dp,
                        )
                        if (state.currentRoadName.isNotBlank() && isWide) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = palette.glassSurface,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                border = BorderStroke(
                                    width = 1.dp,
                                    brush = Brush.linearGradient(
                                        colors = listOf(
                                            palette.navRibbon.copy(alpha = 0.55f),
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                        ),
                                    ),
                                ),
                                shadowElevation = 10.dp,
                            ) {
                                Text(
                                    text = state.currentRoadName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .widthIn(max = 220.dp)
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.hasLocationFix) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = palette.glassSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(
                            width = 1.dp,
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    palette.navRibbon.copy(alpha = 0.6f),
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                ),
                            ),
                        ),
                        shadowElevation = 10.dp,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Explore,
                                contentDescription = "Pusula yönü",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = TurkeyGeoService.compassDirection(state.headingDegrees),
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            state.altitudeMeters?.let { alt ->
                                Text(
                                    text = "· ${alt.toInt()}m",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                state.nearestRadar?.let { nearest ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = palette.glassSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(
                            width = 1.1.dp,
                            brush = Brush.linearGradient(
                                colors = if (nearest.distanceMeters <= state.settings.radarAlertDistanceM) {
                                    listOf(palette.cautionAccent, palette.cautionAccent.copy(alpha = 0.45f))
                                } else {
                                    listOf(
                                        palette.cautionAccent.copy(alpha = 0.55f),
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.32f),
                                    )
                                },
                            ),
                        ),
                        shadowElevation = 10.dp,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = nearest.radar.type.shortLabel.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = palette.cautionAccent,
                            )
                            Text(
                                text = TurkeyGeoService.formatDistance(nearest.distanceMeters / 1000.0),
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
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
