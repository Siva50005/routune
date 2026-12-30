package com.routune.app.domain.usecase

import com.routune.app.domain.TimeSource
import com.routune.app.domain.model.Journey
import com.routune.app.domain.model.JourneyStatus
import com.routune.app.domain.model.TravelType
import com.routune.app.domain.repository.RecordingRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The recording in progress, wherever it runs. */
interface RecordingSession {
    /** True from the moment the recorder is asked to start until its service is gone. */
    val isAttached: StateFlow<Boolean>

    /** Starts the foreground service. False when Android refuses, for example without permission. */
    fun launch(): Boolean

    /** Stops collecting, and returns once the current song and everything else is saved. */
    suspend fun stop()
}

sealed interface StartResult {
    data class Started(val journeyId: String) : StartResult

    /** One was already open, so no second one was made. */
    data class AlreadyOpen(val journeyId: String) : StartResult
    data object Refused : StartResult
}

/** The only place a journey starts, pauses, resumes or ends, whether from a screen or the notification. */
@Singleton
class JourneyLifecycle @Inject constructor(
    private val recording: RecordingRepository,
    private val session: RecordingSession,
    private val placeSongs: PlaceSongs,
    private val time: TimeSource,
    private val discard: DiscardJourney,
) {
    private val mutex = Mutex()

    suspend fun start(travelType: TravelType? = null): StartResult = mutex.withLock {
        recording.openJourney()?.let { return StartResult.AlreadyOpen(it.id) }
        val journey = recording.create(time.wallMs(), time.zoneId(), travelType)
        if (session.launch()) {
            StartResult.Started(journey.id)
        } else {
            // Nothing was recorded, so an empty journey must not stay behind.
            discard(journey.id)
            StartResult.Refused
        }
    }

    suspend fun pause() = mutex.withLock {
        val journey = openJourney() ?: return
        if (journey.status != JourneyStatus.RECORDING) return
        session.stop()
        recording.pause(journey.id, time.wallMs())
    }

    /** Returns false when Android won't let recording start again. The journey is kept either way. */
    suspend fun resume(): Boolean = mutex.withLock {
        val journey = openJourney() ?: return false
        if (journey.status == JourneyStatus.RECORDING && session.isAttached.value) return true
        if (journey.status == JourneyStatus.RECORDING) recording.interrupt(journey.id)
        recording.resume(journey.id, time.wallMs())
        val launched = session.isAttached.value || session.launch()
        if (!launched) recording.interrupt(journey.id)
        launched
    }

    /** Returns the finished journey's id once everything about it is saved. */
    suspend fun end(): String? = mutex.withLock {
        val journey = openJourney() ?: return null
        session.stop()
        placeSongs(journey.id, isLast = true)
        // An interrupted journey ended when it was last recording, not when the user noticed.
        val endMs = journey.pausedAtMs.takeIf { journey.status == JourneyStatus.INTERRUPTED } ?: time.wallMs()
        recording.finish(journey.id, endMs)
        journey.id
    }

    /** The app is on screen. A journey that claims to be recording with no recorder behind it was cut off. */
    suspend fun checkForInterruption() = mutex.withLock {
        val journey = openJourney() ?: return
        if (journey.status == JourneyStatus.RECORDING && !session.isAttached.value) recording.interrupt(journey.id)
    }

    /** Android brought the service back by itself after ending the process. Carry on, with a gap in the route. */
    suspend fun continueAfterRestart() = mutex.withLock {
        val journey = openJourney() ?: return
        if (journey.status == JourneyStatus.RECORDING) recording.interrupt(journey.id)
        if (journey.status != JourneyStatus.PAUSED) recording.resume(journey.id, time.wallMs())
    }

    suspend fun interrupt() = mutex.withLock {
        openJourney()?.let { recording.interrupt(it.id) }
    }

    private suspend fun openJourney(): Journey? = recording.openJourney()
}

/** Removes a journey that never began. */
fun interface DiscardJourney {
    suspend operator fun invoke(journeyId: String)
}
