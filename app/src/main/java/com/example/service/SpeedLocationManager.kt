package com.example.service

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.model.GpsStatus
import java.util.Locale

data class GpsReading(
    val speedKmh: Float,
    val bearing: Float,
    val hasBearing: Boolean,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val altitudeMeters: Double?,
    val provider: String,
)

class SpeedLocationManager(
    private val context: Context,
    private val onLocationUpdate: (GpsReading) -> Unit,
    private val onStatusChange: (GpsStatus, String) -> Unit,
) {
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private var isListening = false
    private var lastBestLocation: Location? = null

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            // Prefer GPS or more accurate/newer fixes over stale coarse network fixes
            val prev = lastBestLocation
            val isBetter = prev == null ||
                location.provider == LocationManager.GPS_PROVIDER ||
                (location.accuracy < prev.accuracy) ||
                (location.time - prev.time > 10_000L)

            if (!isBetter) return
            lastBestLocation = location

            val rawSpeedKmh = if (location.hasSpeed()) location.speed * 3.6f else 0f
            // Filter tiny GPS jitter when parked
            val speedKmh = if (rawSpeedKmh < 2.2f) 0f else rawSpeedKmh
            val hasBearing = location.hasBearing() && speedKmh >= 4f

            onLocationUpdate(
                GpsReading(
                    speedKmh = speedKmh.coerceAtLeast(0f),
                    bearing = if (hasBearing) location.bearing else (prev?.bearing ?: 0f),
                    hasBearing = hasBearing,
                    latitude = location.latitude,
                    longitude = location.longitude,
                    accuracyMeters = if (location.hasAccuracy()) location.accuracy else 99f,
                    altitudeMeters = if (location.hasAltitude()) location.altitude else null,
                    provider = location.provider ?: "gps",
                )
            )
            val label = if (location.provider == LocationManager.GPS_PROVIDER) {
                "GPS Aktif (±${location.accuracy.toInt()} m)"
            } else {
                "Ağ Konumu (±${location.accuracy.toInt()} m)"
            }
            onStatusChange(GpsStatus.ACTIVE, label)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

        override fun onProviderEnabled(provider: String) {
            if (hasLocationPermission()) {
                onStatusChange(GpsStatus.SEARCHING, "GPS aranıyor…")
                startUpdates()
            }
        }

        override fun onProviderDisabled(provider: String) {
            if (!isAnyProviderEnabled()) {
                onStatusChange(GpsStatus.PROVIDER_OFF, "Cihaz konumu kapalı")
            }
        }
    }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun isAnyProviderEnabled(): Boolean {
        val lm = locationManager ?: return false
        return runCatching {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun startUpdates(): Boolean {
        if (!hasLocationPermission()) {
            onStatusChange(GpsStatus.PERMISSION_NEEDED, "Konum izni gerekli")
            return false
        }
        val lm = locationManager ?: run {
            onStatusChange(GpsStatus.PROVIDER_OFF, "GPS donanımı bulunamadı")
            return false
        }
        stopUpdates()
        return runCatching {
            val gpsEnabled = lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
            val netEnabled = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)

            if (!gpsEnabled && !netEnabled) {
                onStatusChange(GpsStatus.PROVIDER_OFF, "Konum servisi kapalı")
                return@runCatching false
            }

            if (gpsEnabled) {
                lm.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    1000L,
                    1f,
                    listener,
                    Looper.getMainLooper(),
                )
            }
            if (netEnabled) {
                lm.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    2500L,
                    5f,
                    listener,
                    Looper.getMainLooper(),
                )
            }

            // Deliver best cached fix immediately so standby mode displays location right away
            val lastGps = if (gpsEnabled) lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) else null
            val lastNet = if (netEnabled) lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) else null
            val bestLast = when {
                lastGps != null && lastNet != null -> if (lastGps.time >= lastNet.time) lastGps else lastNet
                lastGps != null -> lastGps
                else -> lastNet
            }

            isListening = true
            if (bestLast != null) {
                lastBestLocation = bestLast
                val rawSpeed = if (bestLast.hasSpeed()) bestLast.speed * 3.6f else 0f
                val speedKmh = if (rawSpeed < 2.2f) 0f else rawSpeed
                onLocationUpdate(
                    GpsReading(
                        speedKmh = speedKmh,
                        bearing = if (bestLast.hasBearing()) bestLast.bearing else 0f,
                        hasBearing = bestLast.hasBearing(),
                        latitude = bestLast.latitude,
                        longitude = bestLast.longitude,
                        accuracyMeters = if (bestLast.hasAccuracy()) bestLast.accuracy else 99f,
                        altitudeMeters = if (bestLast.hasAltitude()) bestLast.altitude else null,
                        provider = bestLast.provider ?: "cached",
                    )
                )
                onStatusChange(GpsStatus.ACTIVE, "Konum alındı (±${bestLast.accuracy.toInt()} m)")
            } else {
                onStatusChange(GpsStatus.SEARCHING, "GPS uyduları aranıyor…")
            }
            true
        }.getOrElse {
            onStatusChange(GpsStatus.PROVIDER_OFF, "GPS başlatılamadı")
            false
        }
    }

    fun stopUpdates() {
        if (!isListening) return
        runCatching { locationManager?.removeUpdates(listener) }
        isListening = false
    }

    companion object {
        fun openLocationSettings(context: Context) {
            runCatching {
                val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
            }
        }

        fun formatCoords(lat: Double, lon: Double): String {
            val latDir = if (lat >= 0) "K" else "G"
            val lonDir = if (lon >= 0) "D" else "B"
            return String.format(
                Locale.US,
                "%.5f° %s, %.5f° %s",
                kotlin.math.abs(lat),
                latDir,
                kotlin.math.abs(lon),
                lonDir,
            )
        }
    }
}
