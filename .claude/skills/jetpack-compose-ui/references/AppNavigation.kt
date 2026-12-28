package com.routune.reference.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import kotlinx.serialization.Serializable

@Serializable
data object JourneysKey : NavKey

/** Pass ids, never whole objects: the back stack is saved across process death. */
@Serializable
data class JourneyKey(val journeyId: String) : NavKey

@Composable
fun AppNavigation(modifier: Modifier = Modifier) {
    val backStack = rememberNavBackStack(JourneysKey)
    NavDisplay(
        backStack = backStack,
        modifier = modifier,
        onBack = { backStack.removeLastOrNull() },
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            // Gives each entry its own ViewModels, cleared when the entry is popped.
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<JourneysKey> {
                JourneyList(onOpen = dropUnlessResumed { backStack.add(JourneyKey("demo")) })
            }
            entry<JourneyKey> { key -> Text("Journey ${key.journeyId}") }
        },
    )
}

@Composable
private fun JourneyList(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Scaffold(modifier = modifier) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            Text(
                "Your journeys",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
            Button(onClick = onOpen) { Text("Open") }
        }
    }
}

/** Reads the animated value in the draw phase, so the animation never recomposes the content. */
@Composable
fun Pulse(active: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val scale = animateFloatAsState(
        targetValue = if (active) 1.06f else 1f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "pulse",
    )
    Column(
        modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .semantics { contentDescription = if (active) "Recording" else "Not recording" },
    ) { content() }
}
