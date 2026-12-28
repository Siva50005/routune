package com.routune.app.presentation.connections

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.routune.app.domain.repository.SettingsRepository
import com.routune.app.music.MusicAccess
import com.routune.app.music.spotify.SpotifyLive
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ConnectionsUiState(
    val connections: Connections = Connections(),
    val locationAsked: Boolean = false,
    val notificationsAsked: Boolean = false,
    val displayName: String = "",
)

/** Used by onboarding, the connections screen and troubleshooting. */
@HiltViewModel
class ConnectionsViewModel @Inject constructor(
    private val monitor: ConnectionsMonitor,
    private val settings: SettingsRepository,
    private val access: MusicAccess,
    private val spotify: SpotifyLive,
) : ViewModel() {
    val uiState: StateFlow<ConnectionsUiState> =
        combine(monitor.connections, settings.settings) { connections, chosen ->
            ConnectionsUiState(connections, chosen.locationAsked, chosen.notificationsAsked, chosen.displayName)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ConnectionsUiState())

    fun refresh() = monitor.refresh()

    fun musicAccessIntent(): Intent = access.settingsIntent()

    fun connectSpotify() = spotify.connect(askUser = true)

    fun disconnectSpotify() = spotify.disconnect(forget = true)

    fun locationAsked() {
        viewModelScope.launch { settings.update { it.copy(locationAsked = true) } }
        monitor.refresh()
    }

    fun notificationsAsked() {
        viewModelScope.launch { settings.update { it.copy(notificationsAsked = true) } }
        monitor.refresh()
    }

    fun finishOnboarding(name: String) {
        viewModelScope.launch { settings.update { it.copy(onboardingDone = true, displayName = name.trim()) } }
    }
}
