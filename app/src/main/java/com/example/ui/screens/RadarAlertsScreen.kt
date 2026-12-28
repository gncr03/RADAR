package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAlert
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LocalPolice
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Traffic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CockpitSettings
import com.example.model.CockpitUiState
import com.example.model.RadarType
import com.example.service.LiveRadarSyncService
import com.example.service.TurkeyGeoService
import com.example.ui.components.SpeedLimitSign3D
import com.example.ui.theme.CockpitTheme
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RadarAlertsScreen(
    state: CockpitUiState,
    onReportRadar: () -> Unit,
    onReportHazard: (RadarType) -> Unit = { onReportRadar() },
    onSyncLiveRadars: () -> Unit = {},
    onRemoveUserRadar: (String) -> Unit,
    onUpdateSettings: ((CockpitSettings) -> CockpitSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = CockpitTheme.palette
    val sync = state.radarSyncState
    val lastSyncLabel = remember(sync.lastSyncedAtMs) {
        if (sync.lastSyncedAtMs <= 0L) {
            "Henüz güncellenmedi"
        } else {
            val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
            "Son güncelleme: ${fmt.format(Date(sync.lastSyncedAtMs))}"
        }
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        item { Spacer(modifier = Modifier.height(4.dp)) }

        // Live Online EDS & Radar Sync Status Card
        item {
            val isOffline = state.isDeviceOffline || state.settings.offlineMapMode
            val statusAccent = when {
                sync.isSyncing -> MaterialTheme.colorScheme.primary
                isOffline -> palette.cautionAccent
                sync.lastSyncedAtMs > 0L && !sync.isFromCache -> palette.safeAccent
                else -> MaterialTheme.colorScheme.primary
            }
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.2.dp, statusAccent.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_radar_sync_card"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = statusAccent.copy(alpha = 0.16f),
                        modifier = Modifier.size(46.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (sync.isSyncing) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.5.dp,
                                    color = statusAccent,
                                    modifier = Modifier.size(22.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = if (isOffline) Icons.Rounded.CloudOff else Icons.Rounded.CloudDone,
                                    contentDescription = "Canlı EDS durumu",
                                    tint = statusAccent,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                sync.isSyncing -> "CANLI EDS GÜNCELLENİYOR…"
                                isOffline -> "ÇEVRİMDIŞI ÖNBELLEK AKTİF"
                                sync.isFromCache -> "CANLI ÖNBELLEK HAZIR"
                                sync.lastSyncedAtMs > 0L -> "ÇEVRİMİÇİ CANLI TAKİP"
                                else -> "OTOMATİK EDS GÜNCELLEME"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = statusAccent,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text(
                            text = "${sync.totalCount.coerceAtLeast(state.upcomingRadars.size)} nokta aktif · $lastSyncLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Çevrimiçiyken her 3 dk ve her 10 km'de otomatik yenilenir",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = statusAccent.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, statusAccent.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("radar_manual_sync_button")
                            .clickable(enabled = !sync.isSyncing, onClick = onSyncLiveRadars),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "EDS ve radar noktalarını şimdi güncelle",
                                tint = statusAccent,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }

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
                                text = if (state.isOverspeed) "HIZ LİMİTİ AŞILDI · CEZA RİSKİ"
                                else if (isNear) "YAKLAŞAN RADAR / CEZA UYARISI"
                                else "ROTADAKİ EN YAKIN NOKTA",
                                style = MaterialTheme.typography.labelMedium,
                                color = accent,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = nearest?.radar?.title ?: "Temiz yol",
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            if (nearest != null) {
                                Text(
                                    text = "${TurkeyGeoService.formatDistance(nearest.distanceMeters / 1000.0)} · ${nearest.radar.type.label}",
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                val hint = nearest.radar.penaltyHint.ifBlank {
                                    LiveRadarSyncService.defaultPenaltyHint(nearest.radar.type)
                                }
                                Text(
                                    text = hint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = accent,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        SpeedLimitSign3D(
                            limit = nearest?.radar?.speedLimitKmh ?: state.displaySpeedLimit,
                            isOverspeed = state.isOverspeed,
                            sizeDp = 78.dp,
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = onReportRadar,
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.cautionAccent,
                            contentColor = Color(0xFF1F1200),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("radar_report_button"),
                    ) {
                        Icon(imageVector = Icons.Rounded.AddAlert, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Konumuma Mobil Radar Bildir",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // 1-Tap Hazard & Penalty Checkpoint Report Chips
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        QuickReportChip(
                            label = "Polis Kontrolü",
                            icon = Icons.Rounded.LocalPolice,
                            accent = palette.alertAccent,
                            testTag = "report_chip_police",
                            onClick = { onReportHazard(RadarType.TRAFFIC_CHECK) },
                        )
                        QuickReportChip(
                            label = "Kırmızı Işık EDS",
                            icon = Icons.Rounded.Traffic,
                            accent = palette.alertAccent,
                            testTag = "report_chip_redlight",
                            onClick = { onReportHazard(RadarType.RED_LIGHT) },
                        )
                        QuickReportChip(
                            label = "Hız Koridoru",
                            icon = Icons.Rounded.Speed,
                            accent = MaterialTheme.colorScheme.primary,
                            testTag = "report_chip_corridor",
                            onClick = { onReportHazard(RadarType.AVERAGE_CORRIDOR) },
                        )
                        QuickReportChip(
                            label = "Okul / Yaya",
                            icon = Icons.Rounded.School,
                            accent = palette.safeAccent,
                            testTag = "report_chip_safety",
                            onClick = { onReportHazard(RadarType.SAFETY_ZONE) },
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
                        Text("Sesli Radar ve Ceza Uyarısı (TTS)", style = MaterialTheme.typography.titleMedium)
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
                        Text("Erken Uyarı Tonu (Bip)", style = MaterialTheme.typography.titleMedium)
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
                text = "Yaklaşan EDS ve Kontrol Noktaları (${state.upcomingRadars.size})",
                style = MaterialTheme.typography.titleLarge,
            )
        }

        items(state.upcomingRadars.take(60), key = { it.radar.id }) { item ->
            val typeAccent = when (item.radar.type) {
                RadarType.RED_LIGHT, RadarType.TRAFFIC_CHECK -> palette.alertAccent
                RadarType.MOBILE_RADAR -> palette.cautionAccent
                RadarType.AVERAGE_CORRIDOR -> MaterialTheme.colorScheme.primary
                RadarType.SAFETY_ZONE -> palette.safeAccent
                RadarType.FIXED_CAMERA -> palette.cautionAccent
            }
            val hint = item.radar.penaltyHint.ifBlank {
                LiveRadarSyncService.defaultPenaltyHint(item.radar.type)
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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${item.radar.type.label} · Limit ${item.radar.speedLimitKmh}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.labelSmall,
                            color = typeAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = TurkeyGeoService.formatDistance(item.distanceMeters / 1000.0),
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = typeAccent,
                            maxLines = 1,
                            softWrap = false,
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

@Composable
private fun QuickReportChip(
    label: String,
    icon: ImageVector,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        modifier = Modifier
            .height(48.dp)
            .testTag(testTag)
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

private fun radarTypeIcon(type: RadarType): ImageVector = when (type) {
    RadarType.FIXED_CAMERA -> Icons.Rounded.CameraAlt
    RadarType.AVERAGE_CORRIDOR -> Icons.Rounded.Speed
    RadarType.MOBILE_RADAR -> Icons.Rounded.Radar
    RadarType.RED_LIGHT -> Icons.Rounded.Traffic
    RadarType.TRAFFIC_CHECK -> Icons.Rounded.LocalPolice
    RadarType.SAFETY_ZONE -> Icons.Rounded.School
}
