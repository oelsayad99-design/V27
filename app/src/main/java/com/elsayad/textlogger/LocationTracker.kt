package com.elsayad.textlogger

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LocationTracker {

    private var locationManager: LocationManager? = null
    private var isTracking = false

    private val locationListener = object : LocationListener {
        private var appContext: Context? = null

        fun attachContext(context: Context) {
            appContext = context.applicationContext
        }

        override fun onLocationChanged(location: Location) {
            appContext?.let { recordLocation(it, location) }
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    fun hasLocationPermission(context: Context): Boolean {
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

    @SuppressLint("MissingPermission")
    fun startTracking(context: Context) {
        val appCtx = context.applicationContext
        if (!hasLocationPermission(appCtx)) return

        val lm = appCtx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        locationManager = lm
        locationListener.attachContext(appCtx)

        if (!isTracking) {
            try {
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    lm.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER,
                        60_000L,
                        10f,
                        locationListener,
                        Looper.getMainLooper()
                    )
                }
            } catch (_: Exception) {
            }

            try {
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    lm.requestLocationUpdates(
                        LocationManager.NETWORK_PROVIDER,
                        60_000L,
                        10f,
                        locationListener,
                        Looper.getMainLooper()
                    )
                }
            } catch (_: Exception) {
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    if (lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)) {
                        lm.requestLocationUpdates(
                            LocationManager.FUSED_PROVIDER,
                            60_000L,
                            10f,
                            locationListener,
                            Looper.getMainLooper()
                        )
                    }
                } catch (_: Exception) {
                }
            }

            isTracking = true
        }

        captureLastKnownLocation(appCtx)?.let { recordLocation(appCtx, it) }
    }

    fun stopTracking() {
        if (!isTracking) return
        try {
            locationManager?.removeUpdates(locationListener)
        } catch (_: Exception) {
        }
        isTracking = false
    }

    @SuppressLint("MissingPermission")
    fun captureLastKnownLocation(context: Context): Location? {
        val appCtx = context.applicationContext
        if (!hasLocationPermission(appCtx)) return null
        val lm = appCtx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null

        val providers = mutableListOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            providers.add(0, LocationManager.FUSED_PROVIDER)
        }

        var bestLocation: Location? = null
        for (provider in providers) {
            try {
                val loc = lm.getLastKnownLocation(provider) ?: continue
                if (bestLocation == null || loc.time > bestLocation.time) {
                    bestLocation = loc
                }
            } catch (_: Exception) {
            }
        }
        return bestLocation
    }

    fun formatLocationLine(location: Location): String {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(location.time))
        val lat = String.format(Locale.US, "%.6f", location.latitude)
        val lon = String.format(Locale.US, "%.6f", location.longitude)
        val acc = String.format(Locale.US, "%.1f", location.accuracy)
        val provider = location.provider ?: "unknown"
        return "[$ts] lat=$lat, lon=$lon, acc=${acc}m, provider=$provider | https://maps.google.com/?q=$lat,$lon\n"
    }

    fun recordLocation(context: Context, location: Location) {
        val line = formatLocationLine(location)
        PrefsManager.appendLocationLine(context, line)
        PrefsManager(context).lastLocationSummary = line.trim()
    }
}
