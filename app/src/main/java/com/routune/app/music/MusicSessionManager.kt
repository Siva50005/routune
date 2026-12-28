package com.routune.app.music

import com.routune.app.domain.TimeSource
import com.routune.app.domain.model.ProviderId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/** Follows every supported player and passes on the one the user is actually listening to. */
@Singleton
class MusicSessionManager @Inject constructor(
    private val providers: Set<@JvmSuppressWildcards MusicProvider>,
    private val time: TimeSource,
) {
    fun snapshots(preferred: () -> ProviderId?): Flow<PlaybackSnapshot> = flow {
        val selector = SessionSelector()
        providers.map { provider -> provider.snapshots().map { provider.id to it } }.merge()
            .collect { (id, snapshot) ->
                selector.offer(id, snapshot, preferred(), time.elapsedMs())?.let { emit(it) }
            }
    }.buffer(Channel.UNLIMITED)
}

/** Decides which player counts when more than one has a session. Pure Kotlin. */
class SessionSelector {
    private val latest = mutableMapOf<ProviderId, PlaybackSnapshot>()
    private val playingSince = mutableMapOf<ProviderId, Long>()
    private var chosen: ProviderId? = null

    /** Returns what should be recorded now, or null when this report changes nothing. */
    fun offer(id: ProviderId, snapshot: PlaybackSnapshot?, preferred: ProviderId?, nowMs: Long): PlaybackSnapshot? {
        if (snapshot == null) latest.remove(id) else latest[id] = snapshot
        if (snapshot?.isPlaying == true) playingSince.getOrPut(id) { nowMs } else playingSince.remove(id)

        val next = when {
            playingSince.isEmpty() -> chosen
            preferred in playingSince -> preferred
            // Without a preference, the player that was started last is the one being listened to.
            else -> playingSince.maxByOrNull { it.value }?.key
        }
        val switched = next != chosen
        chosen = next
        if (next == null || !switched && next != id) return null
        // A player that closed says nothing more. Report it as stopped, so its last song stops counting.
        return latest[next]?.copy(elapsedMs = nowMs)
            ?: PlaybackSnapshot(next, title = null, artist = null, isPlaying = false, elapsedMs = nowMs)
    }
}
