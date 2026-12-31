package com.routune.app.presentation.activetrip

import android.content.ActivityNotFoundException
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.routune.app.R
import com.routune.app.domain.model.JourneyStatus
import com.routune.app.domain.model.MusicMode
import com.routune.app.domain.model.PlaybackEvent
import com.routune.app.domain.model.ProviderId
import com.routune.app.location.GpsState
import com.routune.app.domain.usecase.RouteRun
import com.routune.app.maps.JourneyMap
import com.routune.app.maps.MapFocus
import com.routune.app.maps.MapSong
import com.routune.app.music.spotify.LiveTrack
import com.routune.app.presentation.components.AlbumArt
import com.routune.app.presentation.components.ConfirmSheet
import com.routune.app.presentation.components.EmptyState
import com.routune.app.presentation.components.LyricsLine
import com.routune.app.presentation.components.PrimaryButton
import com.routune.app.presentation.components.ProviderLabel
import com.routune.app.presentation.components.RoundIconButton
import com.routune.app.presentation.components.RoutuneSheet
import com.routune.app.presentation.components.RoutuneTextField
import com.routune.app.presentation.components.SecondaryButton
import com.routune.app.presentation.components.SheetHeading
import com.routune.app.presentation.components.formatClock
import com.routune.app.presentation.components.formatDistance
import com.routune.app.presentation.components.formatTime
import com.routune.app.presentation.components.providerName
import com.routune.app.presentation.connections.PlayerStatus
import com.routune.app.presentation.theme.GlassSurface
import com.routune.app.presentation.theme.LocalPalette
import com.routune.app.presentation.theme.LocalReduceMotion
import com.routune.app.presentation.theme.Space
import com.routune.app.presentation.theme.tabular
import kotlinx.coroutines.delay

@Composable
fun ActiveJourneyRoute(
    onBack: () -> Unit,
    onEnded: (String) -> Unit,
    onOpenConnections: () -> Unit,
    viewModel: ActiveJourneyViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(state.endedJourneyId) { state.endedJourneyId?.let(onEnded) }
    LaunchedEffect(state.isLoading, state.journey == null, state.isEnding) {
        // Ended from the notification, so there is nothing left to show here.
        if (!state.isLoading && state.journey == null && !state.isEnding && state.endedJourneyId == null) onBack()
    }
    ActiveJourneyScreen(
        state = state,
        now = viewModel::now,
        elapsed = viewModel::elapsed,
        actions = ActiveActions(
            back = onBack,
            pause = viewModel::pause,
            resume = viewModel::resume,
            end = viewModel::end,
            addSong = viewModel::addManual,
            removeSong = viewModel::removeSong,
            playPause = viewModel::playPause,
            next = viewModel::next,
            previous = viewModel::previous,
            openPlayer = { provider ->
                try {
                    viewModel.openPlayer(provider)?.let(context::startActivity)
                } catch (e: ActivityNotFoundException) {
                    // Uninstalled a moment ago. The connections screen says so.
                    onOpenConnections()
                }
            },
            openConnections = onOpenConnections,
        ),
    )
}

class ActiveActions(
    val back: () -> Unit = {},
    val pause: () -> Unit = {},
    val resume: () -> Unit = {},
    val end: () -> Unit = {},
    val addSong: (String, String) -> Unit = { _, _ -> },
    val removeSong: (String) -> Unit = {},
    val playPause: () -> Unit = {},
    val next: () -> Unit = {},
    val previous: () -> Unit = {},
    val openPlayer: (ProviderId) -> Unit = {},
    val openConnections: () -> Unit = {},
)

private enum class ActiveSheet { END, ADD_SONG, SONGS }

@Composable
fun ActiveJourneyScreen(
    state: ActiveUiState,
    now: () -> Long,
    actions: ActiveActions,
    modifier: Modifier = Modifier,
    elapsed: () -> Long = { 0 },
) {
    val journey = state.journey ?: return
    var sheet by rememberSaveable { mutableStateOf<ActiveSheet?>(null) }
    var panelHeight by remember { mutableIntStateOf(0) }
    var showsAll by rememberSaveable { mutableStateOf(false) }
    val density = LocalDensity.current
    val top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    val isRecording = journey.status == JourneyStatus.RECORDING

    Box(modifier.fillMaxSize()) {
        val songs = remember(state.plays) {
            state.plays.mapIndexedNotNull { i, play ->
                play.location?.let { MapSong(play.id, i + 1, play.track, it.point) }
            }
        }
        val route = state.route
        JourneyMap(
            lines = { route.lines.map { RouteRun(it) } },
            focus = when {
                showsAll -> MapFocus.Fit(route.lines.flatten())
                route.here != null -> MapFocus.Place(route.here, NEARBY_M)
                else -> MapFocus.Fit(emptyList())
            },
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = top + 64.dp, bottom = with(density) { panelHeight.toDp() } + Space.l),
            head = { route.here },
            start = route.start,
            songs = songs,
            onSongClick = { sheet = ActiveSheet.SONGS },
        )
        Row(
            Modifier.safeDrawingPadding().fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassSurface(null, shape = CircleShape) {
                RoundIconButton(R.drawable.ic_arrow_back, stringResource(R.string.action_back), actions.back)
            }
            StatusPill(journey.status, state.gps, state.savesBattery)
            GlassSurface(null, shape = CircleShape) {
                RoundIconButton(
                    if (showsAll) R.drawable.ic_my_location else R.drawable.ic_route,
                    stringResource(if (showsAll) R.string.map_follow else R.string.map_show_all),
                    { showsAll = !showsAll },
                )
            }
        }
        GlassSurface(
            null,
            Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { panelHeight = it.height }
                .padding(horizontal = Space.m)
                .padding(bottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding() + Space.m)
                .widthIn(max = Space.maxContentWidth),
            shape = MaterialTheme.shapes.extraLarge,
        ) {
            Column(Modifier.padding(Space.edge), verticalArrangement = Arrangement.spacedBy(Space.l)) {
                LiveNumbers(state, now) { sheet = ActiveSheet.SONGS }
                NowPlaying(state, actions, elapsed)
                Controls(
                    isRecording = isRecording,
                    isEnding = state.isEnding,
                    onPauseResume = { if (isRecording) actions.pause() else actions.resume() },
                    onEnd = { sheet = ActiveSheet.END },
                    onAdd = { sheet = ActiveSheet.ADD_SONG },
                )
                if (state.resumeRefused) {
                    Text(
                        stringResource(R.string.start_refused_text),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }

    val close = { sheet = null }
    when (sheet) {
        ActiveSheet.END -> ConfirmSheet(
            title = stringResource(R.string.end_title),
            text = stringResource(R.string.end_text),
            confirm = stringResource(R.string.end_confirm),
            onConfirm = {
                close()
                actions.end()
            },
            onDismiss = close,
            dismiss = stringResource(R.string.end_keep),
        )
        ActiveSheet.ADD_SONG -> AddSongSheet(
            onAdd = { title, artist ->
                close()
                actions.addSong(title, artist)
            },
            onDismiss = close,
        )
        ActiveSheet.SONGS -> SongsSheet(state.plays, journey.zoneId, actions.removeSong, close)
        null -> Unit
    }
}

@Composable
private fun StatusPill(status: JourneyStatus, gps: GpsState, savesBattery: Boolean) {
    val palette = LocalPalette.current
    val colors = MaterialTheme.colorScheme
    val isRecording = status == JourneyStatus.RECORDING
    val isFine = isRecording && gps == GpsState.GOOD
    val color = when {
        !isRecording -> colors.onSurfaceVariant
        isFine -> palette.success
        else -> palette.warm
    }
    val pulse = if (isRecording && !LocalReduceMotion.current) {
        rememberInfiniteTransition(label = "pulse")
            .animateFloat(1f, 0.35f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse")
    } else {
        null
    }
    val text = stringResource(
        when {
            status == JourneyStatus.PAUSED -> R.string.status_paused
            status == JourneyStatus.INTERRUPTED -> R.string.status_interrupted
            gps == GpsState.SEARCHING -> R.string.status_searching
            gps == GpsState.WEAK -> R.string.status_weak
            gps == GpsState.LOST -> R.string.status_lost
            gps == GpsState.NO_PERMISSION -> R.string.status_no_permission
            else -> R.string.status_recording
        },
    )
    GlassSurface(null, shape = CircleShape) {
        Row(
            Modifier.padding(horizontal = Space.l, vertical = Space.m),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(9.dp).graphicsLayer { alpha = pulse?.value ?: 1f }.background(color, CircleShape))
            Text(text, style = MaterialTheme.typography.titleSmall)
            if (isRecording && savesBattery) {
                Icon(
                    painterResource(R.drawable.ic_battery_saver), stringResource(R.string.battery_saver_on),
                    Modifier.size(17.dp), tint = palette.success,
                )
            }
        }
    }
}

@Composable
private fun LiveNumbers(state: ActiveUiState, now: () -> Long, onSongs: () -> Unit) {
    val journey = state.journey ?: return
    val context = LocalContext.current
    var elapsed by remember { mutableStateOf(journey.activeDurationMs(now())) }
    LaunchedEffect(journey.status, journey.pausedMs, journey.pausedAtMs) {
        while (true) {
            elapsed = journey.activeDurationMs(now())
            if (journey.status != JourneyStatus.RECORDING) break
            delay(1_000 - elapsed % 1_000)
        }
    }
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(formatClock(elapsed), style = MaterialTheme.typography.displayMedium.tabular(), maxLines = 1)
            Text(
                stringResource(R.string.stat_duration),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                formatDistance(context, journey.distanceM),
                style = MaterialTheme.typography.headlineMedium.tabular(),
                maxLines = 1,
            )
            Row(
                Modifier.clip(CircleShape).clickable(onClick = onSongs).padding(vertical = Space.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    pluralStringResource(R.plurals.songs_detected, state.plays.size, state.plays.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Icon(
                    painterResource(R.drawable.ic_chevron_right), null, Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun NowPlaying(state: ActiveUiState, actions: ActiveActions, elapsed: () -> Long) {
    val current = state.current
    val live = state.liveOnly
    val lyrics = state.lyrics?.takeIf { it.trackId == current?.track?.id }
    // Kept while the line folds away.
    var lastLyrics by remember { mutableStateOf(lyrics) }
    if (lyrics != null) lastLyrics = lyrics
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(Space.m),
    ) {
        AnimatedContent(
            targetState = current?.track?.id ?: live?.uri,
            transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(160)) },
            label = "song",
        ) { shown ->
            when (shown) {
                null -> NoMusic(state, actions)
                current?.track?.id -> current?.let { CurrentSong(it, actions) }
                live?.uri -> live?.let { LiveSpotify(it, actions) }
                // The song that is fading out. Its details are already gone.
                else -> Spacer(Modifier.height(56.dp))
            }
        }
        AnimatedVisibility(lyrics != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            lastLyrics?.let { LyricsLine(it, elapsed, Modifier.padding(top = Space.s), isCalm = state.savesBattery) }
        }
    }
}

@Composable
private fun CurrentSong(play: PlaybackEvent, actions: ActiveActions) {
    SongLine(
        art = { AlbumArt(play.track, size = 56.dp) },
        title = play.track.title,
        artist = play.track.artist,
        isPlaying = play.isPlaying,
        actions = actions,
        onOpen = { actions.openPlayer(play.track.provider) },
    ) { ProviderLabel(play.track.provider) }
}

@Composable
private fun LiveSpotify(live: LiveTrack, actions: ActiveActions) {
    SongLine(
        art = {
            val image = live.artwork
            if (image == null) {
                AlbumArt(null, size = 56.dp)
            } else {
                Image(image.asImageBitmap(), null, Modifier.size(56.dp).clip(RoundedCornerShape(4.dp)))
            }
        },
        title = live.title,
        artist = live.artist,
        isPlaying = !live.isPaused,
        actions = actions,
        onOpen = { actions.openPlayer(ProviderId.SPOTIFY) },
    ) {
        Text(
            stringResource(R.string.live_not_saved),
            style = MaterialTheme.typography.labelMedium,
            color = LocalPalette.current.warm,
        )
    }
}

@Composable
private fun SongLine(
    art: @Composable () -> Unit,
    title: String,
    artist: String?,
    isPlaying: Boolean,
    actions: ActiveActions,
    onOpen: () -> Unit,
    footer: @Composable () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        Row(
            Modifier
                .weight(1f)
                .clip(MaterialTheme.shapes.small)
                .clickable(onClickLabel = stringResource(R.string.action_open_player), onClick = onOpen),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            art()
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (artist != null) {
                    Text(
                        artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                footer()
            }
        }
        Row {
            RoundIconButton(
                if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                actions.playPause,
                iconSize = 28.dp,
            )
            RoundIconButton(R.drawable.ic_skip_next, stringResource(R.string.player_next), actions.next, iconSize = 26.dp)
        }
    }
}

@Composable
private fun NoMusic(state: ActiveUiState, actions: ActiveActions) {
    val connections = state.connections
    val isPaused = state.journey?.status == JourneyStatus.PAUSED
    val needsSetUp = connections.musicMode == MusicMode.AUTOMATIC && !connections.musicAccess
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            AlbumArt(null, size = 48.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(
                        when {
                            isPaused -> R.string.music_paused_title
                            connections.musicMode == MusicMode.MANUAL_ONLY -> R.string.music_manual_title
                            needsSetUp -> R.string.music_off_title
                            else -> R.string.music_waiting_title
                        },
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    stringResource(
                        when {
                            isPaused -> R.string.music_paused_text
                            connections.musicMode == MusicMode.MANUAL_ONLY -> R.string.music_manual_text
                            needsSetUp -> R.string.music_off_text
                            else -> R.string.music_waiting_text
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (needsSetUp) {
            TextAction(stringResource(R.string.action_set_up_music), actions.openConnections)
        } else if (connections.musicMode == MusicMode.AUTOMATIC && !isPaused) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                ProviderId.detectable.forEach { provider ->
                    val status = connections.players[provider]
                    if (status != PlayerStatus.NOT_INSTALLED && status != null) {
                        TextAction(
                            stringResource(R.string.action_open_named, providerName(provider)),
                            { actions.openPlayer(provider) },
                            Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = Space.m, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Controls(
    isRecording: Boolean,
    isEnding: Boolean,
    onPauseResume: () -> Unit,
    onEnd: () -> Unit,
    onAdd: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        RoundIconButton(
            R.drawable.ic_add,
            stringResource(R.string.add_song),
            onAdd,
            size = 54.dp,
            background = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
        SecondaryButton(
            stringResource(if (isRecording) R.string.action_pause else R.string.action_resume),
            onPauseResume,
            // "Resume" is longer than "End", and both must fit on one line on a narrow phone.
            Modifier.weight(1.3f),
            if (isRecording) R.drawable.ic_pause else R.drawable.ic_play,
            enabled = !isEnding,
        )
        if (isEnding) {
            Box(Modifier.weight(1f).height(54.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), color = MaterialTheme.colorScheme.primary)
            }
        } else {
            PrimaryButton(stringResource(R.string.action_end), onEnd, Modifier.weight(1f), R.drawable.ic_flag)
        }
    }
}

@Composable
private fun AddSongSheet(onAdd: (String, String) -> Unit, onDismiss: () -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    var artist by rememberSaveable { mutableStateOf("") }
    val add = { if (title.isNotBlank()) onAdd(title, artist) }
    RoutuneSheet(onDismiss) {
        SheetHeading(stringResource(R.string.add_song), stringResource(R.string.add_song_text))
        RoutuneTextField(title, { title = it }, stringResource(R.string.song_title))
        RoutuneTextField(artist, { artist = it }, stringResource(R.string.song_artist), onDone = add)
        PrimaryButton(stringResource(R.string.add_song), add, Modifier.fillMaxWidth(), enabled = title.isNotBlank())
    }
}

@Composable
private fun SongsSheet(plays: List<PlaybackEvent>, zoneId: String, onRemove: (String) -> Unit, onDismiss: () -> Unit) {
    RoutuneSheet(onDismiss) {
        if (plays.isEmpty()) {
            EmptyState(R.drawable.ic_music_note, stringResource(R.string.songs_none), stringResource(R.string.songs_none_text))
            return@RoutuneSheet
        }
        SheetHeading(pluralStringResource(R.plurals.songs_detected, plays.size, plays.size))
        plays.asReversed().forEach { play ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                AlbumArt(play.track, size = 46.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        play.track.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listOfNotNull(formatTime(play.startedAtMs, zoneId), play.track.artist).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // The song still playing would only be written again, so it can go once it has finished.
                if (play.endedAtMs != null) {
                    RoundIconButton(
                        R.drawable.ic_delete,
                        stringResource(R.string.remove_song, play.track.title),
                        { onRemove(play.id) },
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** How much ground the live map shows from side to side. */
private const val NEARBY_M = 900.0
