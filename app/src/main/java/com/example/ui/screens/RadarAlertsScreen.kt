package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAlert
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Traffic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CockpitSettings
import com.example.model.CockpitUiState
import com.example.model.RadarType
import com.example.ui.components.SpeedLimitSign3D
import com.example.ui.theme.CockpitTheme
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily

@Composable
fun RadarAlertsScreen(
    state: CockpitUiState,
    onReportRadar: () -> Unit,
    onRemoveUserRadar: (String) -> Unit,
    onUpdateSettings: ((CockpitSettings) -> CockpitSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = CockpitTheme.palette

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        item { Spacer(modifier = Modifier.height(4.dp)) }

        // Hero Nearest Radar Card
        item {
            val nearest = state.nearestRadar
            val isNear = nearest != null && nearest.distanceMeters <= state.settings.radarAlertDistanceM
            val accent = if (state.isOverspeed) palette.alertAccent
            else if (isNear) palette.cautionAccent
            else MaterialTheme.colorScheme.primary

            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.5.dp, accent),
                tonalElevation = 6.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (state.isOverspeed) "HIZ LİMİTİ AŞILDI"
                                else if (isNear) "YAKLAŞAN RADAR UYARISI"
                                else "ROTADAKİ EN YAKIN RADAR",
                                style = MaterialTheme.typography.labelMedium,
                                color = accent,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = nearest?.radar?.title ?: "Temiz yol",
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            if (nearest != null) {
                                Text(
                                    text = "${nearest.distanceMeters} m · ${nearest.radar.type.label}",
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        SpeedLimitSign3D(
                            limit = nearest?.radar?.speedLimitKmh ?: state.displaySpeedLimit,
                            isOverspeed = state.isOverspeed,
                            sizeDp = 76.dp,
                        )
                    }

                    // Average Speed Corridor Progress
                    state.averageCorridorSpeedKmh?.let { avg ->
                        Spacer(modifier = Modifier.height(14.dp))
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "ORTALAMA HIZ KORİDORU",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = "${avg.toInt()} ${state.settings.speedUnit.label}",
                                        fontFamily = SpaceGroteskFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        color = if (avg > state.speedLimitKmh) palette.alertAccent
                                        else palette.safeAccent,
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { state.corridorProgress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(CircleShape),
                                    color = if (avg > state.speedLimitKmh) palette.alertAccent
                                    else MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = onReportRadar,
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.cautionAccent,
                            contentColor = Color(0xFF1F1200),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .testTag("radar_report_button"),
                    ) {
                        Icon(imageVector = Icons.Rounded.AddAlert, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Mobil Radar Bildir (+440 m)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        // Quick Warning Toggles
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) {
                        Text("Sesli Radar ve Hız Uyarısı (TTS)", style = MaterialTheme.typography.titleMedium)
                        Switch(
                            checked = state.settings.voiceAlertsEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateSettings { it.copy(voiceAlertsEnabled = enabled) }
                            },
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) {
                        Text("Sesli Uyarı Tonu (Bip)", style = MaterialTheme.typography.titleMedium)
                        Switch(
                            checked = state.settings.soundAlertsEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateSettings { it.copy(soundAlertsEnabled = enabled) }
                            },
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "Yaklaşan Radar Noktaları (${state.upcomingRadars.size})",
                style = MaterialTheme.typography.titleLarge,
            )
        }

        items(state.upcomingRadars, key = { it.radar.id }) { item ->
            val typeAccent = when (item.radar.type) {
                RadarType.RED_LIGHT -> palette.alertAccent
                RadarType.MOBILE_RADAR -> palette.cautionAccent
                RadarType.AVERAGE_CORRIDOR -> MaterialTheme.colorScheme.primary
                RadarType.FIXED_CAMERA -> palette.cautionAccent
            }
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(14.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = typeAccent.copy(alpha = 0.16f),
                        modifier = Modifier.size(52.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = radarTypeIcon(item.radar.type),
                                contentDescription = item.radar.type.label,
                                tint = typeAccent,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.radar.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "${item.radar.type.label} · Limit ${item.radar.speedLimitKmh}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "${item.distanceMeters} m",
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = typeAccent,
                        )
                        if (item.radar.userReported) {
                            IconButton(
                                onClick = { onRemoveUserRadar(item.radar.id) },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Bildirimi kaldır",
                                    tint = palette.alertAccent,
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(92.dp)) }
    }
}

private fun radarTypeIcon(type: RadarType): ImageVector = when (type) {
    RadarType.FIXED_CAMERA -> Icons.Rounded.CameraAlt
    RadarType.AVERAGE_CORRIDOR -> Icons.Rounded.Speed
    RadarType.MOBILE_RADAR -> Icons.Rounded.Radar
    RadarType.RED_LIGHT -> Icons.Rounded.Traffic
}
