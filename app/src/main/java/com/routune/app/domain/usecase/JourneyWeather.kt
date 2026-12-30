package com.routune.app.domain.usecase

import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.JourneyDetails
import com.routune.app.domain.model.JourneyStatus
import com.routune.app.domain.model.WeatherSample
import com.routune.app.domain.repository.JourneyRepository
import com.routune.app.domain.repository.SettingsRepository
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/** A rough place, and the full hour nearest to when the user was there. */
data class WeatherMoment(val place: GeoPoint, val timeMs: Long)

/** Asks a weather service what the weather was. Null when there is no answer, for example without a connection. */
interface WeatherSource {
    suspend fun weather(moments: List<WeatherMoment>): List<WeatherSample>?
}

enum class WeatherResult { NOT_ASKED, SAVED, UNAVAILABLE }

/** Adds the weather to a finished journey, once, and only if the user has turned that on. */
class JourneyWeather @Inject constructor(
    private val journeys: JourneyRepository,
    private val settings: SettingsRepository,
    private val source: WeatherSource,
) {
    suspend fun fetch(details: JourneyDetails): WeatherResult {
        val journey = details.journey
        if (!settings.settings.first().weatherEnabled) return WeatherResult.NOT_ASKED
        // A demo journey never happened, so it had no weather.
        if (journey.isDemo || journey.status != JourneyStatus.FINISHED) return WeatherResult.NOT_ASKED
        if (details.weather.isNotEmpty() || details.points.isEmpty()) return WeatherResult.NOT_ASKED
        val samples = source.weather(weatherMoments(details))
        if (samples.isNullOrEmpty()) return WeatherResult.UNAVAILABLE
        journeys.saveWeather(journey.id, samples)
        return WeatherResult.SAVED
    }
}

private const val HOUR_MS = 3_600_000L
private const val MAX_MOMENTS = 6

/** The start, the end, and up to four hours in between, each no more exact than about 11 km. */
fun weatherMoments(details: JourneyDetails): List<WeatherMoment> {
    val points = details.points
    if (points.isEmpty()) return emptyList()
    val first = points.first().timeMs
    val last = points.last().timeMs
    val stops = ((last - first) / HOUR_MS).toInt().coerceIn(1, MAX_MOMENTS - 1)
    return (0..stops).map { first + (last - first) * it / stops }.map { at ->
        val found = points.binarySearch { it.timeMs.compareTo(at) }
        val nearest = points[(if (found >= 0) found else -found - 1).coerceAtMost(points.lastIndex)]
        WeatherMoment(
            GeoPoint(rough(nearest.latitude), rough(nearest.longitude)),
            Math.floorDiv(at + HOUR_MS / 2, HOUR_MS) * HOUR_MS,
        )
    }.distinctBy { it.timeMs }
}

private fun rough(degrees: Double) = (degrees * 10).roundToInt() / 10.0
