package com.routune.app.music

import android.content.Context
import com.routune.app.domain.model.ProviderId
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Spotify as Android's media sessions see it. This is where recorded Spotify songs come from.
 * The Spotify SDK is separate, in SpotifyLive, because its terms don't allow keeping what it returns.
 */
@Singleton
class SpotifyMusicProvider @Inject constructor(@ApplicationContext context: Context) :
    MediaSessionMusicProvider(ProviderId.SPOTIFY, context)

/** YouTube Music has no playback SDK, so its media session is the only supported way to see what is playing. */
@Singleton
class YouTubeMusicProvider @Inject constructor(@ApplicationContext context: Context) :
    MediaSessionMusicProvider(ProviderId.YOUTUBE_MUSIC, context)
