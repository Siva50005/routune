package com.routune.app.music

import com.routune.app.data.artwork.ArtworkStore
import com.routune.app.domain.SessionClock
import com.routune.app.domain.TimeSource
import com.routune.app.domain.model.PlaySource
import com.routune.app.domain.model.PlaybackEvent
import com.routune.app.domain.model.ProviderCapability
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.repository.ProviderRepository
import com.routune.app.domain.repository.RecordingRepository
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.ChannelResult
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext

/** Turns what the players report into saved plays. Knows nothing about GPS. */
class PlayRecorder @Inject constructor(
    private val sessions: MusicSessionManager,
    private val recording: RecordingRepository,
    private val providers: ProviderRepository,
    private val artwork: ArtworkStore,
    private val time: TimeSource,
) {
    private class Current(val playId: String, val trackId: String, val key: TrackKey, val alreadyListenedMs: Long) {
        var hasArtwork = false
        var filledDuration = false
    }

    /** Runs until cancelled, and closes the current song before returning. */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun record(journeyId: String, clock: SessionClock, preferred: () -> ProviderId?) {
        val detector = TrackTransitionDetector()
        var current: Current? = null

        suspend fun apply(events: List<TrackEvent>) = events.forEach { event ->
            when (event) {
                is TrackEvent.Started -> current = start(journeyId, clock, event)
                is TrackEvent.Ended -> {
                    current?.let {
                        recording.endPlay(
                            it.playId,
                            clock.toWallMs(event.atElapsedMs),
                            it.alreadyListenedMs + event.listenedMs,
                        )
                    }
                    current = null
                }
            }
        }

        /** Saved often, so a crash costs seconds of listening time and not the whole song. */
        suspend fun checkpoint() = current?.let {
            recording.updatePlay(
                it.playId,
                it.alreadyListenedMs + detector.listenedMs(time.elapsedMs()),
                detector.isPlaying,
            )
        }

        try {
            coroutineScope {
                val reports = sessions.snapshots(preferred).produceIn(this)
                var wasPlaying = false
                while (true) {
                    val now = time.elapsedMs()
                    val wait = (detector.nextTickAtMs?.minus(now) ?: CHECKPOINT_MS).coerceIn(0, CHECKPOINT_MS)
                    val received: ChannelResult<PlaybackSnapshot>? = select {
                        reports.onReceiveCatching { it }
                        onTimeout(wait) { null }
                    }
                    if (received == null) {
                        apply(detector.tick(time.elapsedMs()))
                        checkpoint()
                        continue
                    }
                    if (received.isClosed) {
                        received.exceptionOrNull()?.let { throw it }
                        break
                    }
                    val snapshot = received.getOrThrow()
                    apply(detector.offer(snapshot))
                    current?.let { complete(it, snapshot) }
                    if (detector.isPlaying != wasPlaying) checkpoint()
                    wasPlaying = detector.isPlaying
                }
            }
        } finally {
            withContext(NonCancellable) { apply(detector.finish(time.elapsedMs())) }
        }
    }

    private suspend fun start(journeyId: String, clock: SessionClock, event: TrackEvent.Started): Current {
        val snapshot = event.snapshot
        val track = snapshot.toTrack(event.key)
        val startedAtMs = clock.toWallMs(event.atElapsedMs)
        recording.saveTrack(track)
        providers.recordSighting(snapshot.capability(startedAtMs))

        val last = recording.lastPlay(journeyId)
        val current = if (last != null && last.track.id == track.id && last.continuesWith(snapshot, startedAtMs)) {
            recording.reopenPlay(last.id)
            Current(last.id, track.id, event.key, alreadyListenedMs = last.listenedMs)
        } else {
            val play = PlaybackEvent(
                id = UUID.randomUUID().toString(),
                journeyId = journeyId,
                track = track,
                startedAtMs = startedAtMs,
                endedAtMs = null,
                listenedMs = 0,
                startPositionMs = snapshot.positionMs,
                isPlaying = true,
                location = null,
                source = PlaySource.MEDIA_SESSION,
            )
            recording.startPlay(play)
            Current(play.id, track.id, event.key, alreadyListenedMs = 0)
        }
        complete(current, snapshot)
        return current
    }

    /** Covers and lengths often arrive after the title does. */
    private suspend fun complete(current: Current, snapshot: PlaybackSnapshot) {
        if (snapshot.key != current.key) return
        if (!current.filledDuration && snapshot.durationMs != null) {
            recording.saveTrack(snapshot.toTrack(current.key))
            current.filledDuration = true
        }
        val cover = snapshot.artwork
        if (!current.hasArtwork && cover != null) {
            val name = artwork.save(cover) ?: return
            recording.setArtwork(current.trackId, name)
            providers.recordSighting(snapshot.capability(time.wallMs()))
            current.hasArtwork = true
        }
    }

    /**
     * After a pause or a restart the same song may still be playing. If its position lies between what was heard and
     * the time gone by since it started, it is the same play and not a second one. The time gone by is the limit
     * because a lost process also loses some listening time.
     */
    private fun PlaybackEvent.continuesWith(snapshot: PlaybackSnapshot, newStartMs: Long): Boolean {
        val gap = newStartMs - (endedAtMs ?: newStartMs)
        val first = startPositionMs
        val now = snapshot.positionMs
        if (first == null || now == null) return gap <= UNKNOWN_POSITION_GAP_MS
        val heardUpTo = first + listenedMs
        val furthest = first + (newStartMs - startedAtMs)
        return now in (heardUpTo - POSITION_SLACK_MS)..(maxOf(heardUpTo, furthest) + POSITION_SLACK_MS)
    }

    private fun PlaybackSnapshot.capability(atMs: Long) = ProviderCapability(
        provider = provider,
        lastSeenMs = atMs,
        reportsTitle = title != null,
        reportsArtist = artist != null,
        reportsArtwork = artwork != null,
        reportsDuration = durationMs != null,
    )

    private companion object {
        const val CHECKPOINT_MS = 15_000L
        const val POSITION_SLACK_MS = 5_000L
        const val UNKNOWN_POSITION_GAP_MS = 30_000L
    }
}
