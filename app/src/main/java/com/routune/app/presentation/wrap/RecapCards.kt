package com.routune.app.presentation.wrap

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.routune.app.R
import com.routune.app.domain.model.RouteColour
import com.routune.app.domain.model.WeatherSample
import com.routune.app.domain.usecase.RouteShade
import com.routune.app.presentation.components.ContentCard
import com.routune.app.presentation.components.IconDisc
import com.routune.app.presentation.components.SecondaryButton
import com.routune.app.presentation.components.SectionTitle
import com.routune.app.presentation.components.Segments
import com.routune.app.presentation.components.WeatherCredit
import com.routune.app.presentation.components.formatSpeed
import com.routune.app.presentation.components.formatTime
import com.routune.app.presentation.components.formatWeather
import com.routune.app.presentation.components.label
import com.routune.app.presentation.components.weatherIcon
import com.routune.app.presentation.theme.LocalPalette
import com.routune.app.presentation.theme.Space
import com.routune.app.presentation.theme.tabular
import kotlin.math.roundToInt

/** Chooses what the colours of the route mean, and says what they mean now. */
@Composable
internal fun RouteColourCard(recap: Recap, onColour: (RouteColour) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.m)) {
        Text(stringResource(R.string.colour_title), style = MaterialTheme.typography.titleSmall)
        Segments(
            RouteColour.entries, recap.colour,
            label = {
                stringResource(
                    when (it) {
                        RouteColour.PLAIN -> R.string.colour_plain
                        RouteColour.SPEED -> R.string.colour_speed
                        RouteColour.SONG -> R.string.colour_song
                        RouteColour.ARTIST -> R.string.colour_artist
                    },
                )
            },
            onColour,
        )
        when (recap.colour) {
            RouteColour.PLAIN -> Unit
            RouteColour.SPEED -> SpeedLegend(recap)
            RouteColour.SONG, RouteColour.ARTIST ->
                if (recap.route.shadeByPlay.isEmpty()) Quiet(stringResource(R.string.colour_no_songs)) else SongLegend(recap)
        }
    }
}

@Composable
private fun SpeedLegend(recap: Recap) {
    val context = LocalContext.current
    val top = recap.route.topSpeedMps ?: return
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Space.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Quiet(stringResource(R.string.colour_slow))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            LocalPalette.current.speeds.forEach { Box(Modifier.weight(1f).height(8.dp).background(it, CircleShape)) }
        }
        // The last colour begins at four fifths of the scale.
        val fast = top * (RouteShade.SPEED_STEPS - 1) / RouteShade.SPEED_STEPS
        Quiet(stringResource(R.string.colour_fast, formatSpeed(context, fast)))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SongLegend(recap: Recap) {
    val palette = LocalPalette.current
    val route = recap.route
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Space.l),
        verticalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        if (recap.colour == RouteColour.SONG) {
            Quiet(stringResource(R.string.colour_song_note))
        }
        route.artists.forEach { (name, shade) -> Key(palette.color(shade), name) }
        if (route.hasOthers) Key(palette.other, stringResource(R.string.colour_other))
        if (route.hasSilence) Key(palette.silent, stringResource(R.string.colour_silent))
    }
}

@Composable
private fun Key(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        Box(Modifier.size(11.dp).background(color, CircleShape))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Quiet(text: String) =
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun RouteTripsCard(trips: Int, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    ContentCard(modifier, onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l)) {
            IconDisc(R.drawable.ic_repeat, size = 44.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.route_songs), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.route_songs_text, trips),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                painterResource(R.drawable.ic_chevron_right), null, Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun WeatherCard(samples: List<WeatherSample>, zoneId: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    ContentCard(modifier) {
        Text(stringResource(R.string.weather_title), style = MaterialTheme.typography.titleMedium)
        Text(
            formatWeather(context, samples).orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            Modifier.fillMaxWidth().padding(top = Space.l, bottom = Space.s),
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            samples.forEach { sample ->
                Column(
                    Modifier.weight(1f).semantics(mergeDescendants = true) {},
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Space.xs),
                ) {
                    Icon(
                        painterResource(weatherIcon(sample)), sample.condition?.let { stringResource(it.label) },
                        Modifier.size(28.dp), tint = palette.warm,
                    )
                    Text(
                        stringResource(R.string.temperature, sample.temperatureC.roundToInt()),
                        style = MaterialTheme.typography.titleMedium.tabular(),
                    )
                    Text(
                        formatTime(sample.timeMs, zoneId),
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
        WeatherCredit()
    }
}

/** For a journey without weather: a way to turn it on, or how looking it up is going. */
@Composable
internal fun WeatherOffer(state: WeatherUiState, actions: RecapActions, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.m)) {
        SectionTitle(stringResource(if (state.isOn) R.string.weather_title else R.string.weather_offer))
        when {
            !state.isOn -> {
                Quiet(stringResource(R.string.weather_switch_text))
                SecondaryButton(
                    stringResource(R.string.weather_turn_on), actions.turnOnWeather, Modifier.fillMaxWidth(),
                    R.drawable.ic_partly_cloudy_day,
                )
            }

            state.isLoading -> Row(
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Quiet(stringResource(R.string.weather_loading))
            }

            state.failed -> {
                Quiet(stringResource(R.string.weather_failed))
                SecondaryButton(stringResource(R.string.action_try_again), actions.retryWeather, Modifier.fillMaxWidth())
            }
        }
    }
}
