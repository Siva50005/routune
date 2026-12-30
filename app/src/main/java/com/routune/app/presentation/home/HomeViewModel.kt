package com.routune.app.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.routune.app.domain.TimeSource
import com.routune.app.domain.model.Journey
import com.routune.app.domain.model.JourneySummary
import com.routune.app.domain.model.Totals
import com.routune.app.domain.model.TravelType
import com.routune.app.domain.model.UserSettings
import com.routune.app.domain.repository.JourneyRepository
import com.routune.app.domain.repository.SettingsRepository
import com.routune.app.domain.usecase.JourneyLifecycle
import com.routune.app.domain.usecase.StartResult
import com.routune.app.presentation.connections.Connections
import com.routune.app.presentation.connections.ConnectionsMonitor
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val isLoading: Boolean = true,
    val nowMs: Long = 0,
    val zoneId: String = "UTC",
    val settings: UserSettings = UserSettings(),
    val totals: Totals = Totals(0, 0.0, 0),
    val recent: JourneySummary? = null,
    val open: Journey? = null,
    val connections: Connections = Connections(),
    val action: HomeAction = HomeAction(),
)

/** What the last tap led to. The screen acts on it and then clears it. */
data class HomeAction(val isBusy: Boolean = false, val openJourney: Boolean = false, val wasRefused: Boolean = false)

@HiltViewModel
class HomeViewModel @Inject constructor(
    journeys: JourneyRepository,
    private val settings: SettingsRepository,
    private val lifecycle: JourneyLifecycle,
    private val connections: ConnectionsMonitor,
    private val time: TimeSource,
) : ViewModel() {
    private val action = MutableStateFlow(HomeAction())

    private data class Data(val totals: Totals, val recent: JourneySummary?, val open: Journey?)

    private val data = combine(
        journeys.observeTotals(), journeys.observeSummaries(), journeys.observeOpenJourney(),
    ) { totals, summaries, open -> Data(totals, summaries.firstOrNull(), open) }

    val uiState: StateFlow<HomeUiState> =
        combine(data, settings.settings, connections.connections, action) { data, chosen, connected, act ->
            HomeUiState(
                isLoading = false,
                nowMs = time.wallMs(),
                zoneId = time.zoneId(),
                settings = chosen,
                totals = data.totals,
                recent = data.recent,
                open = data.open,
                connections = connected,
                action = act,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun refresh() = connections.refresh()

    fun start() = act {
        when (lifecycle.start(settings.settings.first().travelType)) {
            is StartResult.Started, is StartResult.AlreadyOpen -> HomeAction(openJourney = true)
            StartResult.Refused -> HomeAction(wasRefused = true)
        }
    }

    fun resume() = act { if (lifecycle.resume()) HomeAction(openJourney = true) else HomeAction(wasRefused = true) }

    /** Kept for the next journey too, since most people travel the same way most days. */
    fun setTravelType(type: TravelType?) = remember { it.copy(travelType = type) }

    fun actionHandled() = action.update { HomeAction() }

    fun locationAsked() = remember { it.copy(locationAsked = true) }

    fun notificationsAsked() = remember { it.copy(notificationsAsked = true) }

    private fun remember(change: (UserSettings) -> UserSettings) {
        viewModelScope.launch { settings.update(change) }
    }

    private fun act(block: suspend () -> HomeAction) {
        if (action.value.isBusy) return
        action.value = HomeAction(isBusy = true)
        viewModelScope.launch { action.value = block() }
    }
}
