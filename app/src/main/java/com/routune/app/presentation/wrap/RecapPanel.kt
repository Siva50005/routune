package com.routune.app.presentation.wrap

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.routune.app.R
import com.routune.app.domain.model.PlaySource
import com.routune.app.domain.model.PlaybackEvent
import com.routune.app.domain.usecase.JourneyStats
import com.routune.app.presentation.components.AlbumArt
import com.routune.app.presentation.components.ConfirmSheet
import com.routune.app.presentation.components.ContentCard
import com.routune.app.presentation.components.DemoBadge
import com.routune.app.presentation.components.PrimaryButton
import com.routune.app.presentation.components.ProviderLabel
import com.routune.app.presentation.components.RoundIconButton
import com.routune.app.presentation.components.SectionTitle
import com.routune.app.presentation.components.StatRow
import com.routune.app.presentation.components.defaultTitle
import com.routune.app.presentation.components.entrance
import com.routune.app.presentation.components.formatClock
import com.routune.app.presentation.components.formatDistance
import com.routune.app.presentation.components.formatDuration
import com.routune.app.presentation.components.formatLongDate
import com.routune.app.presentation.components.formatSpeed
import com.routune.app.presentation.components.formatTime
import com.routune.app.presentation.components.icon
import com.routune.app.presentation.components.phrase
import com.routune.app.presentation.theme.LocalPalette
import com.routune.app.presentation.theme.Space
import com.routune.app.presentation.theme.tabular

/** Act three: the soundtrack and the numbers, in step with the map above. */
@Composable
internal fun RecapPanel(
    state: RecapUiState,
    recap: Recap,
    actions: RecapActions,
    onPlay: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val journey = recap.journey
    val stats = recap.stats
    val list = rememberLazyListState()
    val selectedPlayId = state.selectedPlayId
    val hasTrips = state.tripsOnRoute > 1
    val hasWeather = recap.details.weather.isNotEmpty()
    var removing by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(selectedPlayId) {
        val index = recap.plays.indexOfFirst { it.id == selectedPlayId }
        val above = 3 + listOf(recap.hasRoute, hasTrips, hasWeather).count { it }
        if (index >= 0) list.animateScrollToItem(index + above, scrollOffset = -120)
    }

    val shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Box(modifier.shadow(24.dp, shape).clip(shape).background(palette.backdropTop)) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = list,
                contentPadding = PaddingValues(
                    start = Space.edge, end = Space.edge, top = Space.xl,
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + Space.xl,
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item(key = "title") {
                    Row(Modifier.wide(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Space.s),
                            ) {
                                Text(
                                    journey.title ?: defaultTitle(context, journey.startedAtMs, journey.zoneId),
                                    Modifier.weight(1f, fill = false).semantics { heading() },
                                    style = MaterialTheme.typography.headlineMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (journey.isDemo) DemoBadge()
                            }
                            Text(
                                stringResource(
                                    R.string.pair,
                                    formatLongDate(journey.startedAtMs, journey.zoneId),
                                    stringResource(
                                        R.string.time_range,
                                        formatTime(journey.startedAtMs, journey.zoneId),
                                        formatTime(journey.endedAtMs ?: journey.startedAtMs, journey.zoneId),
                                    ),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            journey.travelType?.let { type ->
                                Row(
                                    Modifier.padding(top = Space.xs),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Space.xs),
                                ) {
                                    Icon(painterResource(type.icon), null, Modifier.size(17.dp), tint = palette.warm)
                                    Text(stringResource(type.phrase), style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                        RoundIconButton(
                            R.drawable.ic_share,
                            stringResource(R.string.action_share),
                            actions.openShare,
                            background = MaterialTheme.colorScheme.surfaceContainerHigh,
                        )
                    }
                }
                item(key = "headline") {
                    Column(Modifier.wide().padding(vertical = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.xl)) {
                        StatRow(
                            formatDistance(context, stats.distanceM) to stringResource(R.string.stat_distance),
                            formatDuration(context, stats.durationMs) to stringResource(R.string.stat_duration),
                            stats.songCount.toString() to pluralStringResource(R.plurals.songs_label, stats.songCount),
                        )
                        if (onPlay != null) {
                            PrimaryButton(
                                stringResource(R.string.action_relive), onPlay, Modifier.fillMaxWidth(), R.drawable.ic_play,
                            )
                        }
                    }
                }
                if (recap.hasRoute) {
                    item(key = "colours") { RouteColourCard(recap, actions.setColour, Modifier.wide().padding(bottom = Space.l)) }
                }
                if (hasTrips) {
                    item(key = "trips") {
                        RouteTripsCard(state.tripsOnRoute, actions.openRouteSongs, Modifier.wide().padding(bottom = Space.l))
                    }
                }
                if (hasWeather) {
                    item(key = "weather") {
                        WeatherCard(recap.details.weather, journey.zoneId, Modifier.wide().padding(bottom = Space.l))
                    }
                }
                item(key = "soundtrack") {
                    Column(Modifier.wide().padding(bottom = Space.s)) {
                        SectionTitle(stringResource(R.string.soundtrack))
                        if (recap.plays.isEmpty()) {
                            Text(
                                stringResource(R.string.soundtrack_empty),
                                Modifier.padding(top = Space.s),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                itemsIndexed(recap.plays, key = { _, play -> play.id }, contentType = { _, _ -> "song" }) { i, play ->
                    TimelineRow(
                        play = play,
                        number = i + 1,
                        isFirst = i == 0,
                        isLast = i == recap.plays.lastIndex,
                        isSelected = play.id == selectedPlayId,
                        shade = recap.route.shadeByPlay[play.id]?.let(palette::color),
                        zoneId = journey.zoneId,
                        onClick = { actions.select(play.id) },
                        onRemove = { removing = play.id },
                        modifier = Modifier.wide().entrance(i),
                    )
                }
                item(key = "stats") { Numbers(stats, Modifier.wide().padding(top = Space.xl)) }
                if (!hasWeather && !journey.isDemo && recap.routePoints.isNotEmpty()) {
                    item(key = "weather-offer") {
                        WeatherOffer(state.weather, actions, Modifier.wide().padding(top = Space.xl))
                    }
                }
            }
        }
    }

    removing?.let { id ->
        ConfirmSheet(
            stringResource(R.string.remove_song_title), stringResource(R.string.remove_song_text),
            stringResource(R.string.action_remove), { removing = null; actions.removeSong(id) }, { removing = null },
            isDestructive = true,
        )
    }
}

private fun Modifier.wide() = widthIn(max = Space.maxContentWidth).fillMaxWidth()

@Composable
private fun TimelineRow(
    play: PlaybackEvent,
    number: Int,
    isFirst: Boolean,
    isLast: Boolean,
    isSelected: Boolean,
    /** The song's colour on the map, when the route is coloured by song or artist. */
    shade: Color?,
    zoneId: String,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val palette = LocalPalette.current
    val background by animateColorAsState(
        colors.primary.copy(alpha = if (isSelected) 0.15f else 0f), label = "selected",
    )
    Row(
        modifier
            .height(IntrinsicSize.Min)
            .clip(MaterialTheme.shapes.medium)
            .background(background)
            .clickable(onClickLabel = stringResource(R.string.show_on_map), onClick = onClick)
            .semantics { selected = isSelected },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The rail that ties the songs together, numbered as they are on the map.
        Box(Modifier.width(38.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Column(Modifier.fillMaxHeight()) {
                Box(Modifier.weight(1f).width(2.dp).background(if (isFirst) Color.Transparent else colors.outlineVariant))
                Box(Modifier.weight(1f).width(2.dp).background(if (isLast) Color.Transparent else colors.outlineVariant))
            }
            Box(
                Modifier
                    .background(shade ?: if (isSelected) palette.actionStart else palette.cardRaised, CircleShape)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    number.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (shade != null) palette.onRoute else if (isSelected) Color.White else colors.onSurface,
                )
            }
        }
        AlbumArt(play.track, Modifier.padding(vertical = Space.s), size = 56.dp)
        Column(Modifier.weight(1f).padding(horizontal = Space.m, vertical = Space.s)) {
            Text(
                play.track.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = if (isSelected) 3 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            play.track.artist?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ProviderLabel(play.track.provider, Modifier.padding(top = 2.dp))
            if (play.location == null) {
                Text(
                    stringResource(R.string.place_unknown),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.warm,
                )
            }
        }
        if (isSelected) {
            RoundIconButton(
                R.drawable.ic_delete, stringResource(R.string.remove_song, play.track.title), onRemove,
                tint = colors.onSurfaceVariant, iconSize = 20.dp,
            )
        }
        Column(Modifier.padding(end = Space.s), horizontalAlignment = Alignment.End) {
            Text(formatTime(play.startedAtMs, zoneId), style = MaterialTheme.typography.titleSmall.tabular())
            if (play.source != PlaySource.MANUAL) {
                Text(
                    stringResource(R.string.heard_for, formatClock(play.listenedMs)),
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Numbers(stats: JourneyStats, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.m)) {
        SectionTitle(stringResource(R.string.numbers))
        ContentCard(padding = PaddingValues(horizontal = Space.edge, vertical = Space.s)) {
            Line(stringResource(R.string.stat_listening), formatDuration(context, stats.listenedMs))
            if (stats.pausedMs >= 60_000) {
                Line(stringResource(R.string.stat_paused), formatDuration(context, stats.pausedMs))
            }
            stats.averageSpeedMps?.let { Line(stringResource(R.string.stat_speed), formatSpeed(context, it)) }
            if (stats.songCount > 0) Line(stringResource(R.string.stat_unique), stats.uniqueTracks.toString())
            stats.mostPlayedArtist?.let {
                Line(stringResource(R.string.stat_top_artist), it.artist, formatDuration(context, it.listenedMs))
            }
            stats.mostFrequentArtist?.takeIf { it.plays > 1 }?.let {
                Line(
                    stringResource(R.string.stat_frequent_artist), it.artist,
                    pluralStringResource(R.plurals.songs, it.plays, it.plays),
                )
            }
            stats.longestPlay?.let {
                Line(stringResource(R.string.stat_longest), it.track.title, formatClock(it.listenedMs))
            }
        }
        Text(
            stringResource(R.string.numbers_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Line(label: String, value: String, detail: String? = null) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 11.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Space.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
