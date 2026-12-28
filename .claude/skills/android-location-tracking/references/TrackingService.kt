package com.routune.reference.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/** Cold flow: updates stop when the collector is cancelled. The caller checks permission first. */
@SuppressLint("MissingPermission")
fun FusedLocationProviderClient.fixes(request: LocationRequest): Flow<Fix> = callbackFlow {
    val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            // A batched delivery holds several fixes; reading only lastLocation loses route points.
            result.locations.forEach { trySend(it.toFix()) }
        }
    }
    requestLocationUpdates(request, callback, Looper.getMainLooper())
        .addOnFailureListener { close(it) }
    awaitClose { removeLocationUpdates(callback) }
}

fun Location.toFix() = Fix(
    latitude = latitude,
    longitude = longitude,
    accuracyM = if (hasAccuracy()) accuracy else Float.MAX_VALUE,
    wallTimeMs = time,
    elapsedRealtimeMs = elapsedRealtimeNanos / 1_000_000,
)

fun journeyRequest(): LocationRequest =
    LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000L)
        .setMinUpdateIntervalMillis(2_000L)
        .setMinUpdateDistanceMeters(5f)
        .setMaxUpdateDelayMillis(15_000L)
        .build()

/** Shape of the foreground service. The real one gets its collaborators from Hilt. */
class TrackingService : LifecycleService() {
    private val filter = LocationFilter()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // intent is null when the system recreates a START_STICKY service: read the active
        // journey id from Room here, never from the intent.
        if (!hasFineLocation() || !enterForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        startTracking()
        return START_STICKY
    }

    private fun enterForeground(): Boolean = try {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
        )
        true
    } catch (e: IllegalStateException) {
        // Includes ForegroundServiceStartNotAllowedException (API 31+).
        onStartRefused(e)
        false
    } catch (e: SecurityException) {
        // Restarted in the background with only while-in-use location permission (API 34+).
        onStartRefused(e)
        false
    }

    private var tracking = false

    private fun startTracking() {
        if (tracking) return
        tracking = true
        LocationServices.getFusedLocationProviderClient(this)
            .fixes(journeyRequest())
            .onEach { fix ->
                when (val result = filter.offer(fix)) {
                    is FilterResult.Accepted -> persist(result)
                    is FilterResult.Rejected -> Unit
                }
            }
            .catch { Log.w(TAG, "Location updates failed: ${it.javaClass.simpleName}") }
            .launchIn(lifecycleScope)
    }

    /** Write each accepted fix to Room before doing anything else, so process death loses nothing. */
    private fun persist(accepted: FilterResult.Accepted) = Unit

    /** Mark the journey INTERRUPTED and post a "Tap to resume" notification. Never retry in a loop. */
    private fun onStartRefused(cause: Exception) {
        Log.w(TAG, "Foreground start refused: ${cause.javaClass.simpleName}")
    }

    private fun hasFineLocation() = ContextCompat.checkSelfPermission(
        this,
        Manifest.permission.ACCESS_FINE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED

    private fun buildNotification(): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Journey recording", NotificationManager.IMPORTANCE_LOW),
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Recording your journey")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private companion object {
        const val TAG = "TrackingService"
        const val CHANNEL = "tracking"
        const val NOTIFICATION_ID = 1001
    }
}
