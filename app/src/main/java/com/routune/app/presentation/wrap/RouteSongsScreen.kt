package com.routune.app.presentation.wrap

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.routune.app.R
import com.routune.app.domain.model.JourneySummary
import com.routune.app.domain.usecase.RouteHistory
import com.routune.app.domain.usecase.RouteRun
import com.routune.app.domain.usecase.RouteSong
import com.routune.app.domain.usecase.toLines
import com.routune.app.maps.JourneyMap
import com.routune.app.maps.MapFocus
import com.routune.app.maps.MapSong
import com.routune.app.maps.RoutePreview
import com.routune.app.presentation.components.AlbumArt
import com.routune.app.presentation.components.BackHeader
import com.routune.app.presentation.components.ContentCard
import com.routune.app.presentation.components.EmptyState
import com.routune.app.presentation.components.ScrollScreen
import com.routune.app.presentation.components.SectionTitle
import com.routune.app.presentation.components.StatRow
import com.routune.app.presentation.components.defaultTitle
import com.routune.app.presentation.components.entrance
import com.routune.app.presentation.components.formatDate
import com.routune.app.presentation.components.formatDuration
import com.routune.app.presentation.components.formatTime
import com.routune.app.presentation.theme.Space
import com.routune.app.presentation.theme.tabular

@Composable
fun RouteSongsRoute(viewModel: RouteSongsViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    RouteSongsScreen(state, onBack, onOpen)
}

/** What was heard on a way travelled more than once. */
@Composable
fun RouteSongsScreen(state: RouteSongsUiState, onBack: () -> Unit, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val history = state.history
    ScrollScreen(modifier, spacing = Space.m) {
        item(key = "title") { BackHeader(stringResource(R.string.route_songs), onBack, Modifier.padding(bottom = Space.s)) }
        if (state.isLoading) return@ScrollScreen
        if (history == null || history.trips.size < 2) {
            item(key = "empty") {
                EmptyState(
                    R.drawable.ic_repeat, stringResource(R.string.route_songs_gone), stringResource(R.string.route_songs_gone_text),
                )
            }
            return@ScrollScreen
        }
        item(key = "map") { RouteMap(history, Modifier.entrance(0)) }
        item(key = "numbers") {
            Column(
                Modifier.entrance(1).padding(vertical = Space.m),
                verticalArrangement = Arrangement.spacedBy(Space.l),
            ) {
                StatRow(
                    history.trips.size.toString() to pluralStringResource(R.plurals.journeys_label, history.trips.size),
                    formatDuration(context, history.usualDurationMs) to stringResource(R.string.route_usual_time),
                    history.songs.size.toString() to pluralStringResource(R.plurals.songs_label, history.songs.size),
                )
                history.topArtist?.let {
                    Text(
                        stringResource(R.string.pair, stringResource(R.string.route_top_artist), it),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Text(
                    stringResource(R.string.route_songs_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item(key = "songs") {
            SectionTitle(stringResource(R.string.soundtrack))
            if (history.songs.isEmpty()) {
                Text(
                    stringResource(R.string.route_songs_none),
                    Modifier.padding(top = Space.s),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        itemsIndexed(history.songs, key = { _, song -> song.track.id }, contentType = { _, _ -> "song" }) { i, song ->
            SongRow(i + 1, song, history.trips.size)
        }
        item(key = "journeys") { SectionTitle(stringResource(R.string.route_journeys), Modifier.padding(top = Space.l)) }
        items(history.trips, key = { "trip-${it.journey.id}" }, contentType = { "trip" }) { trip ->
            TripRow(trip) { onOpen(trip.journey.id) }
        }
    }
}

/** The newest journey's line, with the songs heard most often where they last began. */
@Composable
private fun RouteMap(history: RouteHistory, modifier: Modifier) {
    val preview = history.trips.first().preview
    val lines = remember(preview) { preview.toLines().map { RouteRun(it) } }
    val songs = remember(history) {
        history.songs.take(MAP_SONGS).mapIndexedNotNull { i, song ->
            song.lastPlay.location?.let { MapSong(song.lastPlay.id, i + 1, song.track, it.point) }
        }
    }
    Box(modifier.fillMaxWidth().height(260.dp).clip(MaterialTheme.shapes.large)) {
        JourneyMap(
            lines = { lines },
            focus = remember(preview) { MapFocus.Fit(preview.map { it.position }) },
            start = preview.firstOrNull()?.position,
            end = preview.lastOrNull()?.position,
            songs = songs,
        )
    }
}

@Composable
private fun SongRow(place: Int, song: RouteSong, trips: Int) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        Text(
            place.toString(),
            Modifier.widthIn(min = 22.dp),
            style = MaterialTheme.typography.titleSmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AlbumArt(song.track, size = 52.dp)
        Column(Modifier.weight(1f)) {
            Text(song.track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            song.track.artist?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                stringResource(R.string.route_heard_on, song.trips, trips),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(pluralStringResource(R.plurals.route_plays, song.plays, song.plays), style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun TripRow(trip: JourneySummary, onOpen: () -> Unit) {
    val context = LocalContext.current
    val journey = trip.journey
    ContentCard(onClick = onOpen, padding = PaddingValues(Space.m)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l)) {
            RoutePreview(trip.preview, Modifier.size(52.dp).clip(MaterialTheme.shapes.medium))
            Column(Modifier.weight(1f)) {
                Text(
                    journey.title ?: defaultTitle(context, journey.startedAtMs, journey.zoneId),
                    style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(
                        R.string.triple,
                        formatDate(journey.startedAtMs, journey.zoneId),
                        formatTime(journey.startedAtMs, journey.zoneId),
                        formatDuration(context, journey.activeDurationMs(journey.endedAtMs ?: 0)),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private const val MAP_SONGS = 8
