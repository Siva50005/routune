package com.routune.app.presentation.connections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.routune.app.R
import com.routune.app.domain.model.ProviderId
import com.routune.app.maps.MapStatus
import com.routune.app.music.spotify.SpotifyState
import com.routune.app.presentation.components.BackHeader
import com.routune.app.presentation.components.ContentCard
import com.routune.app.presentation.components.IconDisc
import com.routune.app.presentation.components.PrimaryButton
import com.routune.app.presentation.components.ScrollScreen
import com.routune.app.presentation.components.SecondaryButton
import com.routune.app.presentation.components.entrance
import com.routune.app.presentation.components.providerName
import com.routune.app.presentation.theme.LocalPalette
import com.routune.app.presentation.theme.Space

@Composable
fun ConnectionsRoute(onBack: () -> Unit, onOpenHelp: () -> Unit, viewModel: ConnectionsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    ConnectionsScreen(
        connections = state.connections,
        onBack = onBack,
        onOpenHelp = onOpenHelp,
        onMusicAccess = { context.startActivity(viewModel.musicAccessIntent()) },
        onConnectSpotify = viewModel::connectSpotify,
        onDisconnectSpotify = viewModel::disconnectSpotify,
    )
}

@Composable
fun ConnectionsScreen(
    connections: Connections,
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onMusicAccess: () -> Unit,
    onConnectSpotify: () -> Unit,
    onDisconnectSpotify: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ScrollScreen(modifier) {
        item { BackHeader(stringResource(R.string.connections_title), onBack) }
        item { MusicAccessCard(connections, onMusicAccess, Modifier.entrance(0)) }
        ProviderId.detectable.forEachIndexed { i, provider ->
            item(key = provider.name) { PlayerCard(provider, connections, Modifier.entrance(i + 1)) }
        }
        item {
            SpotifyLiveCard(connections.spotifyLive, onConnectSpotify, onDisconnectSpotify, Modifier.entrance(3))
        }
        item { MapCard(connections.map, Modifier.entrance(4)) }
        item {
            SecondaryButton(
                stringResource(R.string.help_title), onOpenHelp, Modifier.fillMaxWidth(), R.drawable.ic_help,
            )
        }
    }
}

@Composable
private fun CardHead(icon: Int, title: String, status: String, isGood: Boolean) {
    val color = if (isGood) LocalPalette.current.success else LocalPalette.current.warm
    Row(
        Modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Space.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconDisc(icon, tint = color)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(status, style = MaterialTheme.typography.bodyMedium, color = color)
        }
    }
}

@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun MusicAccessCard(connections: Connections, onOpen: () -> Unit, modifier: Modifier) {
    ContentCard(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
            CardHead(
                R.drawable.ic_headphones,
                stringResource(R.string.access_title),
                stringResource(if (connections.musicAccess) R.string.access_on else R.string.access_off),
                connections.musicAccess,
            )
            Body(stringResource(R.string.access_text))
            if (connections.musicAccess) {
                SecondaryButton(stringResource(R.string.access_manage), onOpen, Modifier.fillMaxWidth())
            } else {
                PrimaryButton(stringResource(R.string.access_turn_on), onOpen, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun PlayerCard(provider: ProviderId, connections: Connections, modifier: Modifier) {
    val status = connections.players[provider] ?: PlayerStatus.NEEDS_ACCESS
    ContentCard(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
            CardHead(
                R.drawable.ic_music_note, providerName(provider), statusText(status),
                status == PlayerStatus.READY || status == PlayerStatus.WORKING,
            )
            Body(
                stringResource(
                    when (status) {
                        PlayerStatus.NOT_INSTALLED -> R.string.player_not_installed_text
                        PlayerStatus.NEEDS_ACCESS -> R.string.player_needs_access_text
                        PlayerStatus.READY -> R.string.player_ready_text
                        PlayerStatus.WORKING -> R.string.player_working_text
                        PlayerStatus.LIMITED -> R.string.player_limited_text
                    },
                ),
            )
            val seen = connections.capabilities[provider]
            if (status == PlayerStatus.LIMITED && seen != null) {
                val missing = listOfNotNull(
                    R.string.missing_artist.takeIf { !seen.reportsArtist },
                    R.string.missing_duration.takeIf { !seen.reportsDuration },
                    R.string.missing_artwork.takeIf { !seen.reportsArtwork },
                ).map { stringResource(it) }
                Body(stringResource(R.string.missing_list, missing.joinToString(", ")))
            }
        }
    }
}

@Composable
private fun SpotifyLiveCard(state: SpotifyState, onConnect: () -> Unit, onDisconnect: () -> Unit, modifier: Modifier) {
    ContentCard(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
            CardHead(
                R.drawable.ic_link, stringResource(R.string.spotify_live_title), statusText(state),
                state is SpotifyState.Connected,
            )
            Body(stringResource(R.string.spotify_live_text))
            when (state) {
                SpotifyState.NotConfigured -> Body(stringResource(R.string.spotify_live_setup))
                is SpotifyState.Connected ->
                    SecondaryButton(stringResource(R.string.action_disconnect), onDisconnect, Modifier.fillMaxWidth())
                else -> PrimaryButton(
                    stringResource(R.string.spotify_live_connect), onConnect, Modifier.fillMaxWidth(),
                    enabled = state != SpotifyState.Connecting,
                )
            }
        }
    }
}

@Composable
private fun MapCard(status: MapStatus, modifier: Modifier) {
    ContentCard(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
            CardHead(
                R.drawable.ic_map, stringResource(R.string.google_maps), statusText(status), status == MapStatus.READY,
            )
            Body(
                stringResource(
                    when (status) {
                        MapStatus.READY -> R.string.map_ready_text
                        MapStatus.NO_KEY -> R.string.map_no_key_text
                        MapStatus.NO_PLAY_SERVICES -> R.string.map_no_play_services_text
                    },
                ),
            )
            if (status == MapStatus.NO_KEY) {
                val name = LocalContext.current.packageName
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                        stringArrayResource(R.array.map_steps).forEachIndexed { i, step ->
                            Body(stringResource(R.string.numbered, i + 1, step.replace("{package}", name)))
                        }
                    }
                }
            }
        }
    }
}
