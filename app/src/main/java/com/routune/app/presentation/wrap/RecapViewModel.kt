package com.routune.app.presentation.wrap

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.routune.app.data.export.ShareCard
import com.routune.app.data.export.ShareCardMaker
import com.routune.app.data.export.ShareOptions
import com.routune.app.data.video.JourneyVideoMaker
import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.JourneyDetails
import com.routune.app.domain.model.RouteColour
import com.routune.app.domain.model.TravelType
import com.routune.app.domain.repository.JourneyRepository
import com.routune.app.domain.repository.SettingsRepository
import com.routune.app.domain.usecase.ColouredRoute
import com.routune.app.domain.usecase.JourneyStats
import com.routune.app.domain.usecase.JourneyWeather
import com.routune.app.domain.usecase.RouteReplay
import com.routune.app.domain.usecase.SongsOfRoute
import com.routune.app.domain.usecase.WeatherResult
import com.routune.app.domain.usecase.colourRoute
import com.routune.app.domain.usecase.journeyStats
import com.routune.app.maps.MapSong
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Everything a recap shows, worked out once from the saved journey. */
class Recap(val details: JourneyDetails, val colour: RouteColour = RouteColour.PLAIN) {
    val journey = details.journey
    val plays = details.plays
    val stats: JourneyStats = journeyStats(details)
    val route: ColouredRoute = colourRoute(details.points, plays, colour, tolerance(journey.distanceM))
    val replay = RouteReplay(route.points, plays, route.shades)
    val songs: List<MapSong> = replay.stops.map { MapSong(it.play.id, it.index, it.play.track, it.point) }
    val progressByPlay: Map<String, Float> = replay.stops.associate { it.play.id to it.progress }
    val routePoints: List<GeoPoint> = route.points.map { it.position }

    val hasRoute: Boolean get() = routePoints.size > 1

    /** Finer for a walk, coarser for a long drive, so the line never holds more points than a screen can show. */
    private fun tolerance(distanceM: Double) = (distanceM / 4_000).coerceIn(2.0, 60.0)
}

data class ShareUiState(
    val hideEnds: Boolean = true,
    val image: ShareCard? = null,
    val isWorking: Boolean = false,
    val failed: Boolean = false,
    val showsVideo: Boolean = false,
    val video: VideoState = VideoState.None,
)

sealed interface VideoState {
    data object None : VideoState
    data class Making(val progress: Float) : VideoState
    data class Ready(val file: File, val saved: SaveState = SaveState.NOT_YET) : VideoState
    data object Failed : VideoState
}

enum class SaveState { NOT_YET, SAVED, FAILED }

data class WeatherUiState(val isOn: Boolean = false, val isLoading: Boolean = false, val failed: Boolean = false)

data class RecapUiState(
    val isLoading: Boolean = true,
    /** Null after loading means the journey no longer exists. */
    val recap: Recap? = null,
    val selectedPlayId: String? = null,
    val share: ShareUiState? = null,
    val isDeleted: Boolean = false,
    val weather: WeatherUiState = WeatherUiState(),
    /** How many journeys went this way, this one included. */
    val tripsOnRoute: Int = 1,
)

@HiltViewModel(assistedFactory = RecapViewModel.Factory::class)
class RecapViewModel @AssistedInject constructor(
    @Assisted private val journeyId: String,
    private val journeys: JourneyRepository,
    private val settings: SettingsRepository,
    private val cards: ShareCardMaker,
    private val videos: JourneyVideoMaker,
    private val weather: JourneyWeather,
    songsOfRoute: SongsOfRoute,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(journeyId: String): RecapViewModel
    }

    private data class Extras(
        val selected: String? = null,
        val share: ShareUiState? = null,
        val isDeleted: Boolean = false,
        val isWeatherLoading: Boolean = false,
        val weatherFailed: Boolean = false,
    )

    private val extras = MutableStateFlow(Extras())
    private var drawing: Job? = null
    private var filming: Job? = null

    private val colour = settings.settings.map { it.routeColour }.distinctUntilChanged()
    private val weatherOn = settings.settings.map { it.weatherEnabled }.distinctUntilChanged()

    private val recap = combine(journeys.observeDetails(journeyId), colour) { details, colour ->
        details?.let { Recap(it, colour) }
    }.flowOn(Dispatchers.Default)

    private val trips = songsOfRoute.observeTrips(journeyId).map { it.size }.onStart { emit(1) }.distinctUntilChanged()

    val uiState: StateFlow<RecapUiState> =
        combine(recap, trips, weatherOn, extras) { recap, trips, weatherOn, extras ->
            RecapUiState(
                isLoading = false,
                recap = recap,
                selectedPlayId = extras.selected,
                share = extras.share,
                isDeleted = extras.isDeleted,
                weather = WeatherUiState(weatherOn, extras.isWeatherLoading, extras.weatherFailed),
                tripsOnRoute = trips,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecapUiState())

    init {
        // Now, and again if the user turns the weather on while looking at this journey.
        viewModelScope.launch { weatherOn.collect { if (it) loadWeather() } }
    }

    /** Choosing the chosen song again lets it go. */
    fun select(playId: String?) = extras.update { it.copy(selected = playId.takeIf { _ -> it.selected != playId }) }

    fun rename(title: String) {
        viewModelScope.launch { journeys.rename(journeyId, title) }
    }

    fun setTravelType(type: TravelType?) {
        viewModelScope.launch { journeys.setTravelType(journeyId, type) }
    }

    fun setColour(colour: RouteColour) {
        viewModelScope.launch { settings.update { it.copy(routeColour = colour) } }
    }

    fun turnOnWeather() {
        viewModelScope.launch { settings.update { it.copy(weatherEnabled = true) } }
    }

    fun retryWeather() {
        viewModelScope.launch { loadWeather() }
    }

    private suspend fun loadWeather() {
        if (extras.value.isWeatherLoading) return
        val details = journeys.details(journeyId) ?: return
        extras.update { it.copy(isWeatherLoading = true, weatherFailed = false) }
        val result = weather.fetch(details)
        extras.update { it.copy(isWeatherLoading = false, weatherFailed = result == WeatherResult.UNAVAILABLE) }
    }

    fun delete() {
        viewModelScope.launch {
            journeys.delete(journeyId)
            extras.update { it.copy(isDeleted = true) }
        }
    }

    fun removeSong(playId: String) {
        viewModelScope.launch {
            extras.update { it.copy(selected = null) }
            journeys.removePlay(playId)
        }
    }

    fun openShare() = draw(ShareUiState())

    fun setHideEnds(hide: Boolean) {
        filming?.cancel()
        // A video that is already made shows the old choice, so it has to be made again.
        draw((extras.value.share ?: ShareUiState()).copy(hideEnds = hide, video = VideoState.None))
    }

    fun showVideo(shows: Boolean) = changeShare { it.copy(showsVideo = shows) }

    fun closeShare() {
        drawing?.cancel()
        filming?.cancel()
        extras.update { it.copy(share = null) }
    }

    fun makeVideo() {
        val share = extras.value.share ?: return
        filming?.cancel()
        changeShare { it.copy(video = VideoState.Making(0f)) }
        filming = viewModelScope.launch {
            val details = journeys.details(journeyId)
            val file = details?.let {
                videos.create(it, options(share.hideEnds)) { progress ->
                    changeShare { now -> if (now.video is VideoState.Making) now.copy(video = VideoState.Making(progress)) else now }
                }
            }
            changeShare { it.copy(video = file?.let { made -> VideoState.Ready(made) } ?: VideoState.Failed) }
        }
    }

    fun saveVideo() {
        val ready = extras.value.share?.video as? VideoState.Ready ?: return
        viewModelScope.launch {
            val saved = if (videos.save(ready.file) != null) SaveState.SAVED else SaveState.FAILED
            changeShare { if (it.video is VideoState.Ready) it.copy(video = ready.copy(saved = saved)) else it }
        }
    }

    /** Called when the user presses Share, and never before. */
    fun shareIntent(): Intent? {
        val share = extras.value.share ?: return null
        if (!share.showsVideo) return share.image?.let { ShareCardMaker.shareIntent(context, it.file, "image/png") }
        val video = share.video as? VideoState.Ready ?: return null
        return ShareCardMaker.shareIntent(context, video.file, JourneyVideoMaker.VIDEO_TYPE)
    }

    private fun changeShare(change: (ShareUiState) -> ShareUiState) = extras.update { it.copy(share = it.share?.let(change)) }

    private suspend fun options(hideEnds: Boolean) = ShareOptions(hideEnds, colour.first())

    private fun draw(state: ShareUiState) {
        drawing?.cancel()
        extras.update { it.copy(share = state.copy(isWorking = true, failed = false)) }
        drawing = viewModelScope.launch {
            val image = journeys.details(journeyId)?.let { cards.create(it, options(state.hideEnds)) }
            changeShare { it.copy(image = image, isWorking = false, failed = image == null) }
        }
    }
}
