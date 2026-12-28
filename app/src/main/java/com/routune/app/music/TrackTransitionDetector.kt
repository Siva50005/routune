package com.routune.app.music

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
 * Turns a noisy stream of reports into one Started and one Ended for each play. Pure Kotlin.
 *
 * - Players often publish a title before its artist, so a new track must stay the same for [settleMs] before it
 *   counts. Call [tick] at [nextTickAtMs]; no report may arrive then.
 * - Repeated reports of the same track, and pausing and resuming it, stay one play.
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
        val lastHeardAt: Long,
        val lastPositionMs: Long?,
        val durationMs: Long?,
    )

    private data class Pending(val key: TrackKey, val since: Long, val snapshot: PlaybackSnapshot)

    private var active: Active? = null
    private var pending: Pending? = null

    val currentKey: TrackKey? get() = active?.key
    val isPlaying: Boolean get() = active?.playingSince != null
    val nextTickAtMs: Long? get() = pending?.let { it.since + settleMs }

    fun listenedMs(nowMs: Long): Long = active?.paused(nowMs)?.listenedMs ?: 0

    fun offer(s: PlaybackSnapshot): List<TrackEvent> {
        val events = tick(s.elapsedMs).toMutableList()
        val key = s.key
        val current = active

        if (key == null) {
            // Metadata is missing for now: keep the song, but stop counting if the player stopped or shows an advert.
            if (current != null && (!s.isPlaying || s.isAdvert)) active = current.paused(s.elapsedMs)
            return events
        }
        if (key == current?.key) {
            pending = null
            if (isRepeat(current, s)) {
                events += end(current, s.elapsedMs)
                events += start(key, s.elapsedMs, s)
            } else {
                val next = if (s.isPlaying) current.playing(s.elapsedMs) else current.paused(s.elapsedMs)
                active = next.copy(lastPositionMs = s.positionMs, durationMs = s.durationMs ?: current.durationMs)
            }
            return events
        }
        if (!s.isPlaying) {
            // A paused player that shows another track isn't playing it.
            pending = null
            active = current?.paused(s.elapsedMs)
            return events
        }
        // Keep the time of first sight, but the newest snapshot, which has the most complete metadata.
        pending = if (pending?.key == key) pending?.copy(snapshot = s) else Pending(key, s.elapsedMs, s)
        return events
    }

    /** Promotes a track that has settled. Its events carry the time it first appeared. */
    fun tick(nowMs: Long): List<TrackEvent> {
        val settled = pending ?: return emptyList()
        if (nowMs - settled.since < settleMs) return emptyList()
        pending = null
        return buildList {
            active?.let { add(end(it, settled.since)) }
            add(start(settled.key, settled.since, settled.snapshot))
        }
    }

    /** Recording stops here, whatever the music does next. */
    fun finish(nowMs: Long): List<TrackEvent> {
        val settled = tick(nowMs)
        pending = null
        return settled + listOfNotNull(active?.let { end(it, nowMs) })
    }

    private fun start(key: TrackKey, at: Long, s: PlaybackSnapshot): TrackEvent {
        active = Active(key, 0, at, at, s.positionMs, s.durationMs)
        return TrackEvent.Started(key, at, s)
    }

    private fun end(a: Active, at: Long): TrackEvent {
        active = null
        val stopped = a.paused(at)
        // A song paused ten minutes ago ended ten minutes ago.
        return TrackEvent.Ended(a.key, stopped.lastHeardAt, stopped.listenedMs)
    }

    private fun isRepeat(a: Active, s: PlaybackSnapshot): Boolean {
        val duration = a.durationMs ?: return false
        val last = a.lastPositionMs ?: return false
        val now = s.positionMs ?: return false
        val listened = a.paused(s.elapsedMs).listenedMs
        return s.isPlaying && now < repeatWindowMs && last + listened > now && listened >= duration - repeatWindowMs
    }

    private fun Active.playing(now: Long) = if (playingSince != null) this else copy(playingSince = now)

    private fun Active.paused(now: Long): Active {
        val since = playingSince ?: return this
        // "now" can lie before "since" when the next song is given its time of first sight.
        return copy(
            listenedMs = listenedMs + (now - since).coerceAtLeast(0),
            playingSince = null,
            lastHeardAt = maxOf(now, since),
        )
    }
}
