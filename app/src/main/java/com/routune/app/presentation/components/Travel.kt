package com.routune.app.presentation.components

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.routune.app.R
import com.routune.app.domain.model.TravelType
import com.routune.app.domain.model.WeatherCondition
import com.routune.app.domain.model.WeatherSample
import com.routune.app.presentation.theme.LocalPalette
import com.routune.app.presentation.theme.Space
import kotlin.math.roundToInt

val TravelType.icon: Int
    @DrawableRes get() = when (this) {
        TravelType.CAR -> R.drawable.ic_directions_car
        TravelType.BIKE -> R.drawable.ic_two_wheeler
        TravelType.WALK -> R.drawable.ic_directions_walk
        TravelType.TRAIN -> R.drawable.ic_train
    }

val TravelType.label: Int
    @StringRes get() = when (this) {
        TravelType.CAR -> R.string.travel_car
        TravelType.BIKE -> R.string.travel_bike
        TravelType.WALK -> R.string.travel_walk
        TravelType.TRAIN -> R.string.travel_train
    }

/** "By car", to follow a date or a time. */
val TravelType.phrase: Int
    @StringRes get() = when (this) {
        TravelType.CAR -> R.string.by_car
        TravelType.BIKE -> R.string.by_bike
        TravelType.WALK -> R.string.by_walk
        TravelType.TRAIN -> R.string.by_train
    }

/** Choosing the chosen one again takes it back, because saying nothing is fine too. */
@Composable
fun TravelTypePicker(selected: TravelType?, onSelect: (TravelType?) -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val colors = MaterialTheme.colorScheme
    val question = stringResource(R.string.travel_question)
    Row(
        modifier.widthIn(max = 420.dp).fillMaxWidth().selectableGroup().semantics { contentDescription = question },
        horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        TravelType.entries.forEach { type ->
            val isSelected = type == selected
            Column(
                Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.medium)
                    .background(if (isSelected) colors.primaryContainer else palette.card)
                    .selectable(isSelected, role = Role.RadioButton) { onSelect(type.takeUnless { isSelected }) }
                    .padding(vertical = Space.m, horizontal = Space.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                val tint = if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant
                Icon(painterResource(type.icon), null, Modifier.size(24.dp), tint = tint)
                Text(stringResource(type.label), color = tint, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

/** A row of short answers, one of them chosen. */
@Composable
fun <T> Segments(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().clip(CircleShape).background(palette.cardRaised).padding(Space.xs).selectableGroup(),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(if (isSelected) colors.primaryContainer else colors.primaryContainer.copy(alpha = 0f))
                    .selectable(isSelected, role = Role.RadioButton) { onSelect(option) }
                    .heightIn(min = 44.dp)
                    .padding(horizontal = Space.s, vertical = Space.s),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(option),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@DrawableRes
fun weatherIcon(sample: WeatherSample): Int = when (sample.condition) {
    WeatherCondition.CLEAR -> if (sample.isDay) R.drawable.ic_sunny else R.drawable.ic_clear_night
    WeatherCondition.PARTLY_CLOUDY -> if (sample.isDay) R.drawable.ic_partly_cloudy_day else R.drawable.ic_cloud
    WeatherCondition.CLOUDY, null -> R.drawable.ic_cloud
    WeatherCondition.FOG -> R.drawable.ic_foggy
    WeatherCondition.RAIN -> R.drawable.ic_rainy
    WeatherCondition.SNOW -> R.drawable.ic_weather_snowy
    WeatherCondition.THUNDERSTORM -> R.drawable.ic_thunderstorm
}

val WeatherCondition.label: Int
    @StringRes get() = when (this) {
        WeatherCondition.CLEAR -> R.string.weather_clear
        WeatherCondition.PARTLY_CLOUDY -> R.string.weather_partly_cloudy
        WeatherCondition.CLOUDY -> R.string.weather_cloudy
        WeatherCondition.FOG -> R.string.weather_fog
        WeatherCondition.RAIN -> R.string.weather_rain
        WeatherCondition.SNOW -> R.string.weather_snow
        WeatherCondition.THUNDERSTORM -> R.string.weather_thunderstorm
    }

/** "24° to 29° · Rain", or null when nothing is known. */
fun formatWeather(context: Context, samples: List<WeatherSample>): String? {
    if (samples.isEmpty()) return null
    val low = samples.minOf { it.temperatureC }.roundToInt()
    val high = samples.maxOf { it.temperatureC }.roundToInt()
    val temperature =
        if (low == high) context.getString(R.string.temperature, low) else context.getString(R.string.temperature_range, low, high)
    // What it was most of the time. A tie goes to the earlier one.
    val usual = samples.mapNotNull { it.condition }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        ?: return temperature
    return context.getString(R.string.pair, temperature, context.getString(usual.label))
}

/** The service's licence asks for this link wherever its data is shown. */
@Composable
fun WeatherCredit(modifier: Modifier = Modifier) {
    val links = LocalUriHandler.current
    Text(
        stringResource(R.string.weather_credit),
        modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button) { links.openUri("https://open-meteo.com/") }
            .padding(vertical = Space.s),
        style = MaterialTheme.typography.labelMedium.copy(textDecoration = TextDecoration.Underline),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
