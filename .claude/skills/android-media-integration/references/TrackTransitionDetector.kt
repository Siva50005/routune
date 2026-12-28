package com.routune.reference.media

/** What the media layer knows at one moment. Every metadata field can be missing. */
data class PlaybackSnapshot(
    val packageName: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long?,
    val isPlaying: Boolean,
    val positionMs: Long?,
    val elapsedRealtimeMs: Long,
)

data class TrackKey(val packageName: String, val title: String, val artist: String)

sealed interface TrackEvent {
    val key: TrackKey
    val atElapsedMs: Long

    data class Started(
        override val key: TrackKey,
        override val atElapsedMs: Long,
        val snapshot: PlaybackSnapshot,
    ) : TrackEvent

    data class Ended(
        override val key: TrackKey,
        override val atElapsedMs: Long,
        val listenedMs: Long,
    ) : TrackEvent
}

/**
 * Turns a noisy stream of callbacks into one Started and one Ended per play. Pure Kotlin.
 *
 * - Players often publish the title before the artist, so a new track must stay unchanged for
 *   [settleMs] before it counts. Call [tick] when that time passes; no callback may arrive then.
 * - Repeated callbacks for the same track produce nothing.
 * - A jump back to the start near the end of a track is a repeat, so it is a new play.
 */
class TrackTransitionDetector(
    private val settleMs: Long = 1_500,
    private val repeatWindowMs: Long = 5_000,
) {
    private data class Active(
        val key: TrackKey,
        val listenedMs: Long,
        val playingSince: Long?,
        val lastPositionMs: Long?,
        val durationMs: Long?,
    )

    private data class Pending(val key: TrackKey, val since: Long, val snapshot: PlaybackSnapshot)

    private var active: Active? = null
    private var pending: Pending? = null

    fun offer(s: PlaybackSnapshot): List<TrackEvent> {
        val events = tick(s.elapsedRealtimeMs).toMutableList()
        val key = s.keyOrNull()
        val current = active

        if (key == null) {
            // Metadata is gone: keep the current track, but stop counting if playback stopped.
            if (current != null && !s.isPlaying) active = current.paused(s.elapsedRealtimeMs)
            return events
        }
        if (current != null && key == current.key) {
            pending = null
            if (isRepeat(current, s)) {
                events += end(current, s.elapsedRealtimeMs)
                events += start(key, s.elapsedRealtimeMs, s)
            } else {
                active = (if (s.isPlaying) current.playing(s.elapsedRealtimeMs) else current.paused(s.elapsedRealtimeMs))
                    .copy(lastPositionMs = s.positionMs, durationMs = s.durationMs ?: current.durationMs)
            }
            return events
        }
        if (!s.isPlaying) {
            // A paused player that shows another track is not a play.
            pending = null
            if (current != null) active = current.paused(s.elapsedRealtimeMs)
            return events
        }
        if (pending?.key != key) pending = Pending(key, s.elapsedRealtimeMs, s)
        return events
    }

    /** Promotes a track that has settled. The events carry the time it first appeared. */
    fun tick(nowMs: Long): List<TrackEvent> {
        val p = pending ?: return emptyList()
        if (nowMs - p.since < settleMs) return emptyList()
        pending = null
        return buildList {
            active?.let { add(end(it, p.since)) }
            add(start(p.key, p.since, p.snapshot))
        }
    }

    /** The session closed or the journey stopped. */
    fun finish(nowMs: Long): List<TrackEvent> {
        val settled = tick(nowMs)
        pending = null
        return settled + listOfNotNull(active?.let { end(it, nowMs) })
    }

    private fun start(key: TrackKey, at: Long, s: PlaybackSnapshot): TrackEvent {
        active = Active(key, 0, at, s.positionMs, s.durationMs)
        return TrackEvent.Started(key, at, s)
    }

    private fun end(a: Active, at: Long): TrackEvent {
        active = null
        return TrackEvent.Ended(a.key, at, a.paused(at).listenedMs)
    }

    private fun isRepeat(a: Active, s: PlaybackSnapshot): Boolean {
        val duration = a.durationMs ?: return false
        val last = a.lastPositionMs ?: return false
        val now = s.positionMs ?: return false
        val listened = a.paused(s.elapsedRealtimeMs).listenedMs
        return s.isPlaying && now < repeatWindowMs && last > now && listened >= duration - repeatWindowMs
    }

    private fun Active.playing(now: Long) = if (playingSince != null) this else copy(playingSince = now)

    private fun Active.paused(now: Long) =
        if (playingSince == null) this
        else copy(listenedMs = listenedMs + (now - playingSince).coerceAtLeast(0), playingSince = null)

    private fun PlaybackSnapshot.keyOrNull(): TrackKey? {
        val t = title?.trim().orEmpty()
        if (t.isEmpty()) return null
        return TrackKey(packageName, t, artist?.trim().orEmpty())
    }
}
