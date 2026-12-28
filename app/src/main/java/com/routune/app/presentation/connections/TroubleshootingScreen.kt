package com.routune.app.presentation.connections

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.routune.app.R
import com.routune.app.maps.MapStatus
import com.routune.app.presentation.components.BackHeader
import com.routune.app.presentation.components.ContentCard
import com.routune.app.presentation.components.ScrollScreen
import com.routune.app.presentation.components.SecondaryButton
import com.routune.app.presentation.components.SectionTitle
import com.routune.app.presentation.theme.LocalPalette
import com.routune.app.presentation.theme.Space

private val Questions = listOf(
    R.string.help_no_songs to R.string.help_no_songs_text,
    R.string.help_greyed to R.string.help_greyed_text,
    R.string.help_youtube to R.string.help_youtube_text,
    R.string.help_spotify to R.string.help_spotify_text,
    R.string.help_stopped to R.string.help_stopped_text,
    R.string.help_route to R.string.help_route_text,
    R.string.help_map to R.string.help_map_text,
)

@Composable
fun TroubleshootingRoute(onBack: () -> Unit, viewModel: ConnectionsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    TroubleshootingScreen(
        connections = state.connections,
        onBack = onBack,
        onMusicAccess = { context.startActivity(viewModel.musicAccessIntent()) },
        onAppSettings = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        },
    )
}

@Composable
fun TroubleshootingScreen(
    connections: Connections,
    onBack: () -> Unit,
    onMusicAccess: () -> Unit,
    onAppSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by rememberSaveable { mutableIntStateOf(-1) }
    ScrollScreen(modifier) {
        item { BackHeader(stringResource(R.string.help_title), onBack) }
        item {
            ContentCard(padding = PaddingValues(vertical = Space.s)) {
                Check(stringResource(R.string.check_location), connections.location == LocationAccess.PRECISE)
                Check(stringResource(R.string.check_location_on), connections.isLocationOn)
                Check(stringResource(R.string.check_notifications), connections.notifications)
                Check(stringResource(R.string.check_music), connections.musicAccess)
                Check(
                    stringResource(R.string.check_player),
                    connections.players.values.any { it != PlayerStatus.NOT_INSTALLED },
                )
                Check(stringResource(R.string.check_map), connections.map == MapStatus.READY)
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                SecondaryButton(stringResource(R.string.access_manage), onMusicAccess, Modifier.fillMaxWidth())
                SecondaryButton(stringResource(R.string.help_app_settings), onAppSettings, Modifier.fillMaxWidth())
            }
        }
        item { SectionTitle(stringResource(R.string.help_questions)) }
        Questions.forEachIndexed { i, (question, answer) ->
            item(key = question) {
                val isOpen = open == i
                val description = stringResource(if (isOpen) R.string.expanded else R.string.collapsed)
                ContentCard(
                    Modifier.semantics { stateDescription = description },
                    onClick = { open = if (isOpen) -1 else i },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(question), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Icon(
                            painterResource(R.drawable.ic_chevron_right), null,
                            Modifier.size(20.dp).graphicsLayer { rotationZ = if (isOpen) 90f else 0f },
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    AnimatedVisibility(isOpen) {
                        Text(
                            stringResource(answer),
                            Modifier.padding(top = Space.m),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Check(text: String, isDone: Boolean) {
    val palette = LocalPalette.current
    val state = stringResource(if (isDone) R.string.check_ok else R.string.check_missing)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.edge, vertical = 11.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Space.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(if (isDone) R.drawable.ic_check_circle else R.drawable.ic_error), null, Modifier.size(20.dp),
            tint = if (isDone) palette.success else palette.warm,
        )
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(state, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
