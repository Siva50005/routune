package com.routune.app.presentation.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.routune.app.data.export.JourneyExporter
import com.routune.app.data.export.StorageUsage
import com.routune.app.di.ApplicationScope
import com.routune.app.domain.model.UserSettings
import com.routune.app.domain.repository.JourneyRepository
import com.routune.app.domain.repository.SettingsRepository
import com.routune.app.music.spotify.SpotifyLive
import com.routune.app.presentation.connections.Connections
import com.routune.app.presentation.connections.ConnectionsMonitor
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class SettingsMessage { EXPORTED, EXPORT_FAILED, NOTHING_TO_EXPORT, DELETED, END_JOURNEY_FIRST, DEMO_ADDED }

data class SettingsUiState(
    val settings: UserSettings = UserSettings(),
    val connections: Connections = Connections(),
    val storageBytes: Long? = null,
    val isBusy: Boolean = false,
    val message: SettingsMessage? = null,
    val canAddDemo: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val journeys: JourneyRepository,
    private val connections: ConnectionsMonitor,
    private val exporter: JourneyExporter,
    private val storage: StorageUsage,
    private val demo: DemoJourneys,
    private val spotify: SpotifyLive,
    @param:ApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {
    private data class Work(val storageBytes: Long? = null, val isBusy: Boolean = false, val message: SettingsMessage? = null)

    private val work = MutableStateFlow(Work())

    val uiState: StateFlow<SettingsUiState> =
        combine(settings.settings, connections.connections, work) { chosen, connected, now ->
            SettingsUiState(chosen, connected, now.storageBytes, now.isBusy, now.message, demo.isAvailable)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState(canAddDemo = demo.isAvailable))

    fun refresh() {
        connections.refresh()
        viewModelScope.launch { measure() }
    }

    fun change(update: (UserSettings) -> UserSettings) {
        viewModelScope.launch { settings.update(update) }
    }

    fun export(target: Uri) = work {
        when (exporter.export(target)) {
            JourneyExporter.Result.Done -> SettingsMessage.EXPORTED
            JourneyExporter.Result.Empty -> SettingsMessage.NOTHING_TO_EXPORT
            JourneyExporter.Result.Failed -> SettingsMessage.EXPORT_FAILED
        }
    }

    fun deleteEverything() = work {
        // Deleting underneath a running recording would leave it writing to a journey that is gone.
        if (journeys.observeOpenJourney().first() != null) return@work SettingsMessage.END_JOURNEY_FIRST
        journeys.deleteAll()
        spotify.disconnect(forget = false)
        settings.update { UserSettings(onboardingDone = true, theme = it.theme) }
        storage.clearShared()
        storage.clearMapTiles()
        SettingsMessage.DELETED
    }

    fun addDemo() = work {
        demo.add()
        SettingsMessage.DEMO_ADDED
    }

    fun messageShown() {
        work.value = work.value.copy(message = null)
    }

    private fun work(block: suspend () -> SettingsMessage) {
        if (work.value.isBusy) return
        work.value = work.value.copy(isBusy = true)
        applicationScope.launch {
            val message = block()
            work.value = work.value.copy(isBusy = false, message = message)
            measure()
        }
    }

    private suspend fun measure() {
        val bytes = storage.bytes()
        work.value = work.value.copy(storageBytes = bytes)
    }
}

/** Sample journeys for looking at the recap without travelling. Only debug builds have any. */
interface DemoJourneys {
    val isAvailable: Boolean
    suspend fun add()
}
