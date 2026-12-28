package com.routune.reference.spotify

import android.content.Context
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
import kotlin.coroutines.resume
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine

enum class SpotifyProblem {
    NOT_INSTALLED, NOT_LOGGED_IN, NOT_AUTHORIZED, BAD_CLIENT_SETUP, OFFLINE, UPDATE_SPOTIFY, DISCONNECTED
}

sealed interface SpotifyConnect {
    data class Connected(val remote: SpotifyAppRemote) : SpotifyConnect
    data class Failed(val problem: SpotifyProblem) : SpotifyConnect
}

/**
 * [showAuthView] true only from a button the user pressed: it can open Spotify's consent screen.
 * onFailure also fires later, when an open connection drops, so resume at most once.
 */
suspend fun connectSpotify(
    context: Context,
    clientId: String,
    redirectUri: String,
    showAuthView: Boolean,
    onDropped: (SpotifyProblem) -> Unit,
): SpotifyConnect = suspendCancellableCoroutine { continuation ->
    val params = ConnectionParams.Builder(clientId)
        .setRedirectUri(redirectUri)
        .showAuthView(showAuthView)
        .build()
    SpotifyAppRemote.connect(
        context.applicationContext,
        params,
        object : Connector.ConnectionListener {
            override fun onConnected(remote: SpotifyAppRemote) {
                if (continuation.isActive) {
                    continuation.resume(SpotifyConnect.Connected(remote))
                } else {
                    SpotifyAppRemote.disconnect(remote)
                }
            }

            override fun onFailure(error: Throwable) {
                val problem = error.toProblem()
                if (continuation.isActive) {
                    continuation.resume(SpotifyConnect.Failed(problem))
                } else {
                    onDropped(problem)
                }
            }
        },
    )
}

fun SpotifyAppRemote.playerStates(): Flow<PlayerState> = callbackFlow {
    val subscription = playerApi.subscribeToPlayerState()
    subscription.setEventCallback { trySend(it) }
    subscription.setErrorCallback { close(it) }
    awaitClose { subscription.cancel() }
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
