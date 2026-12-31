package com.routune.app.presentation.activetrip

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.routune.app.di.ApplicationScope
import com.routune.app.domain.TimeSource
import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.Journey
import com.routune.app.domain.model.JourneyStatus
import com.routune.app.domain.model.PlaybackEvent
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.model.RoutePoint
import com.routune.app.domain.repository.JourneyRepository
import com.routune.app.domain.usecase.AddManualSong
import com.routune.app.domain.usecase.JourneyLifecycle
import com.routune.app.domain.usecase.simplify
import com.routune.app.domain.usecase.toLines
import com.routune.app.location.GpsState
import com.routune.app.location.JourneyTracker
import com.routune.app.music.LiveLyrics
import com.routune.app.music.NowLyrics
import com.routune.app.music.PlayerApps
import com.routune.app.music.PlayerControls
import com.routune.app.music.SpotifyMusicProvider
import com.routune.app.music.YouTubeMusicProvider
import com.routune.app.music.spotify.LiveTrack
import com.routune.app.music.spotify.SpotifyLive
import com.routune.app.music.spotify.SpotifyState
import com.routune.app.presentation.connections.Connections
import com.routune.app.presentation.connections.ConnectionsMonitor
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ActiveRoute(val lines: List<List<GeoPoint>> = emptyList(), val start: GeoPoint? = null, val here: GeoPoint? = null)

data class ActiveUiState(
    val isLoading: Boolean = true,
    val journey: Journey? = null,
    val route: ActiveRoute = ActiveRoute(),
    val plays: List<PlaybackEvent> = emptyList(),
    val savesBattery: Boolean = false,
    val gps: GpsState = GpsState.SEARCHING,
    val connections: Connections = Connections(),
    val isEnding: Boolean = false,
    val endedJourneyId: String? = null,
    val resumeRefused: Boolean = false,
    /** Null when lyrics are off or unknown. They may belong to the song before or after [current] for a moment. */
    val lyrics: NowLyrics? = null,
) {
    /** The song still going, or paused in its player. */
    val current: PlaybackEvent? get() = plays.lastOrNull { it.endedAtMs == null }

    /** Spotify's own report, shown only when Android's isn't available. It is never saved. */
    val liveOnly: LiveTrack?
        get() = (connections.spotifyLive as? SpotifyState.Connected)?.now?.takeIf { !connections.musicAccess }
}

@HiltViewModel
class ActiveJourneyViewModel @Inject constructor(
    private val journeys: JourneyRepository,
    tracker: JourneyTracker,
    private val lifecycle: JourneyLifecycle,
    private val addSong: AddManualSong,
    private val connections: ConnectionsMonitor,
    private val spotifyLive: SpotifyLive,
    private val spotify: SpotifyMusicProvider,
    private val youTubeMusic: YouTubeMusicProvider,
    private val apps: PlayerApps,
    private val time: TimeSource,
    liveLyrics: LiveLyrics,
    @param:ApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {
    private data class Progress(val isEnding: Boolean = false, val ended: String? = null, val refused: Boolean = false)
    private data class Recorded(val journey: Journey?, val route: ActiveRoute, val plays: List<PlaybackEvent>)

    private val progress = MutableStateFlow(Progress())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val recorded: Flow<Recorded> = journeys.observeOpenJourney()
        .distinctUntilChangedBy { it?.id }
        .flatMapLatest { open ->
            if (open == null) return@flatMapLatest flowOf(Recorded(null, ActiveRoute(), emptyList()))
            val route = journeys.observeRoute(open.id).conflate().map(::toRoute).flowOn(Dispatchers.Default)
            combine(journeys.observeOpenJourney(), route, journeys.observePlays(open.id), ::Recorded)
        }

    /** An extra. The screen must never wait for it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val lyrics: Flow<NowLyrics?> = journeys.observeOpenJourney()
        .map { it?.status == JourneyStatus.RECORDING }
        .distinctUntilChanged()
        .flatMapLatest { isRecording -> if (isRecording) liveLyrics.follow() else flowOf(null) }

    val uiState: StateFlow<ActiveUiState> =
        combine(recorded, tracker.gps, tracker.savesBattery, connections.connections, progress) { saved, gps, saves, connected, at ->
            ActiveUiState(
                isLoading = false,
                journey = saved.journey,
                route = saved.route,
                plays = saved.plays,
                savesBattery = saves,
                gps = gps,
                connections = connected,
                isEnding = at.isEnding,
                endedJourneyId = at.ended,
                resumeRefused = at.refused,
            )
        }.combine(lyrics.onStart { emit(null) }) { state, words -> state.copy(lyrics = words) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActiveUiState())

    fun now(): Long = time.wallMs()
    fun elapsed(): Long = time.elapsedMs()

    fun refresh() {
        connections.refresh()
        spotifyLive.connect(askUser = false)
    }

    fun pause() {
        applicationScope.launch { lifecycle.pause() }
    }

    fun resume() {
        applicationScope.launch { progress.value = Progress(refused = !lifecycle.resume()) }
    }

    /** Runs in the application scope: leaving the screen must not cut the saving short. */
    fun end() {
        if (progress.value.isEnding) return
        progress.value = Progress(isEnding = true)
        applicationScope.launch { progress.value = Progress(ended = lifecycle.end()) }
    }

    fun addManual(title: String, artist: String) {
        val id = uiState.value.journey?.id ?: return
        applicationScope.launch { addSong(id, title, artist) }
    }

    fun removeSong(playId: String) {
        viewModelScope.launch { journeys.removePlay(playId) }
    }

    fun playPause() = controls()?.playPause() ?: Unit
    fun next() = controls()?.next() ?: Unit
    fun previous() = controls()?.previous() ?: Unit

    fun openPlayer(provider: ProviderId): Intent? = apps.openIntent(provider)

    /** Spotify's own SDK drives Spotify when it is connected. Otherwise the buttons go through the media session. */
    private fun controls(): PlayerControls? {
        val provider = uiState.value.current?.track?.provider ?: ProviderId.SPOTIFY
        return when {
            provider == ProviderId.SPOTIFY && spotifyLive.state.value is SpotifyState.Connected -> spotifyLive
            provider == ProviderId.SPOTIFY -> spotify.controls()
            else -> youTubeMusic.controls()
        }
    }

    private fun toRoute(points: List<RoutePoint>): ActiveRoute = ActiveRoute(
        lines = simplify(points, LIVE_TOLERANCE_M).toLines(),
        start = points.firstOrNull()?.position,
        here = points.lastOrNull()?.position,
    )

    private companion object {
        const val LIVE_TOLERANCE_M = 4.0
    }
}
