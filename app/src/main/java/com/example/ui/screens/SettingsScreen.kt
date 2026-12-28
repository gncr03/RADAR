package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.model.CameraMode
import com.example.model.CockpitSettings
import com.example.model.CockpitUiState
import com.example.model.GpsStatus
import com.example.model.OfflineMapPack
import com.example.model.SpeedUnit
import com.example.model.ThemeMode
import com.example.model.UpdateUiState
import com.example.model.SharedLocation
import com.example.service.AppUpdateChecker
import com.example.service.SpeedLocationManager
import com.example.ui.components.OfflineMapsSettingsCard
import com.example.ui.components.PhoneToCarSettingsCard
import com.example.ui.theme.CockpitTheme
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.viewmodel.PhoneSyncActionState
import com.example.viewmodel.SharedLocationsUiState
import com.google.firebase.auth.FirebaseUser

@Composable
fun SettingsScreen(
    state: CockpitUiState,
    onRefreshGps: () -> Unit,
    onUpdateSettings: ((CockpitSettings) -> CockpitSettings) -> Unit,
    onCheckUpdates: (String) -> Unit,
    onStartUpdateDownload: () -> Unit,
    onInstallDownloadedApk: (apkPath: String, tagName: String) -> Unit,
    currentUser: FirebaseUser?,
    sharedLocationsState: SharedLocationsUiState?,
    phoneSyncActionState: PhoneSyncActionState?,
    onSendLocationToCar: (String) -> Unit,
    onRouteSharedLocation: (SharedLocation) -> Unit,
    onDeleteSharedLocation: (String) -> Unit,
    onClearPhoneSyncFeedback: () -> Unit,
    onDownloadOfflinePack: (OfflineMapPack) -> Unit,
    onDownloadCurrentAreaOffline: () -> Unit,
    onCancelOfflineDownload: () -> Unit,
    onClearOfflineMaps: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = CockpitTheme.palette

    var repoDraft by remember(state.settings.githubRepo) {
        mutableStateOf(state.settings.githubRepo)
    }

    var hasNotifPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotifPermission = granted
    }

    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) onRefreshGps()
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        item { Spacer(modifier = Modifier.height(4.dp)) }

        item {
            Text(
                text = "Kokpit Ayarları",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        // Offline Turkey Maps Card (download & use without internet in the car)
        item {
            OfflineMapsSettingsCard(
                state = state,
                onUpdateSettings = onUpdateSettings,
                onDownloadPack = onDownloadOfflinePack,
                onDownloadCurrentArea = onDownloadCurrentAreaOffline,
                onCancelDownload = onCancelOfflineDownload,
                onClearOfflineMaps = onClearOfflineMaps,
            )
        }

        // Phone to Car Cloud Location Sync Card
        item {
            PhoneToCarSettingsCard(
                currentUser = currentUser,
                settings = state.settings,
                locationsState = sharedLocationsState,
                actionState = phoneSyncActionState,
                onUpdateSettings = onUpdateSettings,
                onSendToCar = onSendLocationToCar,
                onRouteLocally = onRouteSharedLocation,
                onDeleteLocation = onDeleteSharedLocation,
                onClearFeedback = onClearPhoneSyncFeedback,
            )
        }

        // GitHub Actions Direct OTA Update Card
        item {
            SettingsCard(title = "Doğrudan OTA Güncelleme (GitHub Actions)") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column {
                            Text(
                                text = "Mevcut sürüm: v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE})",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (BuildConfig.GITHUB_REPO.isNotBlank()) {
                                Text(
                                    text = "Otomatik bağlı depo: ${BuildConfig.GITHUB_REPO}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.safeAccent,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = repoDraft,
                    onValueChange = { repoDraft = it },
                    label = { Text("GitHub Depo (kullanici/proje)") },
                    placeholder = { Text(BuildConfig.GITHUB_REPO.ifBlank { "ornek/velodrive" }) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("github_repo_input"),
                )

                Spacer(modifier = Modifier.height(10.dp))

                SettingsToggleRow(
                    label = "Arka planda güncellemeyi otomatik kontrol et",
                    checked = state.settings.autoCheckUpdates,
                    onCheckedChange = { checked ->
                        onUpdateSettings { it.copy(autoCheckUpdates = checked) }
                    },
                )

                SettingsToggleRow(
                    label = "Yeni sürümü otomatik indir ve yüklemeye hazırla",
                    checked = state.settings.autoDownloadUpdates,
                    onCheckedChange = { checked ->
                        onUpdateSettings { it.copy(autoDownloadUpdates = checked) }
                    },
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("enable_update_notif_button"),
                    ) {
                        Icon(imageVector = Icons.Rounded.NotificationsActive, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Güncelleme Bildirimlerine İzin Ver")
                    }
                }

                if (!AppUpdateChecker.canRequestPackageInstalls(context)) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { AppUpdateChecker.openInstallPermissionSettings(context) },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("enable_install_permission_button"),
                    ) {
                        Icon(imageVector = Icons.Rounded.SystemUpdate, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Üzerine Yükleme İznini Aç")
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = {
                        val trimmed = repoDraft.trim()
                        onUpdateSettings { it.copy(githubRepo = trimmed) }
                        onCheckUpdates(trimmed)
                    },
                    enabled = state.updateState !is UpdateUiState.Checking && state.updateState !is UpdateUiState.Downloading,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("check_updates_button"),
                ) {
                    if (state.updateState is UpdateUiState.Checking) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Kontrol ediliyor…")
                    } else {
                        Icon(imageVector = Icons.Rounded.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Güncellemeyi Kontrol Et", fontWeight = FontWeight.Bold)
                    }
                }

                // Live Update Download / Direct In-Place Overwrite Install States
                when (val us = state.updateState) {
                    is UpdateUiState.Available -> {
                        val sizeText = AppUpdateChecker.formatBytes(us.sizeBytes)
                            .takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.safeContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.2.dp, palette.safeAccent),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = "Yeni OTA sürümü hazır: ${us.tagName}$sizeText",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.safeAccent,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = us.notes,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = {
                                        if (us.isApkDirectAsset) onStartUpdateDownload()
                                        else AppUpdateChecker.openDownloadInBrowser(context, us.downloadUrl)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.safeAccent),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("download_update_button"),
                                ) {
                                    Icon(imageVector = Icons.Rounded.Download, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("İndir ve Üzerine Yükle", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    is UpdateUiState.Downloading -> {
                        val bytesLabel = if (us.totalBytes > 0L) {
                            "${AppUpdateChecker.formatBytes(us.downloadedBytes)} / ${AppUpdateChecker.formatBytes(us.totalBytes)} · "
                        } else ""
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "İndiriliyor: ${us.tagName}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "$bytesLabel%${us.progressPercent}",
                                        fontFamily = JetBrainsMonoFamily,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    progress = { us.progressPercent / 100f },
                                    modifier = Modifier.fillMaxWidth().height(8.dp),
                                )
                            }
                        }
                    }
                    is UpdateUiState.ReadyToInstall -> {
                        val sizeText = AppUpdateChecker.formatBytes(us.sizeBytes)
                            .takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.safeContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.5.dp, palette.safeAccent),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = "OTA Paketi Hazır: ${us.tagName}$sizeText",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.safeAccent,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (us.verified) {
                                        "İmza ve paket doğrulandı. Eski uygulama ve verileriniz silinmeden doğrudan üzerine kurulacaktır."
                                    } else {
                                        "Eski uygulama ve verileriniz silinmeden doğrudan üzerine kurulacaktır."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = { onInstallDownloadedApk(us.apkPath, us.tagName) },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.safeAccent),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("install_ready_update_button"),
                                ) {
                                    Icon(imageVector = Icons.Rounded.SystemUpdate, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Şimdi Üzerine Yükle", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    is UpdateUiState.NeedsInstallPermission -> {
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.cautionContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.5.dp, palette.cautionAccent),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = "Kurulum İzni Gerekli (${us.tagName})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.cautionAccent,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "APK indirildi ve doğrulandı. \"Bu kaynaktan izin ver\" ayarını açıp geri döndüğünüzde yükleme otomatik başlar.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = { onInstallDownloadedApk(us.apkPath, us.tagName) },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.cautionAccent),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("grant_install_and_update_button"),
                                ) {
                                    Text("İzin Ver ve Otomatik Yükle", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    is UpdateUiState.UpToDate -> {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = palette.safeAccent,
                            )
                            Text(
                                text = "Uygulamanız güncel (${us.versionLabel}).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.safeAccent,
                            )
                        }
                    }
                    is UpdateUiState.Error -> {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = us.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.alertAccent,
                        )
                    }
                    else -> {}
                }
            }
        }

        // Live GPS Status & Current Location Diagnostics Card
        item {
            SettingsCard(title = "Canlı GPS ve Konum") {
                Text(
                    text = "Durum: ${state.gpsStatusText}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = when (state.gpsStatus) {
                        GpsStatus.ACTIVE -> palette.safeAccent
                        GpsStatus.SEARCHING -> MaterialTheme.colorScheme.primary
                        else -> palette.cautionAccent
                    },
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${state.currentAddress.title} · ${state.currentAddress.subtitle}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = state.gpsCoordinates,
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.gpsStatus == GpsStatus.PERMISSION_NEEDED) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            locationLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                )
                            )
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("settings_grant_gps_button"),
                    ) {
                        Text("Konum İznini Ver", fontWeight = FontWeight.Bold)
                    }
                } else if (state.gpsStatus == GpsStatus.PROVIDER_OFF) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { SpeedLocationManager.openLocationSettings(context) },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("settings_open_location_button"),
                    ) {
                        Text("Cihaz Konum Ayarlarını Aç", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onRefreshGps,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_refresh_gps_button"),
                    ) {
                        Text("GPS Bağlantısını Yenile")
                    }
                }
            }
        }

        item {
            SettingsCard(title = "Görünüm Modu") {
                SegmentedChoiceRow(
                    options = ThemeMode.entries.map { it to it.label },
                    selected = state.settings.themeMode,
                    onSelect = { mode -> onUpdateSettings { it.copy(themeMode = mode) } },
                )
            }
        }

        item {
            SettingsCard(title = "Navigasyon Perspektifi") {
                SegmentedChoiceRow(
                    options = listOf(
                        CameraMode.PERSPECTIVE_3D to "Sygic 3D",
                        CameraMode.TOP_DOWN_2D to "2D Kuşbakışı",
                    ),
                    selected = state.settings.cameraMode,
                    onSelect = { mode -> onUpdateSettings { it.copy(cameraMode = mode) } },
                )
            }
        }

        item {
            SettingsCard(title = "Hız Birimi") {
                SegmentedChoiceRow(
                    options = SpeedUnit.entries.map { it to it.label },
                    selected = state.settings.speedUnit,
                    onSelect = { unit -> onUpdateSettings { it.copy(speedUnit = unit) } },
                )
            }
        }

        item {
            SettingsCard(title = "Radar Uyarı Mesafesi") {
                SegmentedChoiceRow(
                    options = listOf(300, 600, 900, 1200).map { it to "${it}m" },
                    selected = state.settings.radarAlertDistanceM,
                    onSelect = { dist -> onUpdateSettings { it.copy(radarAlertDistanceM = dist) } },
                )
            }
        }

        item {
            SettingsCard(title = "Hız Limiti Toleransı") {
                SegmentedChoiceRow(
                    options = listOf(0, 5, 10).map { it to "+$it" },
                    selected = state.settings.speedToleranceKmh,
                    onSelect = { tol -> onUpdateSettings { it.copy(speedToleranceKmh = tol) } },
                )
            }
        }

        item {
            SettingsCard(title = "Uyarı Kanalları") {
                SettingsToggleRow(
                    label = "Sesli Uyarı (Türkçe TTS)",
                    checked = state.settings.voiceAlertsEnabled,
                    onCheckedChange = { checked ->
                        onUpdateSettings { it.copy(voiceAlertsEnabled = checked) }
                    },
                )
                SettingsToggleRow(
                    label = "Akustik Bip Sesi",
                    checked = state.settings.soundAlertsEnabled,
                    onCheckedChange = { checked ->
                        onUpdateSettings { it.copy(soundAlertsEnabled = checked) }
                    },
                )
                SettingsToggleRow(
                    label = "Titreşim Uyarısı (Haptik)",
                    checked = state.settings.hapticAlertsEnabled,
                    onCheckedChange = { checked ->
                        onUpdateSettings { it.copy(hapticAlertsEnabled = checked) }
                    },
                )
            }
        }

        item { Spacer(modifier = Modifier.height(92.dp)) }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun <T> SegmentedChoiceRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("setting_choice_$label")
                    .clickable { onSelect(value) },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
