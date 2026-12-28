package com.routune.app.presentation.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.routune.app.domain.model.JourneySummary
import com.routune.app.domain.repository.JourneyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class JourneysUiState(
    val isLoading: Boolean = true,
    val journeys: List<JourneySummary> = emptyList(),
    val newestFirst: Boolean = true,
)

@HiltViewModel
class JourneysViewModel @Inject constructor(private val repository: JourneyRepository) : ViewModel() {
    private val newestFirst = MutableStateFlow(true)

    val uiState: StateFlow<JourneysUiState> =
        combine(repository.observeSummaries(), newestFirst) { journeys, newest ->
            JourneysUiState(isLoading = false, if (newest) journeys else journeys.reversed(), newest)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), JourneysUiState())

    fun toggleOrder() = newestFirst.update { !it }

    fun rename(id: String, title: String) {
        viewModelScope.launch { repository.rename(id, title) }
    }

    fun delete(id: String) {
        viewModelScope.launch { repository.delete(id) }
    }
}
