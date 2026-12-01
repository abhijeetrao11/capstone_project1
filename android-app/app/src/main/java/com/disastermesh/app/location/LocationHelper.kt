package com.disastermesh.app.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class GpsCoordinates(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val capturedAtMs: Long
)

sealed interface LocationResult {
    data class Success(val coordinates: GpsCoordinates) : LocationResult
    data object PermissionDenied : LocationResult
    data object GpsUnavailable : LocationResult
    data class Error(val message: String) : LocationResult
}

class LocationHelper(private val context: Context) {

    private val fusedClient = LocationServices.getFusedLocationProviderClient(context)
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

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

    fun isGpsEnabled(): Boolean {
        val mgr = locationManager ?: return false
        return mgr.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
            mgr.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }

    @SuppressLint("MissingPermission")
    suspend fun getBestCurrentLocation(): LocationResult {
        if (!hasLocationPermission()) {
            return LocationResult.PermissionDenied
        }
        if (!isGpsEnabled()) {
            return LocationResult.GpsUnavailable
        }

        // Try fresh high-accuracy location first, fall back to last known location
        val fresh = fetchCurrentLocation()
        if (fresh != null) {
            return LocationResult.Success(
                GpsCoordinates(
                    latitude = fresh.latitude,
                    longitude = fresh.longitude,
                    accuracyMeters = if (fresh.hasAccuracy()) fresh.accuracy else null,
                    capturedAtMs = System.currentTimeMillis()
                )
            )
        }

        val last = fetchLastLocation()
        if (last != null) {
            return LocationResult.Success(
                GpsCoordinates(
                    latitude = last.latitude,
                    longitude = last.longitude,
                    accuracyMeters = if (last.hasAccuracy()) last.accuracy else null,
                    capturedAtMs = System.currentTimeMillis()
                )
            )
        }

        return LocationResult.Error("GPS fix timed out. Move to an open area and try again.")
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchCurrentLocation(): Location? =
        suspendCancellableCoroutine { cont ->
            val cts = CancellationTokenSource()
            cont.invokeOnCancellation { cts.cancel() }

            fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                .addOnSuccessListener { loc ->
                    if (cont.isActive) cont.resume(loc)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        }

    @SuppressLint("MissingPermission")
    private suspend fun fetchLastLocation(): Location? =
        suspendCancellableCoroutine { cont ->
            fusedClient.lastLocation
                .addOnSuccessListener { loc ->
                    if (cont.isActive) cont.resume(loc)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        }
}
