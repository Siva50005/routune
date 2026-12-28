package com.routune.reference.engineering

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.components.SingletonComponent
import java.io.IOException
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class JourneySummary(val id: String, val title: String)

/** Expected failures are values. Exceptions are for bugs. */
sealed interface DeleteResult {
    data object Deleted : DeleteResult
    data object StorageFailed : DeleteResult
}

interface JourneyRepository {
    fun observeSummaries(): Flow<List<JourneySummary>>
    suspend fun delete(id: String): DeleteResult
}

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

@Singleton
class DefaultJourneyRepository @Inject constructor(
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : JourneyRepository {
    override fun observeSummaries(): Flow<List<JourneySummary>> = flowOf(emptyList())

    override suspend fun delete(id: String): DeleteResult = withContext(io) {
        try {
            DeleteResult.Deleted
        } catch (e: IOException) {
            // Catch the narrow type: a broad catch would also swallow CancellationException.
            DeleteResult.StorageFailed
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ReferenceModule {
    @Binds
    abstract fun repository(impl: DefaultJourneyRepository): JourneyRepository

    companion object {
        @Provides
        @IoDispatcher
        fun io(): CoroutineDispatcher = Dispatchers.IO
    }
}

sealed interface JourneysUiState {
    data object Loading : JourneysUiState
    data class Ready(val journeys: List<JourneySummary>, val message: String? = null) : JourneysUiState
    data object Failed : JourneysUiState
}

@HiltViewModel
class JourneysViewModel @Inject constructor(private val repository: JourneyRepository) : ViewModel() {
    private val message = MutableStateFlow<String?>(null)

    val uiState: StateFlow<JourneysUiState> =
        combine(repository.observeSummaries(), message) { journeys, text ->
            JourneysUiState.Ready(journeys, text) as JourneysUiState
        }
            .catch { emit(JourneysUiState.Failed) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), JourneysUiState.Loading)

    fun delete(id: String) {
        viewModelScope.launch {
            // The outcome is state the screen renders and clears, not a one-off event it can miss.
            if (repository.delete(id) == DeleteResult.StorageFailed) message.update { "Couldn't delete the journey" }
        }
    }

    fun messageShown() = message.update { null }
}

/** Stateful wrapper: the only composable that knows the ViewModel. */
@Composable
fun JourneysRoute(viewModel: JourneysViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    JourneysScreen(state, onDelete = viewModel::delete, modifier = modifier)
}

/** Stateless: previews and UI tests call this one. */
@Composable
fun JourneysScreen(state: JourneysUiState, onDelete: (String) -> Unit, modifier: Modifier = Modifier) {
    when (state) {
        JourneysUiState.Loading -> Text("Loading", modifier)
        JourneysUiState.Failed -> Text("Something went wrong", modifier)
        is JourneysUiState.Ready -> Text("${state.journeys.size} journeys", modifier)
    }
}
