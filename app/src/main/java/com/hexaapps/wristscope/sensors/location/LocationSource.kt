package com.hexaapps.wristscope.sensors.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.HandlerThread
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.hexaapps.wristscope.domain.calculations.LocationFix
import com.hexaapps.wristscope.sensors.SensorException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

interface LocationSource {
    val isAvailable: Boolean
    val description: String

    /** False when location is switched off in system settings. */
    val isEnabled: Boolean
    fun fixes(intervalMs: Long): Flow<LocationFix>
}

/** Fused location where Google Play services exist, otherwise the platform GNSS provider. */
class DeviceLocationSource(private val context: Context) : LocationSource {
    private val manager = context.getSystemService(LocationManager::class.java)
    private val hasGnss: Boolean
        get() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS)
    private val hasFused: Boolean by lazy {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    }

    // A watch without its own GNSS can still get fixes from a paired phone through the fused provider.
    override val isAvailable: Boolean
        get() = hasGnss || (hasFused && context.packageManager.hasSystemFeature(PackageManager.FEATURE_LOCATION))

    override val description: String
        get() = when {
            hasFused && hasGnss -> "Fused location with onboard GNSS"
            hasFused -> "Fused location, no onboard GNSS"
            else -> "Onboard GNSS"
        }

    override val isEnabled: Boolean get() = manager.isLocationEnabled

    override fun fixes(intervalMs: Long): Flow<LocationFix> {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            throw SensorException("Precise location permission is not granted")
        }
        return if (hasFused) fused(intervalMs) else platform(intervalMs)
    }

    @SuppressLint("MissingPermission")
    private fun fused(intervalMs: Long): Flow<LocationFix> = callbackFlow {
        val thread = HandlerThread("wristscope-location").apply { start() }
        val client = LocationServices.getFusedLocationProviderClient(context)
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.locations.forEach { trySend(it.toFix()) }
            }
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(intervalMs / 2)
            .setWaitForAccurateLocation(false)
            .build()
        client.requestLocationUpdates(request, callback, thread.looper)
            .addOnFailureListener { close(SensorException("Location updates were refused", it)) }
        awaitClose {
            client.removeLocationUpdates(callback)
            thread.quitSafely()
        }
    }

    @SuppressLint("MissingPermission")
    private fun platform(intervalMs: Long): Flow<LocationFix> = callbackFlow {
        val thread = HandlerThread("wristscope-gnss").apply { start() }
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                trySend(location.toFix())
            }

            // Abstract on API 30, so these must exist even though they do nothing.
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
            @Deprecated("Required by API 30")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, intervalMs, 0f, listener, thread.looper)
        awaitClose {
            manager.removeUpdates(listener)
            thread.quitSafely()
        }
    }

    private fun Location.toFix() = LocationFix(
        latitude = latitude,
        longitude = longitude,
        elapsedMs = elapsedRealtimeNanos / 1_000_000,
        horizontalAccuracyM = if (hasAccuracy()) accuracy.toDouble() else null,
        speedMps = if (hasSpeed()) speed.toDouble() else null,
        speedAccuracyMps = if (hasSpeedAccuracy()) speedAccuracyMetersPerSecond.toDouble() else null,
    )
}
