package com.orca.k2001n.launcher.helper

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

/**
 * Mengelola pembacaan kecepatan GPS real-time (km/jam) menggunakan LocationManager.
 * Kompatibel penuh dengan Android 7.1 (API 25) hingga API 30+.
 */
class SpeedometerManager(
    private val context: Context,
    private val listener: Callback
) {

    enum class GpsState {
        PERMISSION_NEEDED,
        PROVIDER_UNAVAILABLE,
        GPS_DISABLED,
        SEARCHING,
        ACTIVE
    }

    interface Callback {
        fun onSpeedUpdated(speedKmh: Int, accuracyMeters: Int?, state: GpsState)
    }

    private val locationManager: LocationManager? =
        context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isListening = false

    private val staleFixRunnable = Runnable {
        if (isListening) {
            listener.onSpeedUpdated(0, null, GpsState.SEARCHING)
        }
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            mainHandler.removeCallbacks(staleFixRunnable)
            mainHandler.postDelayed(staleFixRunnable, STALE_FIX_TIMEOUT_MS)

            val rawKmh = if (location.hasSpeed()) location.speed * 3.6f else 0f
            // Filter drift GPS saat kendaraan berhenti
            val filteredKmh = if (rawKmh < MIN_SPEED_THRESHOLD_KMH) 0 else rawKmh.roundToInt()
            val accuracy = if (location.hasAccuracy()) location.accuracy.roundToInt() else null

            listener.onSpeedUpdated(filteredKmh, accuracy, GpsState.ACTIVE)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
            // Diperlukan agar kompatibel dengan Android 7.1 (API 25)
        }

        override fun onProviderEnabled(provider: String) {
            if (provider == LocationManager.GPS_PROVIDER) {
                listener.onSpeedUpdated(0, null, GpsState.SEARCHING)
            }
        }

        override fun onProviderDisabled(provider: String) {
            if (provider == LocationManager.GPS_PROVIDER) {
                mainHandler.removeCallbacks(staleFixRunnable)
                listener.onSpeedUpdated(0, null, GpsState.GPS_DISABLED)
            }
        }
    }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun start() {
        if (!hasLocationPermission()) {
            listener.onSpeedUpdated(0, null, GpsState.PERMISSION_NEEDED)
            return
        }

        val lm = locationManager
        if (lm == null || !lm.allProviders.contains(LocationManager.GPS_PROVIDER)) {
            listener.onSpeedUpdated(0, null, GpsState.PROVIDER_UNAVAILABLE)
            return
        }

        if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            listener.onSpeedUpdated(0, null, GpsState.GPS_DISABLED)
            return
        }

        if (isListening) return

        try {
            lm.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                UPDATE_INTERVAL_MS,
                0f,
                locationListener,
                Looper.getMainLooper()
            )
            isListening = true
            listener.onSpeedUpdated(0, null, GpsState.SEARCHING)
        } catch (_: SecurityException) {
            listener.onSpeedUpdated(0, null, GpsState.PERMISSION_NEEDED)
        } catch (_: IllegalArgumentException) {
            listener.onSpeedUpdated(0, null, GpsState.PROVIDER_UNAVAILABLE)
        }
    }

    fun stop() {
        mainHandler.removeCallbacks(staleFixRunnable)
        if (!isListening) return
        try {
            locationManager?.removeUpdates(locationListener)
        } catch (_: SecurityException) {
            // Abaikan jika izin dicabut saat pause
        } finally {
            isListening = false
        }
    }

    companion object {
        private const val UPDATE_INTERVAL_MS = 1000L
        private const val STALE_FIX_TIMEOUT_MS = 10_000L
        private const val MIN_SPEED_THRESHOLD_KMH = 1.5f
    }
}
