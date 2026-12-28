package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CockpitSettings
import com.example.model.CockpitUiState
import com.example.model.OfflineMapDownloadState
import com.example.model.OfflineMapPack
import com.example.service.OfflineTurkeyMapManager
import com.example.ui.theme.CockpitTheme
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily

@Composable
fun OfflineMapsSettingsCard(
    state: CockpitUiState,
    onUpdateSettings: ((CockpitSettings) -> CockpitSettings) -> Unit,
    onDownloadPack: (OfflineMapPack) -> Unit,
    onDownloadCurrentArea: () -> Unit,
    onCancelDownload: () -> Unit,
    onClearOfflineMaps: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = CockpitTheme.palette
    val downloadState = state.offlineMapDownloadState
    val isDownloading = downloadState is OfflineMapDownloadState.Downloading
    val storage = state.offlineMapStorage
    val isOfflineActive = state.settings.offlineMapMode || state.isDeviceOffline

    val turkeyPack = remember { OfflineTurkeyMapManager.presetPacks.first() }
    val cityPacks = remember { OfflineTurkeyMapManager.presetPacks.drop(1) }
    val currentAreaPack = remember(state.currentLat, state.currentLon) {
        OfflineTurkeyMapManager.buildCurrentAreaPack(state.currentLat, state.currentLon)
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.2.dp,
            color = if (isOfflineActive) palette.safeAccent.copy(alpha = 0.72f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("offline_maps_settings_card"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (isOfflineActive) Icons.Rounded.CloudOff else Icons.Rounded.CloudDone,
                        contentDescription = null,
                        tint = if (isOfflineActive) palette.safeAccent else MaterialTheme.colorScheme.primary,
                    )
                    Column {
                        Text(
                            text = "Çevrimdışı Türkiye Haritası",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (isOfflineActive) {
                                "İnternetsiz sürüş modu aktif · Depodan okunuyor"
                            } else {
                                "İnternet yokken otomatik yerel haritaya geçer"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOfflineActive) palette.safeAccent
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Storage stats strip
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Column {
                        Text(
                            text = "Kayıtlı Harita Alanı",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${OfflineTurkeyMapManager.formatBytes(storage.sizeBytes)} · ${storage.tileCount} kare",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (storage.isTurkeyOverviewReady) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.safeContainer,
                            border = BorderStroke(1.dp, palette.safeAccent.copy(alpha = 0.7f)),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = palette.safeAccent,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "TR Hazır",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.safeAccent,
                                )
                            }
                        }
                    }
                }
            }

            // Manual Offline Mode Switch
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Çevrimdışı Harita Modu",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Araçta mobil veri harcamadan sadece indirilen haritayı kullan",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = state.settings.offlineMapMode,
                    onCheckedChange = { checked ->
                        onUpdateSettings { it.copy(offlineMapMode = checked) }
                    },
                    modifier = Modifier.testTag("offline_map_mode_switch"),
                )
            }

            // Live Download Progress / Result Status Banner
            when (downloadState) {
                is OfflineMapDownloadState.Downloading -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("offline_download_progress_card"),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = downloadState.packTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "%${downloadState.progressPercent}",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { downloadState.progressPercent / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "${downloadState.completedTiles}/${downloadState.totalTiles} kare · ${OfflineTurkeyMapManager.formatBytes(downloadState.downloadedBytes)}",
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                OutlinedButton(
                                    onClick = onCancelDownload,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("offline_download_cancel_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Durdur")
                                }
                            }
                        }
                    }
                }
                is OfflineMapDownloadState.Completed -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = palette.safeContainer,
                        border = BorderStroke(1.2.dp, palette.safeAccent),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = palette.safeAccent,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "İndirme tamamlandı: ${downloadState.packTitle}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.safeAccent,
                                )
                                Text(
                                    text = "${downloadState.downloadedTiles} yeni · ${downloadState.skippedTiles} mevcut · ${OfflineTurkeyMapManager.formatBytes(downloadState.downloadedBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
                is OfflineMapDownloadState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = palette.alertContainer,
                        border = BorderStroke(1.2.dp, palette.alertAccent),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = downloadState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.alertAccent,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                OfflineMapDownloadState.Idle -> {}
            }

            // Primary Recommended Action: Download Full Turkey Overview (Highways & Cities)
            val trEstMb = remember(turkeyPack) { OfflineTurkeyMapManager.estimateSizeMb(turkeyPack) }
            Button(
                onClick = { onDownloadPack(turkeyPack) },
                enabled = !isDownloading,
                colors = ButtonDefaults.buttonColors(containerColor = palette.safeAccent),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("download_turkey_map_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (storage.isTurkeyOverviewReady) {
                        "Tüm Türkiye'yi Güncelle (~$trEstMb MB)"
                    } else {
                        "Tüm Türkiye'yi İndir (~$trEstMb MB)"
                    },
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Secondary Recommended Action: Current GPS Street-Level Area (±22 km)
            val areaEstMb = remember(currentAreaPack) { OfflineTurkeyMapManager.estimateSizeMb(currentAreaPack) }
            OutlinedButton(
                onClick = onDownloadCurrentArea,
                enabled = !isDownloading,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("download_current_area_map_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MyLocation,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Bulunduğum Bölgeyi İndir · ±22 km (~$areaEstMb MB)",
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // City Street-Level Packs
            Text(
                text = "Şehir Paketleri (Sokak Detayı)",
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )

            cityPacks.chunked(2).forEach { pair ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    pair.forEach { pack ->
                        val estMb = remember(pack) { OfflineTurkeyMapManager.estimateSizeMb(pack) }
                        val cityName = pack.title.substringBefore(" (")
                        OutlinedButton(
                            onClick = { onDownloadPack(pack) },
                            enabled = !isDownloading,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("download_city_${pack.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "$cityName (~$estMb MB)",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            // Clear Cache Button (only if storage has data)
            if (storage.sizeBytes > 0L) {
                OutlinedButton(
                    onClick = onClearOfflineMaps,
                    enabled = !isDownloading,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("clear_offline_maps_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = palette.alertAccent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Çevrimdışı Harita Önbelleğini Temizle",
                        color = palette.alertAccent,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}
