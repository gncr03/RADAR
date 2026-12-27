package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAlert
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.TurnLeft
import androidx.compose.material.icons.rounded.TurnRight
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CameraMode
import com.example.model.CockpitUiState
import com.example.model.DrivingMode
import com.example.ui.components.LaneGuidanceStrip
import com.example.ui.components.NextSpeedLimitBadge
import com.example.ui.components.OverspeedEdgeGlow
import com.example.ui.components.RadarAlertBanner
import com.example.ui.components.SimulationSpeedControls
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
    onAdjustSimSpeed: (Float) -> Unit,
    onSetSimSpeed: (Float) -> Unit,
    onOpenTurkeyMap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = CockpitTheme.palette
    val is3D = state.settings.cameraMode == CameraMode.PERSPECTIVE_3D

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Sygic-style REAL Turkey OpenStreetMap tilted 3D navigation view
        TurkeyMapView(
            state = state,
            isSygic3DMode = is3D,
            modifier = Modifier.fillMaxSize(),
        )

        // 2. Overspeed full-edge crimson vignette
        OverspeedEdgeGlow(isOverspeed = state.isOverspeed)

        // 3. Top Sygic-style Turn Banner + Lane Guidance + Radar Alert Banner
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            state.activeDestination?.let { dest ->
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = palette.glassSurface,
                    border = BorderStroke(1.2.dp, palette.navRibbon.copy(alpha = 0.65f)),
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_nav_card")
                        .clickable(onClick = onOpenTurkeyMap),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(50.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (state.isRightTurnNext) Icons.Rounded.TurnRight
                                    else Icons.Rounded.TurnLeft,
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
                                    text = "${state.maneuverDistanceM} m",
                                    fontFamily = SpaceGroteskFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 21.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = state.currentManeuverText,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = "${state.currentRoadName} → ${dest.name}",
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
                    }
                }
            }

            // Lane guidance + Upcoming speed limit row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                LaneGuidanceStrip(laneHint = state.nextLaneHint)

                state.displayNextSpeedLimit?.let { nextLim ->
                    val dist = state.nextSpeedLimitDistanceM ?: 0
                    NextSpeedLimitBadge(
                        nextLimit = nextLim,
                        distanceMeters = dist,
                        isLowerThanCurrent = state.isUpcomingLimitLower,
                    )
                }
            }

            RadarAlertBanner(
                state = state,
                onReportRadar = onReportRadar,
            )
        }

        // 4. Right-side floating Turkey Map, 3D/2D & Quick Radar Report buttons
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.End,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = palette.glassSurface,
                border = BorderStroke(1.dp, palette.navRibbon.copy(alpha = 0.7f)),
                shadowElevation = 8.dp,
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
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                shadowElevation = 8.dp,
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
                border = BorderStroke(1.5.dp, palette.cautionAccent),
                shadowElevation = 8.dp,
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

        // 5. Bottom Docked 3D Speedometer, Current Speed Limit Sign, Radar Pill & Sim Controls
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Speedometer3DGauge(
                    speed = state.displaySpeed,
                    speedLimit = state.displaySpeedLimit,
                    unitLabel = state.settings.speedUnit.label,
                    alertLevel = state.alertLevel,
                    sizeDp = 152.dp,
                )

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SpeedLimitSign3D(
                        limit = state.displaySpeedLimit,
                        isOverspeed = state.isOverspeed,
                        sizeDp = 76.dp,
                    )
                    state.nearestRadar?.let { nearest ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.glassSurface,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (nearest.distanceMeters <= state.settings.radarAlertDistanceM) {
                                    palette.cautionAccent
                                } else {
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                                },
                            ),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = nearest.radar.type.shortLabel.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.cautionAccent,
                                )
                                Text(
                                    text = "${nearest.distanceMeters} m",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            if (state.drivingMode == DrivingMode.SIMULATION) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SimulationSpeedControls(
                        currentTargetKmh = state.targetSimSpeedKmh,
                        onAdjust = onAdjustSimSpeed,
                        onSetPreset = onSetSimSpeed,
                    )
                }
            }
        }
    }
}
