package com.routune.app.presentation.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.routune.app.domain.model.JourneyStatus
import com.routune.app.domain.model.ThemeMode
import com.routune.app.domain.repository.JourneyRepository
import com.routune.app.domain.repository.SettingsRepository
import com.routune.app.domain.usecase.JourneyLifecycle
import com.routune.app.music.spotify.SpotifyLive
import com.routune.app.presentation.connections.ConnectionsMonitor
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class StartPlace { ONBOARDING, HOME, ACTIVE_JOURNEY }

@HiltViewModel
class AppViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val journeys: JourneyRepository,
    private val lifecycle: JourneyLifecycle,
    private val connections: ConnectionsMonitor,
    private val spotify: SpotifyLive,
) : ViewModel() {
    private val startPlace = MutableStateFlow<StartPlace?>(null)

    /** Null until known. The splash screen stays up meanwhile. */
    val start: StateFlow<StartPlace?> = startPlace.asStateFlow()

    val theme: StateFlow<ThemeMode> = settings.settings.map { it.theme }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.DARK)

    init {
        viewModelScope.launch {
            lifecycle.checkForInterruption()
            val open = journeys.observeOpenJourney().first()
            startPlace.value = when {
                !settings.settings.first().onboardingDone -> StartPlace.ONBOARDING
                open?.status == JourneyStatus.RECORDING || open?.status == JourneyStatus.PAUSED -> StartPlace.ACTIVE_JOURNEY
                else -> StartPlace.HOME
            }
        }
    }

    fun appOpened() {
        connections.refresh()
        spotify.connect(askUser = false)
        viewModelScope.launch { lifecycle.checkForInterruption() }
    }

    fun appClosed() = spotify.disconnect(forget = false)
}
