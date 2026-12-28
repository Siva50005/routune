package com.routune.app.presentation.wrap

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.routune.app.R
import com.routune.app.domain.model.PlaybackEvent
import com.routune.app.domain.usecase.RouteReplay
import com.routune.app.maps.JourneyMap
import com.routune.app.maps.MapFocus
import com.routune.app.presentation.components.AlbumArt
import com.routune.app.presentation.components.Backdrop
import com.routune.app.presentation.components.ConfirmSheet
import com.routune.app.presentation.components.DemoBadge
import com.routune.app.presentation.components.EmptyState
import com.routune.app.presentation.components.PrimaryButton
import com.routune.app.presentation.components.ProviderLabel
import com.routune.app.presentation.components.RenameSheet
import com.routune.app.presentation.components.RoundIconButton
import com.routune.app.presentation.components.RoutuneSheet
import com.routune.app.presentation.components.SecondaryButton
import com.routune.app.presentation.components.SheetHeading
import com.routune.app.presentation.components.SwitchRow
import com.routune.app.presentation.components.defaultTitle
import com.routune.app.presentation.components.formatDistance
import com.routune.app.presentation.components.formatDuration
import com.routune.app.presentation.components.formatLongDate
import com.routune.app.presentation.components.formatTime
import com.routune.app.presentation.theme.GlassSurface
import com.routune.app.presentation.theme.LocalPalette
import com.routune.app.presentation.theme.LocalReduceMotion
import com.routune.app.presentation.theme.Space
import com.routune.app.presentation.theme.tabular
import kotlinx.coroutines.delay

/** The recap's three acts. */
enum class RecapPhase { INTRO, REVEAL, EXPLORE }

@Composable
fun RecapRoute(viewModel: RecapViewModel, playsOnOpen: Boolean, onClose: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(state.isDeleted) { if (state.isDeleted) onClose() }
    RecapScreen(
        state = state,
        startPhase = if (playsOnOpen) RecapPhase.INTRO else RecapPhase.EXPLORE,
        actions = RecapActions(
            close = onClose,
            select = viewModel::select,
            rename = viewModel::rename,
            delete = viewModel::delete,
            removeSong = viewModel::removeSong,
            openShare = viewModel::openShare,
            closeShare = viewModel::closeShare,
            setHideEnds = viewModel::setHideEnds,
            share = { viewModel.shareIntent()?.let(context::startActivity) },
        ),
    )
}

class RecapActions(
    val close: () -> Unit = {},
    val select: (String?) -> Unit = {},
    val rename: (String) -> Unit = {},
    val delete: () -> Unit = {},
    val removeSong: (String) -> Unit = {},
    val openShare: () -> Unit = {},
    val closeShare: () -> Unit = {},
    val setHideEnds: (Boolean) -> Unit = {},
    val share: () -> Unit = {},
)

private enum class RecapSheet { MENU, RENAME, DELETE }

@Composable
fun RecapScreen(
    state: RecapUiState,
    startPhase: RecapPhase,
    actions: RecapActions,
    modifier: Modifier = Modifier,
) {
    val recap = state.recap
    if (recap == null) {
        if (!state.isLoading && !state.isDeleted) {
            Column(modifier.safeDrawingPadding().padding(Space.edge)) {
                RoundIconButton(R.drawable.ic_close, stringResource(R.string.action_close), actions.close)
                EmptyState(R.drawable.ic_route, stringResource(R.string.recap_gone), stringResource(R.string.recap_gone_text))
            }
        }
        return
    }
    val reduceMotion = LocalReduceMotion.current
    // Without a route or with animations off there is nothing to play, so go straight to the finished picture.
    val canPlay = recap.hasRoute && !reduceMotion
    var phase by rememberSaveable { mutableStateOf(if (canPlay) startPhase else RecapPhase.EXPLORE) }
    var sheet by rememberSaveable { mutableStateOf<RecapSheet?>(null) }
    val progress = remember { Animatable(if (phase == RecapPhase.EXPLORE) 1f else 0f) }

    LaunchedEffect(phase) {
        when (phase) {
            RecapPhase.INTRO -> {
                progress.snapTo(0f)
                delay(INTRO_MS)
                phase = RecapPhase.REVEAL
            }
            RecapPhase.REVEAL -> {
                progress.snapTo(0f)
                delay(700) // Time for the camera to arrive at the start.
                val length = (recap.songs.size * MS_PER_SONG).coerceIn(SHORTEST_MS, LONGEST_MS)
                progress.animateTo(1f, tween(length, easing = GentleEnds))
                delay(1_100)
                phase = RecapPhase.EXPLORE
            }
            RecapPhase.EXPLORE -> progress.snapTo(1f)
        }
    }
    BackHandler(enabled = phase == RecapPhase.REVEAL) { phase = RecapPhase.EXPLORE }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val isWide = maxWidth >= 720.dp
        val sheetHeight = maxHeight * SHEET_SHARE
        val panelWidth = 420.dp
        val top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()

        val nearsEnd by remember { derivedStateOf { progress.value > 0.94f } }
        val selected = recap.songs.firstOrNull { it.playId == state.selectedPlayId }
        val span = (recap.stats.distanceM * 0.32).coerceIn(500.0, 60_000.0)
        val focus = remember(phase, nearsEnd, selected, recap) {
            when {
                phase == RecapPhase.EXPLORE && selected != null -> MapFocus.Place(selected.point, span.coerceAtMost(3_000.0))
                phase == RecapPhase.REVEAL && !nearsEnd -> MapFocus.Follow(span)
                else -> MapFocus.Fit(recap.routePoints)
            }
        }
        val isExploring = phase == RecapPhase.EXPLORE
        JourneyMap(
            lines = { recap.replay.drawnUpTo(progress.value) },
            focus = focus,
            modifier = Modifier.fillMaxSize(),
            contentPadding = when {
                isExploring && isWide -> PaddingValues(top = top + 56.dp, end = panelWidth)
                isExploring -> PaddingValues(top = top + 56.dp, bottom = sheetHeight - 24.dp)
                phase == RecapPhase.REVEAL -> PaddingValues(top = top + 72.dp, bottom = 190.dp)
                else -> PaddingValues()
            },
            head = { if (phase == RecapPhase.REVEAL) recap.replay.headAt(progress.value) else null },
            start = recap.replay.start,
            end = recap.replay.end.takeIf { isExploring || nearsEnd },
            songs = recap.songs,
            isSongVisible = remember(recap) {
                { song -> phase != RecapPhase.INTRO && progress.value >= (recap.progressByPlay[song.playId] ?: 0f) }
            },
            selectedPlayId = state.selectedPlayId,
            onSongClick = { if (isExploring) actions.select(it) },
        )
        if (!recap.hasRoute && isExploring) {
            Box(Modifier.fillMaxWidth().height(maxHeight - sheetHeight), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.recap_no_route), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        AnimatedVisibility(
            isExploring,
            Modifier.align(if (isWide) Alignment.CenterEnd else Alignment.BottomCenter),
            enter = slideInVertically(tween(650, easing = FastOutSlowInEasing)) { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            RecapPanel(
                recap = recap,
                selectedPlayId = state.selectedPlayId,
                onSelect = actions.select,
                onRemove = actions.removeSong,
                onShare = actions.openShare,
                onPlay = if (canPlay) {
                    {
                        actions.select(null)
                        phase = RecapPhase.INTRO
                    }
                } else {
                    null
                },
                modifier = if (isWide) {
                    Modifier.fillMaxHeight().padding(top = top).widthIn(max = panelWidth)
                } else {
                    Modifier.fillMaxWidth().height(sheetHeight)
                },
            )
        }
        AnimatedVisibility(
            isExploring && selected != null && !isWide,
            Modifier.align(Alignment.BottomCenter).padding(bottom = sheetHeight + Space.s),
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut(),
        ) {
            val play = recap.plays.firstOrNull { it.id == state.selectedPlayId }
            if (play != null) SelectedSong(play, recap.journey.zoneId)
        }
        TopBar(
            phase = phase,
            onClose = actions.close,
            onSkip = { phase = RecapPhase.EXPLORE },
            onMenu = { sheet = RecapSheet.MENU },
        )
        AnimatedVisibility(
            phase == RecapPhase.REVEAL,
            Modifier.align(Alignment.BottomCenter).safeDrawingPadding(),
            enter = slideInVertically { it / 2 } + fadeIn(tween(500)),
            exit = fadeOut(tween(200)),
        ) {
            RevealCard(recap) { progress.value }
        }
        AnimatedVisibility(phase == RecapPhase.INTRO, enter = fadeIn(tween(300)), exit = fadeOut(tween(700))) {
            Intro(recap) { phase = RecapPhase.REVEAL }
        }
    }

    val journey = recap.journey
    val name = journey.title ?: defaultTitle(LocalContext.current, journey.startedAtMs, journey.zoneId)
    when (sheet) {
        RecapSheet.MENU -> RoutuneSheet({ sheet = null }) {
            SheetHeading(name)
            SecondaryButton(
                stringResource(R.string.action_share), { sheet = null; actions.openShare() },
                Modifier.fillMaxWidth(), R.drawable.ic_share,
            )
            SecondaryButton(
                stringResource(R.string.action_rename), { sheet = RecapSheet.RENAME },
                Modifier.fillMaxWidth(), R.drawable.ic_edit,
            )
            SecondaryButton(
                stringResource(R.string.action_delete), { sheet = RecapSheet.DELETE },
                Modifier.fillMaxWidth(), R.drawable.ic_delete, isDestructive = true,
            )
        }
        RecapSheet.RENAME -> RenameSheet(journey.title.orEmpty(), { actions.rename(it); sheet = null }, { sheet = null })
        RecapSheet.DELETE -> ConfirmSheet(
            stringResource(R.string.delete_title), stringResource(R.string.delete_text),
            stringResource(R.string.action_delete), { sheet = null; actions.delete() }, { sheet = null },
            isDestructive = true,
        )
        null -> Unit
    }
    state.share?.let { ShareSheet(it, actions.setHideEnds, actions.share, actions.closeShare) }
}

@Composable
private fun TopBar(phase: RecapPhase, onClose: () -> Unit, onSkip: () -> Unit, onMenu: () -> Unit) {
    Row(
        Modifier.safeDrawingPadding().fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        GlassSurface(null, shape = CircleShape) {
            RoundIconButton(R.drawable.ic_close, stringResource(R.string.action_close), onClose)
        }
        GlassSurface(null, shape = CircleShape) {
            if (phase == RecapPhase.EXPLORE) {
                RoundIconButton(R.drawable.ic_more, stringResource(R.string.journey_options), onMenu)
            } else {
                Box(
                    Modifier.clip(CircleShape).clickable(onClick = onSkip)
                        .height(48.dp).padding(horizontal = Space.edge),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.action_skip), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

/** Act one: the journey in numbers, before the map takes over. */
@Composable
private fun Intro(recap: Recap, onContinue: () -> Unit) {
    val context = LocalContext.current
    val journey = recap.journey
    val stats = recap.stats
    val palette = LocalPalette.current
    val count = remember { Animatable(0f) }
    LaunchedEffect(Unit) { count.animateTo(1f, tween(1_600, delayMillis = 500, easing = FastOutSlowInEasing)) }

    Backdrop(Modifier.clickable(interactionSource = null, indication = null, onClick = onContinue)) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = Space.xxl).padding(top = 72.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Column(Modifier.rise(0)) {
                Text(
                    formatLongDate(journey.startedAtMs, journey.zoneId),
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.warm,
                )
                Spacer(Modifier.height(Space.s))
                Text(
                    journey.title ?: defaultTitle(context, journey.startedAtMs, journey.zoneId),
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.displayLarge,
                )
                Spacer(Modifier.height(Space.s))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(
                            R.string.time_range,
                            formatTime(journey.startedAtMs, journey.zoneId),
                            formatTime(journey.endedAtMs ?: journey.startedAtMs, journey.zoneId),
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (journey.isDemo) DemoBadge()
                }
            }
            Spacer(Modifier.height(Space.huge))
            BigNumber(formatDistance(context, stats.distanceM * count.value), stringResource(R.string.intro_travelled), 1)
            BigNumber(
                formatDuration(context, (stats.durationMs * count.value).toLong()),
                stringResource(R.string.intro_on_the_move), 2,
            )
            BigNumber(
                (stats.songCount * count.value).toInt().toString(),
                pluralStringResource(R.plurals.intro_songs, stats.songCount), 3,
            )
        }
    }
}

@Composable
private fun BigNumber(value: String, label: String, index: Int) {
    Column(Modifier.rise(index).padding(bottom = Space.xl).semantics(mergeDescendants = true) {}) {
        Text(
            value,
            style = MaterialTheme.typography.displayMedium.tabular().copy(
                brush = Brush.horizontalGradient(listOf(LocalPalette.current.routeStart, LocalPalette.current.routeEnd)),
            ),
            maxLines = 1,
        )
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A slower entrance than the rest of the app uses. This is the opening scene. */
@Composable
private fun Modifier.rise(index: Int): Modifier {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(800, delayMillis = 150 + index * 220, easing = FastOutSlowInEasing)) }
    return graphicsLayer {
        alpha = shown.value
        translationY = (1f - shown.value) * 36.dp.toPx()
    }
}

/** Act two: the song playing at this point of the line, while the route draws itself. */
@Composable
private fun RevealCard(recap: Recap, progress: () -> Float) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val palette = LocalPalette.current
    val stop: RouteReplay.Stop? by remember(recap) {
        derivedStateOf { recap.replay.stops.lastOrNull { it.progress <= progress() } }
    }
    LaunchedEffect(stop?.play?.id) {
        if (stop != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }
    GlassSurface(
        null,
        Modifier.padding(Space.l).widthIn(max = 480.dp).fillMaxWidth(),
        MaterialTheme.shapes.extraLarge,
    ) {
        Column(Modifier.padding(Space.edge), verticalArrangement = Arrangement.spacedBy(Space.l)) {
            AnimatedContent(
                stop,
                transitionSpec = {
                    (slideInVertically(tween(380)) { it / 2 } + fadeIn(tween(380))) togetherWith
                        (slideOutVertically(tween(240)) { -it / 2 } + fadeOut(tween(200)))
                },
                label = "stop",
            ) { shown ->
                Row(
                    Modifier.fillMaxWidth().height(64.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.l),
                ) {
                    if (shown == null) {
                        Text(stringResource(R.string.reveal_start), style = MaterialTheme.typography.titleMedium)
                    } else {
                        AlbumArt(shown.play.track, size = 64.dp)
                        Column(Modifier.weight(1f)) {
                            Text(
                                shown.play.track.title,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                listOfNotNull(
                                    shown.play.track.artist,
                                    formatTime(shown.play.startedAtMs, recap.journey.zoneId),
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Box(
                Modifier.fillMaxWidth().height(5.dp).drawBehind {
                    val round = CornerRadius(size.height / 2)
                    drawRoundRect(palette.hairline, cornerRadius = round)
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(palette.routeStart, palette.routeEnd), endX = size.width),
                        size = Size(size.width * progress(), size.height),
                        cornerRadius = round,
                    )
                },
            )
            val shownDistance by remember(recap) {
                // Rounded first, so the text changes a few times a second and not on every frame.
                derivedStateOf { formatDistance(context, recap.stats.distanceM * progress()) }
            }
            Text(
                stringResource(R.string.reveal_distance, shownDistance, formatDistance(context, recap.stats.distanceM)),
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** What a tapped marker shows, kept on the map so that both can be seen together. */
@Composable
private fun SelectedSong(play: PlaybackEvent, zoneId: String) {
    GlassSurface(null, Modifier.padding(horizontal = Space.l).widthIn(max = 480.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(Space.m).semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            AlbumArt(play.track, size = 58.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    play.track.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                play.track.artist?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ProviderLabel(play.track.provider, Modifier.padding(top = 2.dp))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(formatTime(play.startedAtMs, zoneId), style = MaterialTheme.typography.titleMedium.tabular())
                Text(
                    stringResource(
                        if (play.location?.isApproximate == true) R.string.place_approximate else R.string.song_started,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

@Composable
private fun ShareSheet(
    state: ShareUiState,
    onHideEnds: (Boolean) -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    RoutuneSheet(onDismiss) {
        SheetHeading(stringResource(R.string.share_journey))
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .height(340.dp)
                .widthIn(min = 192.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            val image = state.image
            if (image != null) {
                Image(
                    remember(image) { image.bitmap.asImageBitmap() },
                    contentDescription = stringResource(R.string.share_preview),
                    Modifier.fillMaxHeight().graphicsLayer { alpha = if (state.isWorking) 0.5f else 1f },
                )
            } else if (state.failed) {
                Text(stringResource(R.string.share_failed), Modifier.padding(Space.l), textAlign = TextAlign.Center)
            } else {
                CircularProgressIndicator()
            }
        }
        SwitchRow(
            title = stringResource(R.string.share_hide_ends),
            text = stringResource(R.string.share_hide_ends_text),
            isOn = state.hideEnds,
            onChange = onHideEnds,
        )
        if (!state.hideEnds) {
            Text(
                stringResource(R.string.share_warning),
                style = MaterialTheme.typography.bodySmall,
                color = LocalPalette.current.warm,
            )
        }
        PrimaryButton(
            stringResource(R.string.action_share), onShare, Modifier.fillMaxWidth(), R.drawable.ic_share,
            enabled = state.image != null && !state.isWorking,
        )
    }
}

private val GentleEnds = CubicBezierEasing(0.3f, 0.05f, 0.6f, 1f)
private const val INTRO_MS = 4_600L
private const val MS_PER_SONG = 2_400
private const val SHORTEST_MS = 9_000
private const val LONGEST_MS = 30_000
private const val SHEET_SHARE = 0.56f
