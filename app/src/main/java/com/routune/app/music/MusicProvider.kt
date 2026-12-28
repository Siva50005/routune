package com.routune.app.music

import com.routune.app.domain.model.ProviderId
import kotlinx.coroutines.flow.Flow

/** One player that Routune can watch. A new player is a new implementation; nothing else has to change. */
interface MusicProvider {
    val id: ProviderId

    /**
     * What the player reports, starting with its state right now, and null when it has no active session.
     * Fails with SecurityException when the user hasn't allowed access.
     */
    fun snapshots(): Flow<PlaybackSnapshot?>
}

/** Playback buttons. The music itself always plays in the player's own app. */
interface PlayerControls {
    fun playPause()
    fun next()
    fun previous()
}
