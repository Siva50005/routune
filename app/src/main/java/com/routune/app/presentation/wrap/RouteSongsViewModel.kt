package com.routune.app.presentation.wrap

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.routune.app.domain.usecase.RouteHistory
import com.routune.app.domain.usecase.SongsOfRoute
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class RouteSongsUiState(val isLoading: Boolean = true, val history: RouteHistory? = null)

@HiltViewModel(assistedFactory = RouteSongsViewModel.Factory::class)
class RouteSongsViewModel @AssistedInject constructor(
    @Assisted journeyId: String,
    songs: SongsOfRoute,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(journeyId: String): RouteSongsViewModel
    }

    val uiState: StateFlow<RouteSongsUiState> = songs.observe(journeyId)
        .map { RouteSongsUiState(isLoading = false, it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RouteSongsUiState())
}
