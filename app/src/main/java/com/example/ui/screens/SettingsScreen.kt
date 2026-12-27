package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.model.CameraMode
import com.example.model.CockpitSettings
import com.example.model.CockpitUiState
import com.example.model.DrivingMode
import com.example.model.SpeedUnit
import com.example.model.ThemeMode
import com.example.ui.theme.JetBrainsMonoFamily

@Composable
fun SettingsScreen(
    state: CockpitUiState,
    onSetDrivingMode: (DrivingMode) -> Unit,
    onUpdateSettings: ((CockpitSettings) -> CockpitSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) onSetDrivingMode(DrivingMode.LIVE_GPS)
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        item { Spacer(modifier = Modifier.height(4.dp)) }

        item {
            Text(text = "Kokpit Ayarları", style = MaterialTheme.typography.headlineMedium)
        }

        // Driving Source: Simulation vs Real GPS
        item {
            SettingsCard(title = "Hız ve Konum Kaynağı") {
                SegmentedChoiceRow(
                    options = listOf(DrivingMode.SIMULATION to "Simülasyon", DrivingMode.LIVE_GPS to "Canlı GPS"),
                    selected = state.drivingMode,
                    onSelect = { mode ->
                        if (mode == DrivingMode.LIVE_GPS) {
                            val hasFine = ContextCompat.checkSelfPermission(
                                context, Manifest.permission.ACCESS_FINE_LOCATION
                            ) == PackageManager.PERMISSION_GRANTED
                            val hasCoarse = ContextCompat.checkSelfPermission(
                                context, Manifest.permission.ACCESS_COARSE_LOCATION
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasFine || hasCoarse) {
                                onSetDrivingMode(DrivingMode.LIVE_GPS)
                            } else {
                                locationLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                    )
                                )
                            }
                        } else {
                            onSetDrivingMode(DrivingMode.SIMULATION)
                        }
                    },
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (state.drivingMode == DrivingMode.LIVE_GPS) {
                        "Durum: ${state.gpsStatusText} · ${state.gpsCoordinates}"
                    } else {
                        "İç mekân ve güvenli test için demo sürüş simülasyonu aktif."
                    },
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Theme Mode (Dark / Light / System)
        item {
            SettingsCard(title = "Görünüm Modu") {
                SegmentedChoiceRow(
                    options = ThemeMode.entries.map { it to it.label },
                    selected = state.settings.themeMode,
                    onSelect = { mode -> onUpdateSettings { it.copy(themeMode = mode) } },
                )
            }
        }

        // 3D Camera Mode
        item {
            SettingsCard(title = "Navigasyon Perspektifi") {
                SegmentedChoiceRow(
                    options = listOf(
                        CameraMode.PERSPECTIVE_3D to "3D Perspektif",
                        CameraMode.TOP_DOWN_2D to "2D Kuşbakışı",
                    ),
                    selected = state.settings.cameraMode,
                    onSelect = { mode -> onUpdateSettings { it.copy(cameraMode = mode) } },
                )
            }
        }

        // Speed Unit
        item {
            SettingsCard(title = "Hız Birimi") {
                SegmentedChoiceRow(
                    options = SpeedUnit.entries.map { it to it.label },
                    selected = state.settings.speedUnit,
                    onSelect = { unit -> onUpdateSettings { it.copy(speedUnit = unit) } },
                )
            }
        }

        // Radar Alert Distance
        item {
            SettingsCard(title = "Radar Uyarı Mesafesi") {
                SegmentedChoiceRow(
                    options = listOf(300, 600, 900, 1200).map { it to "${it}m" },
                    selected = state.settings.radarAlertDistanceM,
                    onSelect = { dist -> onUpdateSettings { it.copy(radarAlertDistanceM = dist) } },
                )
            }
        }

        // Speed Tolerance
        item {
            SettingsCard(title = "Hız Limiti Toleransı") {
                SegmentedChoiceRow(
                    options = listOf(0, 5, 10).map { it to "+$it" },
                    selected = state.settings.speedToleranceKmh,
                    onSelect = { tol -> onUpdateSettings { it.copy(speedToleranceKmh = tol) } },
                )
            }
        }

        // Alert Channels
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
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
