package com.routune.app.presentation.wrap

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.routune.app.data.export.ShareCard
import com.routune.app.data.export.ShareCardOptions
import com.routune.app.data.export.ShareCardMaker
import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.JourneyDetails
import com.routune.app.domain.repository.JourneyRepository
import com.routune.app.domain.usecase.JourneyStats
import com.routune.app.domain.usecase.RouteReplay
import com.routune.app.domain.usecase.journeyStats
import com.routune.app.domain.usecase.simplify
import com.routune.app.domain.usecase.smooth
import com.routune.app.maps.MapSong
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Everything a recap shows, worked out once from the saved journey. */
class Recap(val details: JourneyDetails) {
    val journey = details.journey
    val plays = details.plays
    val stats: JourneyStats = journeyStats(details)
    val replay: RouteReplay
    val songs: List<MapSong>
    val routePoints: List<GeoPoint>
    val progressByPlay: Map<String, Float>

    init {
        val shown = simplify(smooth(details.points), tolerance(details.journey.distanceM))
        replay = RouteReplay(shown, details.plays)
        songs = replay.stops.map { MapSong(it.play.id, it.index, it.play.track, it.point) }
        progressByPlay = replay.stops.associate { it.play.id to it.progress }
        routePoints = shown.map { it.position }
    }

    val hasRoute: Boolean get() = routePoints.size > 1

    /** Finer for a walk, coarser for a long drive, so the line never holds more points than a screen can show. */
    private fun tolerance(distanceM: Double) = (distanceM / 4_000).coerceIn(2.0, 60.0)
}

data class ShareUiState(
    val hideEnds: Boolean = true,
    val image: ShareCard? = null,
    val isWorking: Boolean = false,
    val failed: Boolean = false,
)

data class RecapUiState(
    val isLoading: Boolean = true,
    /** Null after loading means the journey no longer exists. */
    val recap: Recap? = null,
    val selectedPlayId: String? = null,
    val share: ShareUiState? = null,
    val isDeleted: Boolean = false,
)

@HiltViewModel(assistedFactory = RecapViewModel.Factory::class)
class RecapViewModel @AssistedInject constructor(
    @Assisted private val journeyId: String,
    private val journeys: JourneyRepository,
    private val cards: ShareCardMaker,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(journeyId: String): RecapViewModel
    }

    private val selected = MutableStateFlow<String?>(null)
    private val share = MutableStateFlow<ShareUiState?>(null)
    private val deleted = MutableStateFlow(false)
    private var drawing: Job? = null

    private val recap = journeys.observeDetails(journeyId).map { it?.let(::Recap) }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<RecapUiState> =
        combine(recap, selected, share, deleted) { recap, selected, share, deleted ->
            RecapUiState(isLoading = false, recap, selected, share, deleted)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecapUiState())

    /** Choosing the chosen song again lets it go. */
    fun select(playId: String?) = selected.update { if (it == playId) null else playId }

    fun rename(title: String) {
        viewModelScope.launch { journeys.rename(journeyId, title) }
    }

    fun delete() {
        viewModelScope.launch {
            journeys.delete(journeyId)
            deleted.value = true
        }
    }

    fun removeSong(playId: String) {
        viewModelScope.launch {
            selected.value = null
            journeys.removePlay(playId)
        }
    }

    fun openShare() = draw(ShareUiState())

    fun setHideEnds(hide: Boolean) = draw(ShareUiState(hideEnds = hide, image = share.value?.image))

    fun closeShare() {
        drawing?.cancel()
        share.value = null
    }

    /** Called when the user presses Share, and never before. */
    fun shareIntent(): Intent? = share.value?.image?.let { cards.shareIntent(it) }

    private fun draw(state: ShareUiState) {
        drawing?.cancel()
        share.value = state.copy(isWorking = true)
        drawing = viewModelScope.launch {
            val details = journeys.details(journeyId)
            val image = details?.let { cards.create(it, ShareCardOptions(hideEnds = state.hideEnds)) }
            share.value = state.copy(image = image, isWorking = false, failed = image == null)
        }
    }
}
