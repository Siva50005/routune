package com.routune.app.presentation.connections

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.routune.app.R
import com.routune.app.maps.MapStatus
import com.routune.app.music.spotify.SpotifyProblem
import com.routune.app.music.spotify.SpotifyState
import com.routune.app.presentation.theme.LocalPalette

@Composable
fun statusText(status: PlayerStatus): String = stringResource(
    when (status) {
        PlayerStatus.NOT_INSTALLED -> R.string.player_not_installed
        PlayerStatus.NEEDS_ACCESS -> R.string.player_needs_access
        PlayerStatus.READY -> R.string.player_ready
        PlayerStatus.WORKING -> R.string.player_working
        PlayerStatus.LIMITED -> R.string.player_limited
    },
)

@Composable
fun statusColor(status: PlayerStatus): Color = when (status) {
    PlayerStatus.READY, PlayerStatus.WORKING -> LocalPalette.current.success
    PlayerStatus.NEEDS_ACCESS, PlayerStatus.LIMITED -> LocalPalette.current.warm
    PlayerStatus.NOT_INSTALLED -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun statusText(status: MapStatus): String = stringResource(
    when (status) {
        MapStatus.READY -> R.string.map_ready
        MapStatus.NO_KEY -> R.string.map_no_key
        MapStatus.NO_PLAY_SERVICES -> R.string.map_no_play_services
    },
)

@Composable
fun statusText(state: SpotifyState): String = stringResource(
    when (state) {
        SpotifyState.NotConfigured -> R.string.spotify_live_not_configured
        SpotifyState.Off -> R.string.spotify_live_off
        SpotifyState.Connecting -> R.string.spotify_live_connecting
        is SpotifyState.Connected -> R.string.spotify_live_on
        is SpotifyState.Failed -> when (state.problem) {
            SpotifyProblem.NOT_INSTALLED -> R.string.spotify_not_installed
            SpotifyProblem.NOT_LOGGED_IN -> R.string.spotify_not_logged_in
            SpotifyProblem.NOT_AUTHORIZED -> R.string.spotify_not_authorized
            SpotifyProblem.BAD_CLIENT_SETUP -> R.string.spotify_bad_setup
            SpotifyProblem.OFFLINE -> R.string.spotify_offline
            SpotifyProblem.UPDATE_SPOTIFY -> R.string.spotify_update
            SpotifyProblem.DISCONNECTED -> R.string.spotify_disconnected
        }
    },
)
