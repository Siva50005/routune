package com.routune.app.presentation.home

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.routune.app.R
import com.routune.app.domain.model.Journey
import com.routune.app.domain.model.JourneyStatus
import com.routune.app.domain.model.JourneySummary
import com.routune.app.domain.model.MusicMode
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.model.TravelType
import com.routune.app.maps.RoutePreview
import com.routune.app.presentation.components.ConfirmSheet
import com.routune.app.presentation.components.ContentCard
import com.routune.app.presentation.components.DemoBadge
import com.routune.app.presentation.components.IconDisc
import com.routune.app.presentation.components.LargeTitle
import com.routune.app.presentation.components.PrimaryButton
import com.routune.app.presentation.components.ScrollScreen
import com.routune.app.presentation.components.SectionTitle
import com.routune.app.presentation.components.StatRow
import com.routune.app.presentation.components.TravelTypePicker
import com.routune.app.presentation.components.defaultTitle
import com.routune.app.presentation.components.entrance
import com.routune.app.presentation.components.formatDate
import com.routune.app.presentation.components.formatDistance
import com.routune.app.presentation.components.formatDuration
import com.routune.app.presentation.components.formatKilometres
import com.routune.app.presentation.components.formatLongDate
import com.routune.app.presentation.components.SecondaryButton
import com.routune.app.presentation.components.providerName
import com.routune.app.presentation.components.rememberPress
import com.routune.app.presentation.connections.Connections
import com.routune.app.presentation.connections.LocationAccess
import com.routune.app.presentation.connections.PlayerStatus
import com.routune.app.presentation.connections.statusColor
import com.routune.app.presentation.connections.mapName
import com.routune.app.presentation.connections.statusText
import com.routune.app.presentation.theme.LocalPalette
import com.routune.app.presentation.theme.LocalReduceMotion
import com.routune.app.presentation.theme.Space
import java.time.Instant
import java.time.ZoneId

/** What stands between the Start button and a recording. One at a time. */
private enum class Hurdle { EXPLAIN_LOCATION, LOCATION_REFUSED, ONLY_APPROXIMATE, LOCATION_OFF, NO_MUSIC_ACCESS, REFUSED }

@Composable
fun HomeRoute(
    onOpenActive: () -> Unit,
    onOpenJourney: (String) -> Unit,
    onOpenConnections: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current
    var hurdle by rememberSaveable { mutableStateOf<Hurdle?>(null) }
    var acceptsNoMusic by rememberSaveable { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(state.action) {
        if (state.action.openJourney) {
            viewModel.actionHandled()
            onOpenActive()
        } else if (state.action.wasRefused) {
            viewModel.actionHandled()
            hurdle = Hurdle.REFUSED
        }
    }

    fun begin() = if (state.open == null) viewModel.start() else viewModel.resume()

    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // The answer doesn't matter for recording, so carry on either way.
        viewModel.notificationsAsked()
        begin()
    }

    fun afterLocation() {
        val connections = state.connections
        val wantsMusic = connections.musicMode == MusicMode.AUTOMATIC && !connections.musicAccess
        when {
            !connections.isLocationOn -> hurdle = Hurdle.LOCATION_OFF
            wantsMusic && !acceptsNoMusic && state.open == null -> hurdle = Hurdle.NO_MUSIC_ACCESS
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !connections.notifications &&
                !state.settings.notificationsAsked -> askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> begin()
        }
    }

    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        viewModel.locationAsked()
        viewModel.refresh()
        when {
            granted[Manifest.permission.ACCESS_FINE_LOCATION] == true -> afterLocation()
            granted[Manifest.permission.ACCESS_COARSE_LOCATION] == true -> hurdle = Hurdle.ONLY_APPROXIMATE
            else -> hurdle = Hurdle.LOCATION_REFUSED
        }
    }

    fun canAskLocation() = !state.settings.locationAsked || activity != null &&
        ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_FINE_LOCATION)

    fun requestLocation() = askLocation.launch(
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
    )

    fun openAppSettings() = context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
    )

    HomeScreen(
        state = state,
        onStart = {
            when (state.connections.location) {
                LocationAccess.PRECISE -> afterLocation()
                LocationAccess.APPROXIMATE -> hurdle = Hurdle.ONLY_APPROXIMATE
                LocationAccess.NONE -> hurdle = if (canAskLocation()) Hurdle.EXPLAIN_LOCATION else Hurdle.LOCATION_REFUSED
            }
        },
        onOpenActive = onOpenActive,
        onOpenJourney = onOpenJourney,
        onOpenConnections = onOpenConnections,
        onTravelType = viewModel::setTravelType,
    )

    val dismiss = { hurdle = null }
    when (hurdle) {
        Hurdle.EXPLAIN_LOCATION -> ConfirmSheet(
            stringResource(R.string.location_why_title), stringResource(R.string.location_why_text),
            stringResource(R.string.action_continue), { dismiss(); requestLocation() }, dismiss,
        )
        Hurdle.LOCATION_REFUSED -> ConfirmSheet(
            stringResource(R.string.location_refused_title), stringResource(R.string.location_refused_text),
            stringResource(R.string.action_open_settings), { dismiss(); openAppSettings() }, dismiss,
        )
        Hurdle.ONLY_APPROXIMATE -> ConfirmSheet(
            stringResource(R.string.location_approximate_title), stringResource(R.string.location_approximate_text),
            stringResource(R.string.action_allow_precise),
            { dismiss(); if (canAskLocation()) requestLocation() else openAppSettings() }, dismiss,
        )
        Hurdle.LOCATION_OFF -> ConfirmSheet(
            stringResource(R.string.location_off_title), stringResource(R.string.location_off_text),
            stringResource(R.string.action_open_settings),
            { dismiss(); context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }, dismiss,
        )
        Hurdle.NO_MUSIC_ACCESS -> ConfirmSheet(
            stringResource(R.string.no_music_title), stringResource(R.string.no_music_text),
            stringResource(R.string.action_set_up_music), { dismiss(); onOpenConnections() },
            onDismiss = dismiss,
            dismiss = stringResource(R.string.action_start_without_music),
            onSecondary = {
                dismiss()
                acceptsNoMusic = true
                afterLocation()
            },
        )
        Hurdle.REFUSED -> ConfirmSheet(
            stringResource(R.string.start_refused_title), stringResource(R.string.start_refused_text),
            stringResource(R.string.action_ok), dismiss, dismiss,
        )
        null -> Unit
    }
}

@Composable
fun HomeScreen(
    state: HomeUiState,
    onStart: () -> Unit,
    onOpenActive: () -> Unit,
    onOpenJourney: (String) -> Unit,
    onOpenConnections: () -> Unit,
    modifier: Modifier = Modifier,
    onTravelType: (TravelType?) -> Unit = {},
) {
    val context = LocalContext.current
    if (state.isLoading) return
    ScrollScreen(modifier, bottomRoom = Space.navigationBar, spacing = Space.xl) {
        item(key = "greeting") {
            Column(Modifier.entrance(0)) {
                Text(
                    formatLongDate(state.nowMs, state.zoneId),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Space.xs))
                LargeTitle(greeting(state))
            }
        }
        item(key = "hero") {
            Box(Modifier.entrance(1)) {
                val open = state.open
                if (open == null) {
                    StartHero(state.action.isBusy, state.settings.travelType, onTravelType, onStart)
                } else {
                    OpenJourneyCard(open, state.nowMs, state.action.isBusy, onStart, onOpenActive)
                }
            }
        }
        item(key = "totals") {
            StatRow(
                state.totals.journeys.toString() to pluralStringResource(R.plurals.journeys_label, state.totals.journeys),
                formatKilometres(state.totals.distanceM) to stringResource(R.string.stat_kilometres),
                formatDuration(context, state.totals.listenedMs) to stringResource(R.string.stat_listened),
                modifier = Modifier.entrance(2).padding(horizontal = Space.xs),
            )
        }
        state.recent?.let { recent ->
            item(key = "recent") {
                Column(Modifier.entrance(3), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                    SectionTitle(stringResource(R.string.home_recent))
                    RecentCard(recent) { onOpenJourney(recent.journey.id) }
                }
            }
        }
        item(key = "connections") {
            Column(Modifier.entrance(4), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                SectionTitle(stringResource(R.string.home_connections))
                ConnectionsCard(state.connections, onOpenConnections)
            }
        }
    }
}

@Composable
private fun greeting(state: HomeUiState): String {
    val hour = Instant.ofEpochMilli(state.nowMs).atZone(ZoneId.of(state.zoneId)).hour
    val text = stringResource(
        when (hour) {
            in 5..11 -> R.string.greeting_morning
            in 12..16 -> R.string.greeting_afternoon
            else -> R.string.greeting_evening
        },
    )
    val name = state.settings.displayName
    return if (name.isEmpty()) text else stringResource(R.string.greeting_named, text, name)
}

/** The one thing this screen is for. */
@Composable
private fun StartHero(isBusy: Boolean, travelType: TravelType?, onTravelType: (TravelType?) -> Unit, onStart: () -> Unit) {
    val palette = LocalPalette.current
    val haptics = LocalHapticFeedback.current
    val press = rememberPress()
    val wave = if (LocalReduceMotion.current) {
        null
    } else {
        rememberInfiniteTransition(label = "start").animateFloat(
            0f, 1f, infiniteRepeatable(tween(4_200, easing = LinearEasing), RepeatMode.Restart), label = "wave",
        )
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(272.dp).drawBehind {
                // Read while drawing, so the rings never recompose anything.
                val phase = wave?.value ?: 0.35f
                repeat(3) { i ->
                    val at = (phase + i / 3f) % 1f
                    drawCircle(
                        Brush.linearGradient(listOf(palette.routeStart, palette.routeEnd)),
                        radius = 88.dp.toPx() + at * 46.dp.toPx(),
                        alpha = (1f - at) * 0.34f,
                        style = Stroke(1.5.dp.toPx()),
                    )
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .size(176.dp)
                    .then(press.scale())
                    .shadow(28.dp, CircleShape, ambientColor = palette.actionStart, spotColor = palette.actionStart)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(palette.actionStart, palette.actionEnd)))
                    .background(
                        // A soft light from above makes the disc look like glass and not like a flat button.
                        Brush.verticalGradient(0f to Color.White.copy(alpha = 0.22f), 0.5f to Color.Transparent),
                    )
                    .clickable(press.source, ripple(color = Color.White), enabled = !isBusy, role = Role.Button) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onStart()
                    },
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (isBusy) {
                    CircularProgressIndicator(Modifier.size(38.dp), color = Color.White)
                } else {
                    Icon(painterResource(R.drawable.ic_route), null, Modifier.size(42.dp), tint = Color.White)
                }
                Spacer(Modifier.height(Space.s))
                Text(
                    stringResource(R.string.start_journey),
                    Modifier.padding(horizontal = Space.m),
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
            }
        }
        Text(
            stringResource(R.string.start_hint),
            Modifier.padding(horizontal = Space.xl),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TravelTypePicker(travelType, onTravelType, Modifier.padding(top = Space.l))
    }
}

@Composable
private fun OpenJourneyCard(journey: Journey, nowMs: Long, isBusy: Boolean, onResume: () -> Unit, onOpen: () -> Unit) {
    val context = LocalContext.current
    val isInterrupted = journey.status == JourneyStatus.INTERRUPTED
    ContentCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l)) {
            IconDisc(
                if (isInterrupted) R.drawable.ic_error else R.drawable.ic_route,
                size = 48.dp,
                tint = if (isInterrupted) LocalPalette.current.warm else MaterialTheme.colorScheme.primary,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(
                        when (journey.status) {
                            JourneyStatus.INTERRUPTED -> R.string.open_interrupted
                            JourneyStatus.PAUSED -> R.string.open_paused
                            else -> R.string.open_recording
                        },
                    ),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    stringResource(
                        R.string.pair,
                        formatDistance(context, journey.distanceM),
                        formatDuration(context, journey.activeDurationMs(nowMs)),
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (isInterrupted) {
            Text(
                stringResource(R.string.open_interrupted_text),
                Modifier.padding(top = Space.m),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(Space.l))
        if (isInterrupted) {
            PrimaryButton(
                stringResource(R.string.action_resume), onResume, Modifier.fillMaxWidth(), R.drawable.ic_play, !isBusy,
            )
            Spacer(Modifier.height(Space.s))
        }
        SecondaryButton(
            stringResource(R.string.action_open_journey), onOpen, Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun RecentCard(summary: JourneySummary, onClick: () -> Unit) {
    val context = LocalContext.current
    val journey = summary.journey
    ContentCard(onClick = onClick, padding = PaddingValues(0.dp)) {
        RoutePreview(summary.preview, Modifier.fillMaxWidth().height(156.dp))
        Column(Modifier.padding(Space.edge), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Text(
                    journey.title ?: defaultTitle(context, journey.startedAtMs, journey.zoneId),
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (journey.isDemo) DemoBadge()
            }
            Text(
                stringResource(
                    R.string.triple,
                    formatDate(journey.startedAtMs, journey.zoneId),
                    formatDistance(context, journey.distanceM),
                    pluralStringResource(R.plurals.songs, summary.songCount, summary.songCount),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ConnectionsCard(connections: Connections, onClick: () -> Unit) {
    ContentCard(onClick = onClick, padding = PaddingValues(vertical = Space.s)) {
        ProviderId.detectable.forEach { provider ->
            val status = connections.players[provider] ?: PlayerStatus.NEEDS_ACCESS
            ConnectionLine(
                R.drawable.ic_headphones,
                providerName(provider),
                statusText(status),
                statusColor(status),
            )
        }
        ConnectionLine(
            R.drawable.ic_map,
            mapName(connections.map),
            stringResource(R.string.map_ready),
            LocalPalette.current.success,
        )
    }
}

@Composable
private fun ConnectionLine(icon: Int, name: String, status: String, color: Color) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = Space.edge, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(Space.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(status, style = MaterialTheme.typography.bodySmall, color = color, textAlign = TextAlign.End)
    }
}
