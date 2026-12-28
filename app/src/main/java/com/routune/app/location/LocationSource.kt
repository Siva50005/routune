package com.routune.app.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.routune.app.domain.model.GeoPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow

interface LocationSource {
    /** Updates stop when the collector stops. Fails with SecurityException without location permission. */
    fun fixes(intervalMs: Long): Flow<Fix>
}

class FusedLocationSource @Inject constructor(@ApplicationContext context: Context) : LocationSource {
    private val client = LocationServices.getFusedLocationProviderClient(context)

    // No minimum distance is set: a "still here" reading is what places a song that starts at a red light.
    @SuppressLint("MissingPermission") // The missing permission arrives as a SecurityException, which is handled.
    override fun fixes(intervalMs: Long): Flow<Fix> = callbackFlow {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(intervalMs / 2)
            .setMaxUpdateDelayMillis(intervalMs * 2)
            .setWaitForAccurateLocation(true)
            .build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                // A batch holds several readings; reading only the last one would lose part of the route.
                result.locations.forEach { trySend(it.toFix()) }
            }
        }
        client.requestLocationUpdates(request, callback, Looper.getMainLooper())
            .addOnFailureListener { close(it) }
        awaitClose { client.removeLocationUpdates(callback) }
    }.buffer(Channel.UNLIMITED)

    private fun Location.toFix() = Fix(
        position = GeoPoint(latitude, longitude),
        accuracyM = if (hasAccuracy()) accuracy else Float.MAX_VALUE,
        elapsedMs = elapsedRealtimeNanos / 1_000_000,
    )
}
