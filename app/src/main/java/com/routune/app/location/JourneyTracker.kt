package com.routune.app.location

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.routune.app.domain.SessionClock
import com.routune.app.domain.TimeSource
import com.routune.app.domain.model.Journey
import com.routune.app.domain.model.MusicMode
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.repository.RecordingRepository
import com.routune.app.domain.repository.SettingsRepository
import com.routune.app.domain.usecase.PlaceSongs
import com.routune.app.domain.usecase.RecordingSession
import com.routune.app.music.MusicPermission
import com.routune.app.music.PlayRecorder
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/** Runs the route recorder and the music recorder side by side. If one fails, the other carries on. */
@Singleton
class JourneyTracker @Inject constructor(
    private val launcher: ServiceLauncher,
    private val route: RouteRecorder,
    private val plays: PlayRecorder,
    private val placeSongs: PlaceSongs,
    private val recording: RecordingRepository,
    private val settings: SettingsRepository,
    private val access: MusicPermission,
    private val time: TimeSource,
) : RecordingSession {
    private val attached = MutableStateFlow(false)
    override val isAttached: StateFlow<Boolean> = attached.asStateFlow()

    private val gpsState = MutableStateFlow(GpsState.SEARCHING)
    val gps: StateFlow<GpsState> = gpsState.asStateFlow()

    private val saving = MutableStateFlow(false)

    /** True while the position is checked less often to spare the battery. */
    val savesBattery: StateFlow<Boolean> = saving.asStateFlow()

    private var job: Job? = null

    override fun launch(): Boolean = launcher.launch().also { attached.value = it }

    fun serviceStarted() {
        attached.value = true
    }

    fun serviceGone() {
        attached.value = false
    }

    override suspend fun stop() {
        job?.cancelAndJoin()
        job = null
    }

    /** Records until [stop] is called or the caller is cancelled. */
    suspend fun record(journey: Journey) = coroutineScope {
        val clock = SessionClock(time)
        val running = launch {
            launch { recordRoute(journey, clock) }
            launch { recordMusic(journey.id, clock) }
            launch {
                while (true) {
                    recording.touch(journey.id, clock.toWallMs(time.elapsedMs()))
                    delay(HEARTBEAT_MS)
                }
            }
        }
        job = running
        running.join()
    }

    private suspend fun recordRoute(journey: Journey, clock: SessionClock) {
        try {
            route.record(journey, clock, gpsState, saving, onPointSaved = { placeSongs(journey.id) })
        } catch (e: SecurityException) {
            // Location was turned off for Routune while it was recording. Music is still worth keeping.
            Log.w(TAG, "Location is no longer allowed")
            gpsState.value = GpsState.NO_PERMISSION
        }
    }

    private suspend fun recordMusic(journeyId: String, clock: SessionClock) {
        var preferred: ProviderId? = settings.settings.first().preferredProvider
        val automatic: Flow<Boolean> = settings.settings
            .onEach { preferred = it.preferredProvider }
            .map { it.musicMode == MusicMode.AUTOMATIC }
        combine(automatic, access.granted) { wanted, allowed -> wanted && allowed }
            .distinctUntilChanged()
            .collectLatest { listen ->
                if (!listen) return@collectLatest
                try {
                    plays.record(journeyId, clock) { preferred }
                } catch (e: SecurityException) {
                    // Access was taken away between the check and its use. The route goes on without music.
                    Log.w(TAG, "Music access is no longer allowed")
                    access.refresh()
                }
            }
    }

    private companion object {
        const val TAG = "JourneyTracker"
        const val HEARTBEAT_MS = 15_000L
    }
}

fun interface ServiceLauncher {
    fun launch(): Boolean
}

class AndroidServiceLauncher @Inject constructor(@ApplicationContext private val context: Context) : ServiceLauncher {
    override fun launch(): Boolean = try {
        // Without this check the service would start, find it may not use location, and be ended as an error.
        val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        if (allowed != PackageManager.PERMISSION_GRANTED) return false
        ContextCompat.startForegroundService(context, Intent(context, LocationTrackingService::class.java))
        true
    } catch (e: IllegalStateException) {
        // ForegroundServiceStartNotAllowedException on Android 12 and later: the app isn't on screen.
        false
    }
}
