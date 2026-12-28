package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.CameraMode
import com.example.model.CockpitSettings
import com.example.model.SpeedUnit
import com.example.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.cockpitDataStore by preferencesDataStore(name = "velodrive_prefs")

class CockpitPreferences(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SPEED_UNIT = stringPreferencesKey("speed_unit")
        val VOICE_ALERTS = booleanPreferencesKey("voice_alerts")
        val SOUND_ALERTS = booleanPreferencesKey("sound_alerts")
        val HAPTIC_ALERTS = booleanPreferencesKey("haptic_alerts")
        val RADAR_DISTANCE = intPreferencesKey("radar_distance_m")
        val SPEED_TOLERANCE = intPreferencesKey("speed_tolerance_kmh")
        val CAMERA_MODE = stringPreferencesKey("camera_mode")
        val GITHUB_REPO = stringPreferencesKey("github_repo")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val AUTO_DOWNLOAD_UPDATES = booleanPreferencesKey("auto_download_updates")
        val RECEIVE_SHARED_LOCATIONS = booleanPreferencesKey("receive_shared_locations")
        val AUTO_ROUTE_SHARED_LOCATIONS = booleanPreferencesKey("auto_route_shared_locations")
        val OFFLINE_MAP_MODE = booleanPreferencesKey("offline_map_mode")
    }

    val settingsFlow: Flow<CockpitSettings> = context.cockpitDataStore.data
        .catch { e ->
            if (e is IOException) emit(androidx.datastore.preferences.core.emptyPreferences())
            else throw e
        }
        .map { prefs ->
            CockpitSettings(
                themeMode = runCatching {
                    ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name)
                }.getOrDefault(ThemeMode.DARK),
                speedUnit = runCatching {
                    SpeedUnit.valueOf(prefs[Keys.SPEED_UNIT] ?: SpeedUnit.KMH.name)
                }.getOrDefault(SpeedUnit.KMH),
                voiceAlertsEnabled = prefs[Keys.VOICE_ALERTS] ?: true,
                soundAlertsEnabled = prefs[Keys.SOUND_ALERTS] ?: true,
                hapticAlertsEnabled = prefs[Keys.HAPTIC_ALERTS] ?: true,
                radarAlertDistanceM = prefs[Keys.RADAR_DISTANCE] ?: 600,
                speedToleranceKmh = prefs[Keys.SPEED_TOLERANCE] ?: 5,
                cameraMode = runCatching {
                    CameraMode.valueOf(prefs[Keys.CAMERA_MODE] ?: CameraMode.PERSPECTIVE_3D.name)
                }.getOrDefault(CameraMode.PERSPECTIVE_3D),
                githubRepo = (prefs[Keys.GITHUB_REPO] ?: "").ifBlank { com.example.BuildConfig.GITHUB_REPO },
                autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
                autoDownloadUpdates = prefs[Keys.AUTO_DOWNLOAD_UPDATES] ?: true,
                receiveSharedLocations = prefs[Keys.RECEIVE_SHARED_LOCATIONS] ?: true,
                autoRouteSharedLocations = prefs[Keys.AUTO_ROUTE_SHARED_LOCATIONS] ?: true,
                offlineMapMode = prefs[Keys.OFFLINE_MAP_MODE] ?: false,
            )
        }

    suspend fun saveSettings(settings: CockpitSettings) {
        context.cockpitDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = settings.themeMode.name
            prefs[Keys.SPEED_UNIT] = settings.speedUnit.name
            prefs[Keys.VOICE_ALERTS] = settings.voiceAlertsEnabled
            prefs[Keys.SOUND_ALERTS] = settings.soundAlertsEnabled
            prefs[Keys.HAPTIC_ALERTS] = settings.hapticAlertsEnabled
            prefs[Keys.RADAR_DISTANCE] = settings.radarAlertDistanceM
            prefs[Keys.SPEED_TOLERANCE] = settings.speedToleranceKmh
            prefs[Keys.CAMERA_MODE] = settings.cameraMode.name
            prefs[Keys.GITHUB_REPO] = settings.githubRepo
            prefs[Keys.AUTO_CHECK_UPDATES] = settings.autoCheckUpdates
            prefs[Keys.AUTO_DOWNLOAD_UPDATES] = settings.autoDownloadUpdates
            prefs[Keys.RECEIVE_SHARED_LOCATIONS] = settings.receiveSharedLocations
            prefs[Keys.AUTO_ROUTE_SHARED_LOCATIONS] = settings.autoRouteSharedLocations
            prefs[Keys.OFFLINE_MAP_MODE] = settings.offlineMapMode
        }
    }
}
