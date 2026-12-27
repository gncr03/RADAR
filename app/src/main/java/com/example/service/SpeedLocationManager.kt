package com.example.service

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import java.util.Locale

data class GpsReading(
    val speedKmh: Float,
    val bearing: Float,
    val latitude: Double,
    val longitude: Double,
)

class SpeedLocationManager(
    private val context: Context,
    private val onLocationUpdate: (GpsReading) -> Unit,
    private val onStatusChange: (String) -> Unit,
) {
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private var isListening = false

    private val listener = LocationListener { location: Location ->
        val speedKmh = if (location.hasSpeed()) location.speed * 3.6f else 0f
        onLocationUpdate(
            GpsReading(
                speedKmh = speedKmh.coerceAtLeast(0f),
                bearing = if (location.hasBearing()) location.bearing else 0f,
                latitude = location.latitude,
                longitude = location.longitude,
            )
        )
        onStatusChange("GPS Aktif")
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

    @SuppressLint("MissingPermission")
    fun startUpdates(): Boolean {
        if (!hasLocationPermission()) {
            onStatusChange("Konum izni gerekli")
            return false
        }
        val lm = locationManager ?: run {
            onStatusChange("GPS bulunamadı")
            return false
        }
        stopUpdates()
        return runCatching {
            val provider = when {
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                else -> null
            }
            if (provider == null) {
                onStatusChange("Konum kapalı")
                false
            } else {
                lm.requestLocationUpdates(provider, 1000L, 1f, listener, Looper.getMainLooper())
                lm.getLastKnownLocation(provider)?.let { last ->
                    onLocationUpdate(
                        GpsReading(
                            speedKmh = if (last.hasSpeed()) last.speed * 3.6f else 0f,
                            bearing = if (last.hasBearing()) last.bearing else 0f,
                            latitude = last.latitude,
                            longitude = last.longitude,
                        )
                    )
                }
                isListening = true
                onStatusChange("GPS Aranıyor…")
                true
            }
        }.getOrElse {
            onStatusChange("GPS başlatılamadı")
            false
        }
    }

    fun stopUpdates() {
        if (!isListening) return
        runCatching { locationManager?.removeUpdates(listener) }
        isListening = false
    }

    companion object {
        fun formatCoords(lat: Double, lon: Double): String {
            val latDir = if (lat >= 0) "K" else "G"
            val lonDir = if (lon >= 0) "D" else "B"
            return String.format(
                Locale.US,
                "%.4f° %s, %.4f° %s",
                kotlin.math.abs(lat),
                latDir,
                kotlin.math.abs(lon),
                lonDir,
            )
        }
    }
}
