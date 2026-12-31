package com.routune.app.presentation.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.routune.app.BuildConfig
import com.routune.app.R
import com.routune.app.domain.model.BatterySaver
import com.routune.app.domain.model.MusicMode
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.model.ThemeMode
import com.routune.app.domain.model.UserSettings
import com.routune.app.presentation.components.ConfirmSheet
import com.routune.app.presentation.components.ContentCard
import com.routune.app.presentation.components.LargeTitle
import com.routune.app.presentation.components.PrimaryButton
import com.routune.app.presentation.components.RoutuneSheet
import com.routune.app.presentation.components.RoutuneTextField
import com.routune.app.presentation.components.ScrollScreen
import com.routune.app.presentation.components.Segments
import com.routune.app.presentation.components.SettingRow
import com.routune.app.presentation.components.SheetHeading
import com.routune.app.presentation.components.SwitchRow
import com.routune.app.presentation.components.WeatherCredit
import com.routune.app.presentation.components.formatBytes
import com.routune.app.presentation.components.providerName
import com.routune.app.presentation.connections.LocationAccess
import com.routune.app.presentation.connections.PlayerStatus
import com.routune.app.presentation.connections.mapName
import com.routune.app.presentation.connections.statusText
import com.routune.app.presentation.theme.LocalPalette
import com.routune.app.presentation.theme.Space
import kotlin.math.roundToInt

@Composable
fun SettingsRoute(onOpenConnections: () -> Unit, onOpenHelp: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { target ->
        target?.let(viewModel::export)
    }
    val fileName = stringResource(R.string.export_file)
    SettingsScreen(
        state = state,
        onChange = viewModel::change,
        onOpenConnections = onOpenConnections,
        onOpenHelp = onOpenHelp,
        onExport = { export.launch(fileName) },
        onDeleteAll = viewModel::deleteEverything,
        onAddDemo = viewModel::addDemo,
        onMessageShown = viewModel::messageShown,
    )
}

private enum class SettingsSheet { NAME, EXPORT, DELETE, ABOUT }

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onChange: ((UserSettings) -> UserSettings) -> Unit,
    onOpenConnections: () -> Unit,
    onOpenHelp: () -> Unit,
    onExport: () -> Unit,
    onDeleteAll: () -> Unit,
    onAddDemo: () -> Unit,
    onMessageShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val settings = state.settings
    val connections = state.connections
    var sheet by rememberSaveable { mutableStateOf<SettingsSheet?>(null) }

    ScrollScreen(modifier, bottomRoom = Space.navigationBar, spacing = Space.xl) {
        item { LargeTitle(stringResource(R.string.tab_settings)) }
        item {
            Group(R.string.settings_you) {
                SettingRow(
                    R.drawable.ic_person, stringResource(R.string.settings_name),
                    settings.displayName.ifEmpty { stringResource(R.string.settings_name_empty) },
                ) { sheet = SettingsSheet.NAME }
                Choice(
                    stringResource(R.string.settings_theme),
                    ThemeMode.entries,
                    settings.theme,
                    label = {
                        stringResource(
                            when (it) {
                                ThemeMode.SYSTEM -> R.string.theme_system
                                ThemeMode.DARK -> R.string.theme_dark
                                ThemeMode.LIGHT -> R.string.theme_light
                            },
                        )
                    },
                ) { chosen -> onChange { it.copy(theme = chosen) } }
            }
        }
        item {
            Group(R.string.settings_tracking) {
                SliderRow(
                    stringResource(R.string.settings_interval),
                    { stringResource(R.string.seconds, it) },
                    settings.samplingIntervalS,
                    UserSettings.INTERVAL_RANGE_S,
                ) { value -> onChange { it.copy(samplingIntervalS = value) } }
                SliderRow(
                    stringResource(R.string.settings_min_move),
                    { stringResource(R.string.distance_m, it) },
                    settings.minMoveM,
                    UserSettings.MIN_MOVE_RANGE_M,
                ) { value -> onChange { it.copy(minMoveM = value) } }
                Note(stringResource(R.string.settings_tracking_note))
                Choice(
                    stringResource(R.string.settings_battery),
                    BatterySaver.entries,
                    settings.batterySaver,
                    label = {
                        stringResource(
                            when (it) {
                                BatterySaver.OFF -> R.string.battery_off
                                BatterySaver.AUTO -> R.string.battery_auto
                                BatterySaver.ON -> R.string.battery_always
                            },
                        )
                    },
                ) { chosen -> onChange { it.copy(batterySaver = chosen) } }
                Note(stringResource(R.string.settings_battery_note))
                SettingRow(
                    R.drawable.ic_my_location,
                    stringResource(R.string.settings_accuracy),
                    stringResource(
                        when (connections.location) {
                            LocationAccess.PRECISE -> R.string.accuracy_precise
                            LocationAccess.APPROXIMATE -> R.string.accuracy_approximate
                            LocationAccess.NONE -> R.string.accuracy_none
                        },
                    ),
                )
            }
        }
        item {
            Group(R.string.settings_music) {
                Choice(
                    stringResource(R.string.settings_mode),
                    MusicMode.entries,
                    settings.musicMode,
                    label = {
                        stringResource(if (it == MusicMode.AUTOMATIC) R.string.mode_automatic else R.string.mode_manual)
                    },
                ) { chosen -> onChange { it.copy(musicMode = chosen) } }
                Choice(
                    stringResource(R.string.settings_preferred),
                    listOf(null) + ProviderId.detectable,
                    settings.preferredProvider,
                    label = { if (it == null) stringResource(R.string.preferred_none) else providerName(it) },
                ) { chosen -> onChange { it.copy(preferredProvider = chosen) } }
                Note(stringResource(R.string.settings_preferred_note))
            }
        }
        item {
            Group(R.string.settings_lyrics) {
                SwitchRow(
                    stringResource(R.string.lyrics_switch), stringResource(R.string.lyrics_switch_text),
                    settings.lyricsEnabled, { isOn -> onChange { it.copy(lyricsEnabled = isOn) } },
                    Modifier.padding(horizontal = Space.edge),
                )
                Note(stringResource(R.string.lyrics_note))
            }
        }
        item {
            Group(R.string.settings_weather) {
                SwitchRow(
                    stringResource(R.string.weather_switch), stringResource(R.string.weather_switch_text),
                    settings.weatherEnabled, { isOn -> onChange { it.copy(weatherEnabled = isOn) } },
                    Modifier.padding(horizontal = Space.edge),
                )
                WeatherCredit(Modifier.padding(horizontal = Space.edge).padding(bottom = Space.m))
            }
        }
        item {
            Group(R.string.home_connections) {
                SettingRow(
                    R.drawable.ic_notifications, stringResource(R.string.access_title),
                    stringResource(if (connections.musicAccess) R.string.access_on else R.string.access_off),
                    onClick = onOpenConnections,
                )
                ProviderId.detectable.forEach { provider ->
                    SettingRow(
                        R.drawable.ic_headphones, providerName(provider),
                        statusText(connections.players[provider] ?: PlayerStatus.NEEDS_ACCESS), onClick = onOpenConnections,
                    )
                }
                SettingRow(
                    R.drawable.ic_link, stringResource(R.string.spotify_live_title), statusText(connections.spotifyLive),
                    onClick = onOpenConnections,
                )
                SettingRow(
                    R.drawable.ic_map, mapName(connections.map), stringResource(R.string.map_ready),
                    onClick = onOpenConnections,
                )
                SettingRow(R.drawable.ic_help, stringResource(R.string.help_title), onClick = onOpenHelp)
            }
        }
        item {
            Group(R.string.settings_data) {
                SettingRow(
                    R.drawable.ic_storage, stringResource(R.string.settings_storage),
                    state.storageBytes?.let { formatBytes(context, it) } ?: stringResource(R.string.measuring),
                )
                SettingRow(
                    R.drawable.ic_download, stringResource(R.string.settings_export), stringResource(R.string.settings_export_text),
                ) { sheet = SettingsSheet.EXPORT }
                SettingRow(
                    R.drawable.ic_delete, stringResource(R.string.settings_delete),
                    stringResource(R.string.settings_delete_text), titleColor = MaterialTheme.colorScheme.error,
                ) { sheet = SettingsSheet.DELETE }
            }
        }
        if (state.canAddDemo) {
            item {
                Group(R.string.settings_developer) {
                    SettingRow(
                        R.drawable.ic_bug_report, stringResource(R.string.settings_demo),
                        stringResource(R.string.settings_demo_text), onClick = onAddDemo,
                    )
                }
            }
        }
        item {
            Group(R.string.settings_about) {
                SettingRow(
                    R.drawable.ic_info, stringResource(R.string.about_title),
                    stringResource(R.string.version, BuildConfig.VERSION_NAME),
                ) { sheet = SettingsSheet.ABOUT }
            }
        }
    }

    val close = { sheet = null }
    when (sheet) {
        SettingsSheet.NAME -> NameSheet(settings.displayName, { name -> close(); onChange { it.copy(displayName = name.trim()) } }, close)
        SettingsSheet.EXPORT -> ConfirmSheet(
            stringResource(R.string.settings_export), stringResource(R.string.export_warning),
            stringResource(R.string.export_choose), { close(); onExport() }, close,
        )
        SettingsSheet.DELETE -> ConfirmSheet(
            stringResource(R.string.delete_all_title), stringResource(R.string.delete_all_text),
            stringResource(R.string.delete_all_confirm), { close(); onDeleteAll() }, close, isDestructive = true,
        )
        SettingsSheet.ABOUT -> RoutuneSheet(close) {
            SheetHeading(stringResource(R.string.app_name), stringResource(R.string.tagline))
            Text(stringResource(R.string.about_text), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.about_licences),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        null -> Unit
    }
    state.message?.let { message ->
        RoutuneSheet(onMessageShown) {
            SheetHeading(
                stringResource(
                    when (message) {
                        SettingsMessage.EXPORTED -> R.string.message_exported
                        SettingsMessage.EXPORT_FAILED -> R.string.message_export_failed
                        SettingsMessage.NOTHING_TO_EXPORT -> R.string.message_nothing_to_export
                        SettingsMessage.DELETED -> R.string.message_deleted
                        SettingsMessage.END_JOURNEY_FIRST -> R.string.message_end_first
                        SettingsMessage.DEMO_ADDED -> R.string.message_demo_added
                    },
                ),
            )
            PrimaryButton(stringResource(R.string.action_ok), onMessageShown, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun NameSheet(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    RoutuneSheet(onDismiss) {
        SheetHeading(stringResource(R.string.settings_name), stringResource(R.string.settings_name_text))
        RoutuneTextField(name, { name = it }, stringResource(R.string.settings_name), onDone = { onSave(name) })
        PrimaryButton(stringResource(R.string.action_save), { onSave(name) }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun Group(@StringRes title: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Text(
            stringResource(title),
            Modifier.padding(start = Space.xs),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ContentCard(padding = PaddingValues(vertical = Space.xs), content = content)
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        Modifier.padding(horizontal = Space.edge).padding(bottom = Space.m),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** A segmented choice, for settings with a handful of short answers. */
@Composable
private fun <T> Choice(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(
        Modifier.padding(horizontal = Space.edge, vertical = Space.m),
        verticalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Segments(options, selected, label, onSelect)
    }
}

@Composable
private fun SliderRow(
    title: String,
    format: @Composable (Int) -> String,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
) {
    // Follows the finger here, and is saved once it lets go.
    var shown by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column(Modifier.padding(horizontal = Space.edge, vertical = Space.s)) {
        Row {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(
                format(shown.roundToInt()),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = shown,
            onValueChange = { shown = it },
            modifier = Modifier.semantics { contentDescription = title },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            onValueChangeFinished = { onChange(shown.roundToInt()) },
        )
    }
}
