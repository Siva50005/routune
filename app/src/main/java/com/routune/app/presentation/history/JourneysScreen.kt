package com.routune.app.presentation.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.routune.app.R
import com.routune.app.domain.model.JourneySummary
import com.routune.app.maps.RoutePreview
import com.routune.app.presentation.components.ConfirmSheet
import com.routune.app.presentation.components.ContentCard
import com.routune.app.presentation.components.DemoBadge
import com.routune.app.presentation.components.EmptyState
import com.routune.app.presentation.components.LargeTitle
import com.routune.app.presentation.components.RenameSheet
import com.routune.app.presentation.components.RoundIconButton
import com.routune.app.presentation.components.RoutuneSheet
import com.routune.app.presentation.components.ScrollScreen
import com.routune.app.presentation.components.SecondaryButton
import com.routune.app.presentation.components.SheetHeading
import com.routune.app.presentation.components.defaultTitle
import com.routune.app.presentation.components.entrance
import com.routune.app.presentation.components.formatDate
import com.routune.app.presentation.components.formatDistance
import com.routune.app.presentation.components.formatDuration
import com.routune.app.presentation.components.formatTime
import com.routune.app.presentation.components.icon
import com.routune.app.presentation.components.label
import com.routune.app.presentation.theme.Space

@Composable
fun JourneysRoute(onOpen: (String) -> Unit, viewModel: JourneysViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    JourneysScreen(state, onOpen, viewModel::toggleOrder, viewModel::rename, viewModel::delete)
}

@Composable
fun JourneysScreen(
    state: JourneysUiState,
    onOpen: (String) -> Unit,
    onToggleOrder: () -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuFor by rememberSaveable { mutableStateOf<String?>(null) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    fun journey(id: String?) = state.journeys.firstOrNull { it.journey.id == id }

    ScrollScreen(modifier, bottomRoom = Space.navigationBar, spacing = Space.m) {
        item(key = "title", contentType = "title") {
            Row(Modifier.fillMaxWidth().padding(bottom = Space.s), verticalAlignment = Alignment.CenterVertically) {
                LargeTitle(stringResource(R.string.tab_journeys), Modifier.weight(1f))
                if (state.journeys.size > 1) {
                    RoundIconButton(
                        R.drawable.ic_sort,
                        stringResource(if (state.newestFirst) R.string.sort_oldest else R.string.sort_newest),
                        onToggleOrder,
                        background = MaterialTheme.colorScheme.surfaceContainerHigh,
                    )
                }
            }
        }
        if (!state.isLoading && state.journeys.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    R.drawable.ic_route, stringResource(R.string.journeys_none), stringResource(R.string.journeys_none_text),
                )
            }
        }
        itemsIndexed(state.journeys, key = { _, it -> it.journey.id }, contentType = { _, _ -> "journey" }) { i, summary ->
            JourneyCard(
                summary,
                onClick = { onOpen(summary.journey.id) },
                onMore = { menuFor = summary.journey.id },
                modifier = Modifier.animateItem().entrance(i),
            )
        }
    }

    journey(menuFor)?.let { summary ->
        RoutuneSheet({ menuFor = null }) {
            SheetHeading(title(summary))
            SecondaryButton(
                stringResource(R.string.action_open_share),
                { menuFor = null; onOpen(summary.journey.id) }, Modifier.fillMaxWidth(), R.drawable.ic_open_in_new,
            )
            SecondaryButton(
                stringResource(R.string.action_rename),
                { renaming = menuFor; menuFor = null }, Modifier.fillMaxWidth(), R.drawable.ic_edit,
            )
            SecondaryButton(
                stringResource(R.string.action_delete),
                { deleting = menuFor; menuFor = null }, Modifier.fillMaxWidth(), R.drawable.ic_delete,
                isDestructive = true,
            )
        }
    }
    journey(renaming)?.let { summary ->
        RenameSheet(
            current = summary.journey.title.orEmpty(),
            onSave = { onRename(summary.journey.id, it); renaming = null },
            onDismiss = { renaming = null },
        )
    }
    journey(deleting)?.let { summary ->
        ConfirmSheet(
            title = stringResource(R.string.delete_title),
            text = stringResource(R.string.delete_text),
            confirm = stringResource(R.string.action_delete),
            onConfirm = { onDelete(summary.journey.id); deleting = null },
            onDismiss = { deleting = null },
            isDestructive = true,
        )
    }
}

@Composable
private fun title(summary: JourneySummary): String = summary.journey.title
    ?: defaultTitle(LocalContext.current, summary.journey.startedAtMs, summary.journey.zoneId)

@Composable
private fun JourneyCard(summary: JourneySummary, onClick: () -> Unit, onMore: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val journey = summary.journey
    ContentCard(modifier, onClick, PaddingValues(Space.m)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l)) {
            RoutePreview(summary.preview, Modifier.size(72.dp).clip(MaterialTheme.shapes.medium))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    title(summary),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    journey.travelType?.let {
                        Icon(
                            painterResource(it.icon), stringResource(it.label), Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        stringResource(
                            R.string.pair,
                            formatDate(journey.startedAtMs, journey.zoneId),
                            formatTime(journey.startedAtMs, journey.zoneId),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    stringResource(
                        R.string.triple,
                        formatDistance(context, journey.distanceM),
                        formatDuration(context, journey.activeDurationMs(journey.endedAtMs ?: 0)),
                        pluralStringResource(R.plurals.songs, summary.songCount, summary.songCount),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (journey.isDemo) DemoBadge(Modifier.padding(top = Space.xs))
            }
            RoundIconButton(
                R.drawable.ic_more,
                stringResource(R.string.more_actions, title(summary)),
                onMore,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
