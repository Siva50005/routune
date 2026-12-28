package com.routune.app.music.spotify

import android.content.Context
import android.graphics.Bitmap
import com.routune.app.BuildConfig
import com.routune.app.di.ApplicationScope
import com.routune.app.domain.repository.SettingsRepository
import com.routune.app.music.PlayerControls
import com.spotify.android.appremote.api.ConnectionParams
import com.spotify.android.appremote.api.Connector
import com.spotify.android.appremote.api.SpotifyAppRemote
import com.spotify.android.appremote.api.error.AuthenticationFailedException
import com.spotify.android.appremote.api.error.CouldNotFindSpotifyApp
import com.spotify.android.appremote.api.error.NotLoggedInException
import com.spotify.android.appremote.api.error.OfflineModeException
import com.spotify.android.appremote.api.error.UnsupportedFeatureVersionException
import com.spotify.android.appremote.api.error.UserNotAuthorizedException
import com.spotify.protocol.types.PlayerState
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class SpotifyProblem {
    NOT_INSTALLED, NOT_LOGGED_IN, NOT_AUTHORIZED, BAD_CLIENT_SETUP, OFFLINE, UPDATE_SPOTIFY, DISCONNECTED,
}

sealed interface SpotifyState {
    /** This build has no Spotify client ID. */
    data object NotConfigured : SpotifyState
    data object Off : SpotifyState
    data object Connecting : SpotifyState
    data class Connected(val now: LiveTrack?) : SpotifyState
    data class Failed(val problem: SpotifyProblem) : SpotifyState
}

/** Held in memory while connected and never written anywhere. */
data class LiveTrack(
    val title: String,
    val artist: String?,
    val uri: String,
    val isPaused: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val artwork: Bitmap?,
)

/**
 * Spotify's official App Remote SDK: live details and playback buttons while the app is open.
 *
 * Spotify's developer terms don't allow building a database from what the SDK returns, so nothing here may reach
 * Room, a recap or an export. Recorded Spotify songs come from SpotifyMusicProvider.
 */
interface SpotifyLive : PlayerControls {
    val state: StateFlow<SpotifyState>

    /** [askUser] may open Spotify's consent screen, so pass true only for a button the user pressed. */
    fun connect(askUser: Boolean)
    fun disconnect(forget: Boolean)
}

@Singleton
class AppRemoteSpotifyLive @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    @param:ApplicationScope private val scope: CoroutineScope,
) : SpotifyLive {
    private val isConfigured = BuildConfig.SPOTIFY_CLIENT_ID.let { it.isNotBlank() && !it.startsWith("DEFAULT") }
    private val mutable = MutableStateFlow(if (isConfigured) SpotifyState.Off else SpotifyState.NotConfigured)
    override val state: StateFlow<SpotifyState> = mutable.asStateFlow()

    private var remote: SpotifyAppRemote? = null

    override fun connect(askUser: Boolean) {
        if (!isConfigured || remote?.isConnected == true || mutable.value == SpotifyState.Connecting) return
        scope.launch {
            if (!askUser && !settings.settings.first().spotifyLiveEnabled) return@launch
            mutable.value = SpotifyState.Connecting
            val params = ConnectionParams.Builder(BuildConfig.SPOTIFY_CLIENT_ID)
                .setRedirectUri(BuildConfig.SPOTIFY_REDIRECT_URI)
                .showAuthView(askUser)
                .build()
            SpotifyAppRemote.connect(context, params, listener)
        }
    }

    override fun disconnect(forget: Boolean) {
        remote?.let { SpotifyAppRemote.disconnect(it) }
        remote = null
        if (isConfigured) mutable.value = SpotifyState.Off
        if (forget) scope.launch { settings.update { it.copy(spotifyLiveEnabled = false) } }
    }

    override fun playPause() {
        val player = remote?.playerApi ?: return
        val now = (mutable.value as? SpotifyState.Connected)?.now
        if (now?.isPaused == false) player.pause() else player.resume()
    }

    override fun next() {
        remote?.playerApi?.skipNext()
    }

    override fun previous() {
        remote?.playerApi?.skipPrevious()
    }

    private val listener = object : Connector.ConnectionListener {
        override fun onConnected(connected: SpotifyAppRemote) {
            remote = connected
            mutable.value = SpotifyState.Connected(null)
            scope.launch { settings.update { it.copy(spotifyLiveEnabled = true) } }
            connected.playerApi.subscribeToPlayerState().setEventCallback { show(connected, it) }
        }

        // Also called later, when an open connection drops.
        override fun onFailure(error: Throwable) {
            remote = null
            mutable.value = SpotifyState.Failed(error.toProblem())
        }
    }

    private fun show(from: SpotifyAppRemote, player: PlayerState) {
        val track = player.track
        if (track == null) {
            mutable.value = SpotifyState.Connected(null)
            return
        }
        val before = (mutable.value as? SpotifyState.Connected)?.now
        val known = before?.takeIf { it.uri == track.uri }?.artwork
        val now = LiveTrack(
            title = track.name,
            artist = track.artist?.name,
            uri = track.uri,
            isPaused = player.isPaused,
            positionMs = player.playbackPosition,
            durationMs = track.duration,
            artwork = known,
        )
        mutable.value = SpotifyState.Connected(now)
        if (known == null && track.imageUri != null) {
            from.imagesApi.getImage(track.imageUri).setResultCallback { image ->
                val shown = (mutable.value as? SpotifyState.Connected)?.now
                if (shown?.uri == track.uri) mutable.value = SpotifyState.Connected(shown.copy(artwork = image))
            }
        }
    }

    private fun Throwable.toProblem(): SpotifyProblem = when (this) {
        is CouldNotFindSpotifyApp -> SpotifyProblem.NOT_INSTALLED
        is NotLoggedInException -> SpotifyProblem.NOT_LOGGED_IN
        is UserNotAuthorizedException -> SpotifyProblem.NOT_AUTHORIZED
        is AuthenticationFailedException -> SpotifyProblem.BAD_CLIENT_SETUP
        is OfflineModeException -> SpotifyProblem.OFFLINE
        is UnsupportedFeatureVersionException -> SpotifyProblem.UPDATE_SPOTIFY
        else -> SpotifyProblem.DISCONNECTED
    }
}

