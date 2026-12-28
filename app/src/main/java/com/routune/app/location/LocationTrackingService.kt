package com.routune.app.location

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.routune.app.di.ApplicationScope
import com.routune.app.domain.model.Journey
import com.routune.app.domain.model.JourneyStatus
import com.routune.app.domain.repository.JourneyRepository
import com.routune.app.domain.usecase.JourneyLifecycle
import com.routune.app.notifications.JourneyNotifications
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps the process alive while a journey is open. It holds no state of its own: it watches the open journey in
 * the database, records while that journey says RECORDING, waits while it is paused, and leaves when it is gone.
 */
@AndroidEntryPoint
class LocationTrackingService : LifecycleService() {
    @Inject lateinit var tracker: JourneyTracker
    @Inject lateinit var lifecycleActions: JourneyLifecycle
    @Inject lateinit var journeys: JourneyRepository
    @Inject lateinit var notifications: JourneyNotifications

    @Inject @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    private var isForeground = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // The application scope outlives this service, so ending a journey always finishes saving.
        when (intent?.action) {
            ACTION_PAUSE -> applicationScope.launch { lifecycleActions.pause() }
            ACTION_RESUME -> applicationScope.launch { lifecycleActions.resume() }
            ACTION_END -> applicationScope.launch { lifecycleActions.end() }
        }
        if (isForeground) return START_STICKY

        if (!enterForeground()) {
            applicationScope.launch {
                lifecycleActions.interrupt()
                notifications.showInterrupted()
            }
            stopSelf()
            return START_NOT_STICKY
        }
        isForeground = true
        tracker.serviceStarted()
        lifecycleScope.launch {
            // Without an intent Android ended the process and brought the service back. With an action, a button
            // on a notification that outlived the process did. Either way nothing was recorded in between.
            if (intent?.action != null || intent == null) lifecycleActions.continueAfterRestart()
            launch { followJourney() }
            launch { keepNotificationCurrent() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        tracker.serviceGone()
        super.onDestroy()
    }

    private suspend fun followJourney() {
        journeys.observeOpenJourney()
            // pausedMs changes on every resume, so a quick pause and resume still starts a new recording.
            .distinctUntilChangedBy { Triple(it?.id, it?.status, it?.pausedMs) }
            .collectLatest { journey ->
                when (journey?.status) {
                    JourneyStatus.RECORDING -> tracker.record(journey)
                    JourneyStatus.PAUSED -> Unit
                    JourneyStatus.INTERRUPTED, JourneyStatus.FINISHED, null -> {
                        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun keepNotificationCurrent() {
        val shown: Flow<Pair<Journey, String?>?> = journeys.observeOpenJourney()
            .distinctUntilChangedBy { it?.id }
            .flatMapLatest { open ->
                if (open == null) return@flatMapLatest flowOf(null)
                val song = journeys.observePlays(open.id).map { plays -> plays.lastOrNull { it.isPlaying }?.track?.title }
                combine(journeys.observeOpenJourney(), song) { journey, title -> journey?.let { it to title } }
            }
        shown.conflate().collect { current ->
            current?.let { (journey, song) -> notifications.showRecording(journey, song) }
            // Android drops updates that come faster, and each one costs battery.
            delay(NOTIFICATION_EVERY_MS)
        }
    }

    private fun enterForeground(): Boolean {
        if (!hasFineLocation()) return false
        return try {
            ServiceCompat.startForeground(
                this,
                JourneyNotifications.RECORDING_ID,
                notifications.starting(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
            true
        } catch (e: IllegalStateException) {
            // Includes ForegroundServiceStartNotAllowedException on Android 12 and later.
            Log.w(TAG, "Foreground start refused: ${e.javaClass.simpleName}")
            false
        } catch (e: SecurityException) {
            // Brought back in the background, where "while using the app" location isn't enough (Android 14).
            Log.w(TAG, "Foreground start refused: ${e.javaClass.simpleName}")
            false
        }
    }

    private fun hasFineLocation() = ContextCompat.checkSelfPermission(
        this,
        Manifest.permission.ACCESS_FINE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED

    companion object {
        private const val TAG = "TrackingService"
        private const val NOTIFICATION_EVERY_MS = 3_000L
        private const val ACTION_PAUSE = "com.routune.app.action.PAUSE"
        private const val ACTION_RESUME = "com.routune.app.action.RESUME"
        private const val ACTION_END = "com.routune.app.action.END"

        fun pauseIntent(context: Context) = intent(context, ACTION_PAUSE)
        fun resumeIntent(context: Context) = intent(context, ACTION_RESUME)
        fun endIntent(context: Context) = intent(context, ACTION_END)

        private fun intent(context: Context, action: String) =
            Intent(context, LocationTrackingService::class.java).setAction(action)
    }
}
