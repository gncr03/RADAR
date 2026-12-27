package com.example.service

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.Surface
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
    val timestampMs: Long = SystemClock.elapsedRealtime(),
)

class SpeedLocationManager(
    private val context: Context,
    private val onLocationUpdate: (GpsReading) -> Unit,
    private val onStatusChange: (GpsStatus, String) -> Unit,
    private val onLiveHeading: ((Float) -> Unit)? = null,
) {
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val displayManager = context.getSystemService(DisplayManager::class.java)

    private var isListening = false
    private var isSensorListening = false
    private var lastBestLocation: Location? = null
    private var lastGpsBearingTimeMs = 0L
    private var lastGpsBearingDeg = 0f
    private var lastSpeedKmh = 0f
    private var lastSensorEmitMs = 0L
    private var smoothedSensorHeading = Float.NaN

    // Sensor fusion buffers
    private val rotationMatrix = FloatArray(9)
    private val remappedMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private val accelValues = FloatArray(3)
    private val magValues = FloatArray(3)
    private var hasAccel = false
    private var hasMag = false

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val nowMs = SystemClock.elapsedRealtime()
            // Cap sensor heading emissions to ~25Hz to keep head units crisp & low CPU
            if (nowMs - lastSensorEmitMs < 40L) return

            // When cruising fast (>= 12 km/h) with fresh GPS bearing (< 4s), trust GPS bearing over magnetic compass
            if (lastSpeedKmh >= 12f && (nowMs - lastGpsBearingTimeMs) < 4000L) return

            val ok = when (event.sensor.type) {
                Sensor.TYPE_ROTATION_VECTOR -> {
                    SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                    true
                }
                Sensor.TYPE_ACCELEROMETER -> {
                    System.arraycopy(event.values, 0, accelValues, 0, 3)
                    hasAccel = true
                    if (hasMag) SensorManager.getRotationMatrix(rotationMatrix, null, accelValues, magValues) else false
                }
                Sensor.TYPE_MAGNETIC_FIELD -> {
                    System.arraycopy(event.values, 0, magValues, 0, 3)
                    hasMag = true
                    if (hasAccel) SensorManager.getRotationMatrix(rotationMatrix, null, accelValues, magValues) else false
                }
                else -> false
            }
            if (!ok) return

            val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
            val (axisX, axisY) = when (rotation) {
                Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
            }
            SensorManager.remapCoordinateSystem(rotationMatrix, axisX, axisY, remappedMatrix)
            SensorManager.getOrientation(remappedMatrix, orientationAngles)
            val rawAzimuthDeg = ((Math.toDegrees(orientationAngles[0].toDouble()) + 360.0) % 360.0).toFloat()

            smoothedSensorHeading = if (smoothedSensorHeading.isNaN()) {
                rawAzimuthDeg
            } else {
                val delta = shortestAngleDelta(smoothedSensorHeading, rawAzimuthDeg)
                if (kotlin.math.abs(delta) < 0.7f) return // ignore micro jitter
                ((smoothedSensorHeading + delta * 0.35f) + 360f) % 360f
            }

            lastSensorEmitMs = nowMs
            onLiveHeading?.invoke(smoothedSensorHeading)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val nowMs = SystemClock.elapsedRealtime()
            val prev = lastBestLocation
            val isBetter = prev == null ||
                location.provider == LocationManager.GPS_PROVIDER ||
                (location.accuracy < prev.accuracy) ||
                (location.time - prev.time > 4_000L)

            if (!isBetter) return
            lastBestLocation = location

            val rawSpeedKmh = when {
                location.hasSpeed() -> location.speed * 3.6f
                prev != null && location.time > prev.time -> {
                    val dtSec = ((location.time - prev.time) / 1000f).coerceAtLeast(0.25f)
                    val distM = prev.distanceTo(location)
                    if (distM < 120f) (distM / dtSec) * 3.6f else 0f
                }
                else -> 0f
            }
            val cleanedSpeed = if (rawSpeedKmh < 1.8f) 0f else rawSpeedKmh
            // Crisp EMA smoothing: responsive to acceleration/braking while removing single-tick spikes
            lastSpeedKmh = if (cleanedSpeed == 0f) 0f else if (lastSpeedKmh == 0f) cleanedSpeed else {
                lastSpeedKmh * 0.35f + cleanedSpeed * 0.65f
            }

            val computedBearing = when {
                location.hasBearing() && lastSpeedKmh >= 3.2f -> {
                    lastGpsBearingTimeMs = nowMs
                    lastGpsBearingDeg = location.bearing
                    location.bearing
                }
                prev != null && prev.distanceTo(location) >= 2.5f && lastSpeedKmh >= 2.5f -> {
                    val b = (prev.bearingTo(location) + 360f) % 360f
                    lastGpsBearingTimeMs = nowMs
                    lastGpsBearingDeg = b
                    b
                }
                !smoothedSensorHeading.isNaN() -> smoothedSensorHeading
                else -> lastGpsBearingDeg
            }

            val hasBearing = lastSpeedKmh >= 2.5f || !smoothedSensorHeading.isNaN() || location.hasBearing()

            onLocationUpdate(
                GpsReading(
                    speedKmh = lastSpeedKmh.coerceAtLeast(0f),
                    bearing = computedBearing,
                    hasBearing = hasBearing,
                    latitude = location.latitude,
                    longitude = location.longitude,
                    accuracyMeters = if (location.hasAccuracy()) location.accuracy else 99f,
                    altitudeMeters = if (location.hasAltitude()) location.altitude else null,
                    provider = location.provider ?: "gps",
                    timestampMs = nowMs,
                )
            )
            if (hasBearing && lastSpeedKmh >= 8f) {
                onLiveHeading?.invoke(computedBearing)
            }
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
        startHeadingSensors()
        return runCatching {
            val gpsEnabled = lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
            val netEnabled = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)

            if (!gpsEnabled && !netEnabled) {
                onStatusChange(GpsStatus.PROVIDER_OFF, "Konum servisi kapalı")
                return@runCatching false
            }

            if (gpsEnabled) {
                // High-frequency real-time automotive GPS rate (250ms, 0m) for zero sluggishness
                lm.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    250L,
                    0f,
                    listener,
                    Looper.getMainLooper(),
                )
            }
            if (netEnabled) {
                lm.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    1500L,
                    2f,
                    listener,
                    Looper.getMainLooper(),
                )
            }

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
                val speedKmh = if (rawSpeed < 1.8f) 0f else rawSpeed
                lastSpeedKmh = speedKmh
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
                        timestampMs = SystemClock.elapsedRealtime(),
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

    private fun startHeadingSensors() {
        val sm = sensorManager ?: return
        if (isSensorListening) return
        val rotSensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (rotSensor != null) {
            sm.registerListener(sensorListener, rotSensor, SensorManager.SENSOR_DELAY_GAME)
            isSensorListening = true
        } else {
            val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            val mag = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
            if (accel != null && mag != null) {
                sm.registerListener(sensorListener, accel, SensorManager.SENSOR_DELAY_GAME)
                sm.registerListener(sensorListener, mag, SensorManager.SENSOR_DELAY_GAME)
                isSensorListening = true
            }
        }
    }

    fun stopUpdates() {
        if (isListening) {
            runCatching { locationManager?.removeUpdates(listener) }
            isListening = false
        }
        if (isSensorListening) {
            runCatching { sensorManager?.unregisterListener(sensorListener) }
            isSensorListening = false
        }
    }

    companion object {
        fun shortestAngleDelta(fromDeg: Float, toDeg: Float): Float {
            return ((toDeg - fromDeg + 540f) % 360f) - 180f
        }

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
