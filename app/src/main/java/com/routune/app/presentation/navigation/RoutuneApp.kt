package com.routune.app.presentation.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.routune.app.R
import com.routune.app.presentation.activetrip.ActiveJourneyRoute
import com.routune.app.presentation.components.Backdrop
import com.routune.app.presentation.connections.ConnectionsRoute
import com.routune.app.presentation.connections.TroubleshootingRoute
import com.routune.app.presentation.history.JourneysRoute
import com.routune.app.presentation.home.HomeRoute
import com.routune.app.presentation.onboarding.OnboardingRoute
import com.routune.app.presentation.settings.SettingsRoute
import com.routune.app.presentation.theme.GlassSurface
import com.routune.app.presentation.theme.Space
import com.routune.app.presentation.wrap.RecapRoute
import com.routune.app.presentation.wrap.RouteSongsRoute
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.serialization.Serializable

@Serializable data object OnboardingKey : NavKey
@Serializable data object HomeKey : NavKey
@Serializable data object JourneysKey : NavKey
@Serializable data object SettingsKey : NavKey
@Serializable data object ActiveJourneyKey : NavKey
@Serializable data object ConnectionsKey : NavKey
@Serializable data object TroubleshootingKey : NavKey

/** Straight after a journey, or when it is relived: the animated recap. */
@Serializable data class WrapKey(val journeyId: String) : NavKey

/** From the history: the finished route, with everything else about the journey. */
@Serializable data class JourneyDetailKey(val journeyId: String) : NavKey

/** The songs heard on every journey along the same way as this one. */
@Serializable data class RouteSongsKey(val journeyId: String) : NavKey

private enum class Tab(val key: NavKey, @param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    HOME(HomeKey, R.string.tab_home, R.drawable.ic_home),
    JOURNEYS(JourneysKey, R.string.tab_journeys, R.drawable.ic_route),
    SETTINGS(SettingsKey, R.string.tab_settings, R.drawable.ic_settings),
}

@Composable
fun RoutuneApp(start: StartPlace) {
    val first = when (start) {
        StartPlace.ONBOARDING -> arrayOf<NavKey>(OnboardingKey)
        StartPlace.HOME -> arrayOf<NavKey>(HomeKey)
        StartPlace.ACTIVE_JOURNEY -> arrayOf(HomeKey, ActiveJourneyKey)
    }
    val backStack = rememberNavBackStack(*first)
    val haze = rememberHazeState()

    fun open(key: NavKey) {
        // A second tap that lands before the first has moved the screen must not open it twice.
        if (backStack.lastOrNull() != key) backStack.add(key)
    }

    fun back() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    fun selectTab(tab: Tab) {
        backStack.clear()
        backStack.add(HomeKey)
        if (tab.key != HomeKey) backStack.add(tab.key)
    }

    val current = Tab.entries.firstOrNull { it.key == backStack.lastOrNull() }
    Backdrop {
        NavDisplay(
            backStack = backStack,
            modifier = Modifier.fillMaxSize().hazeSource(haze),
            onBack = ::back,
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                // Gives each screen its own ViewModels, cleared when it leaves the back stack.
                rememberViewModelStoreNavEntryDecorator(),
            ),
            transitionSpec = {
                (fadeIn(tween(320)) + scaleIn(tween(320), initialScale = 0.965f)) togetherWith fadeOut(tween(180))
            },
            popTransitionSpec = {
                (fadeIn(tween(280)) + scaleIn(tween(280), initialScale = 1.03f)) togetherWith fadeOut(tween(180))
            },
            entryProvider = entryProvider {
                entry<OnboardingKey> {
                    OnboardingRoute(onDone = {
                        backStack.add(0, HomeKey)
                        backStack.removeAll { it is OnboardingKey }
                    })
                }
                entry<HomeKey> {
                    HomeRoute(
                        onOpenActive = { open(ActiveJourneyKey) },
                        onOpenJourney = { open(JourneyDetailKey(it)) },
                        onOpenConnections = { open(ConnectionsKey) },
                    )
                }
                entry<JourneysKey> { JourneysRoute(onOpen = { open(JourneyDetailKey(it)) }) }
                entry<SettingsKey> {
                    SettingsRoute(
                        onOpenConnections = { open(ConnectionsKey) },
                        onOpenHelp = { open(TroubleshootingKey) },
                    )
                }
                entry<ActiveJourneyKey> {
                    ActiveJourneyRoute(
                        onBack = ::back,
                        onEnded = { id ->
                            backStack.remove(ActiveJourneyKey)
                            open(WrapKey(id))
                        },
                        onOpenConnections = { open(ConnectionsKey) },
                    )
                }
                entry<WrapKey> { key ->
                    RecapRoute(
                        viewModel = hiltViewModel<_, com.routune.app.presentation.wrap.RecapViewModel.Factory>(
                            creationCallback = { it.create(key.journeyId) },
                        ),
                        playsOnOpen = true,
                        onClose = ::back,
                        onOpenRouteSongs = { open(RouteSongsKey(key.journeyId)) },
                    )
                }
                entry<JourneyDetailKey> { key ->
                    RecapRoute(
                        viewModel = hiltViewModel<_, com.routune.app.presentation.wrap.RecapViewModel.Factory>(
                            creationCallback = { it.create(key.journeyId) },
                        ),
                        playsOnOpen = false,
                        onClose = ::back,
                        onOpenRouteSongs = { open(RouteSongsKey(key.journeyId)) },
                    )
                }
                entry<RouteSongsKey> { key ->
                    RouteSongsRoute(
                        viewModel = hiltViewModel<_, com.routune.app.presentation.wrap.RouteSongsViewModel.Factory>(
                            creationCallback = { it.create(key.journeyId) },
                        ),
                        onBack = ::back,
                        onOpen = { open(JourneyDetailKey(it)) },
                    )
                }
                entry<ConnectionsKey> { ConnectionsRoute(onBack = ::back, onOpenHelp = { open(TroubleshootingKey) }) }
                entry<TroubleshootingKey> { TroubleshootingRoute(onBack = ::back) }
            },
        )
        AnimatedVisibility(
            visible = current != null,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            TabBar(current ?: Tab.HOME, haze, ::selectTab)
        }
    }
}

@Composable
private fun TabBar(current: Tab, haze: HazeState, onSelect: (Tab) -> Unit) {
    Box(Modifier.navigationBarsPadding().padding(horizontal = Space.xl, vertical = Space.m)) {
        GlassSurface(haze, Modifier.widthIn(max = 420.dp).fillMaxWidth(), CircleShape) {
            Row(
                Modifier.fillMaxWidth().padding(6.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                Tab.entries.forEach { tab -> TabItem(tab, tab == current, Modifier.weight(1f)) { onSelect(tab) } }
            }
        }
    }
}

@Composable
private fun TabItem(tab: Tab, isSelected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(
        if (isSelected) colors.primary.copy(alpha = 0.18f) else colors.primary.copy(alpha = 0f),
        label = "tab",
    )
    val content = if (isSelected) colors.primary else colors.onSurfaceVariant
    Column(
        modifier
            .clip(CircleShape)
            .background(background)
            .selectable(isSelected, role = Role.Tab, onClick = onClick)
            .padding(vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(tab.icon), contentDescription = null, Modifier.size(23.dp), tint = content)
        Text(stringResource(tab.label), color = content, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}
