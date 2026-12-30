package com.routune.app.data.weather

import com.routune.app.di.IoDispatcher
import com.routune.app.domain.TimeSource
import com.routune.app.domain.model.WeatherCondition
import com.routune.app.domain.model.WeatherSample
import com.routune.app.domain.usecase.WeatherMoment
import com.routune.app.domain.usecase.WeatherSource
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.decodeFromJsonElement

/** Fetches one address. Separate from the weather so that tests need no network. */
fun interface HttpText {
    /** @throws IOException when there is no answer, or an answer that says no. */
    fun get(url: String): String
}

class PlainHttpText @Inject constructor() : HttpText {
    override fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            // Android's own name for itself would give away the phone's model.
            connection.setRequestProperty("User-Agent", "Routune")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 15_000
    }
}

/**
 * Weather from Open-Meteo.com, which needs no key or account. It is free for non-commercial use, and its licence
 * (CC BY 4.0) asks for a visible credit with a link.
 *
 * All that is sent are the dates and up to six places, already rounded to about 11 km by the caller. The service
 * says it deletes its logs after 90 days.
 */
class OpenMeteoWeather @Inject constructor(
    private val http: HttpText,
    private val time: TimeSource,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : WeatherSource {
    override suspend fun weather(moments: List<WeatherMoment>): List<WeatherSample>? = withContext(io) {
        if (moments.isEmpty()) return@withContext emptyList()
        try {
            read(http.get(address(moments, time.wallMs())), moments)
        } catch (e: IOException) {
            null
        } catch (e: SerializationException) {
            null
        }
    }

    companion object {
        /** The forecast service also keeps about three months of the past. Older days are in the archive. */
        private const val RECENT_DAYS = 60L
        private const val FIELDS = "temperature_2m,precipitation,weather_code,wind_speed_10m,is_day"
        private val json = Json { ignoreUnknownKeys = true }

        internal fun address(moments: List<WeatherMoment>, nowMs: Long): String {
            val first = day(moments.minOf { it.timeMs })
            val last = day(moments.maxOf { it.timeMs })
            val base = if (first.isBefore(day(nowMs).minusDays(RECENT_DAYS))) {
                "https://archive-api.open-meteo.com/v1/archive"
            } else {
                "https://api.open-meteo.com/v1/forecast"
            }
            return base +
                "?latitude=" + moments.joinToString(",") { it.place.latitude.toString() } +
                "&longitude=" + moments.joinToString(",") { it.place.longitude.toString() } +
                "&start_date=$first&end_date=$last&hourly=$FIELDS&timeformat=unixtime&timezone=GMT"
        }

        /** One place is answered with an object, several with a list in the same order. */
        internal fun read(answer: String, moments: List<WeatherMoment>): List<WeatherSample> {
            val root = json.parseToJsonElement(answer)
            val places = if (root is JsonArray) root.toList() else listOf(root)
            return moments.zip(places).mapNotNull { (moment, place) ->
                val hourly = json.decodeFromJsonElement<Answer>(place).hourly
                val at = hourly.time.indexOf(moment.timeMs / 1_000)
                // An hour the service knows nothing about is left out. It is never filled in from another.
                val temperature = hourly.temperature.getOrNull(at) ?: return@mapNotNull null
                WeatherSample(
                    timeMs = moment.timeMs,
                    temperatureC = temperature,
                    condition = hourly.code.getOrNull(at)?.let(WeatherCondition::ofCode),
                    isDay = hourly.isDay.getOrNull(at) != 0,
                    precipitationMm = hourly.precipitation.getOrNull(at),
                    windKmh = hourly.wind.getOrNull(at),
                )
            }
        }

        private fun day(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
    }

    @Serializable
    private class Answer(val hourly: Hourly)

    @Serializable
    private class Hourly(
        val time: List<Long>,
        @SerialName("temperature_2m") val temperature: List<Double?>,
        val precipitation: List<Double?> = emptyList(),
        @SerialName("weather_code") val code: List<Int?> = emptyList(),
        @SerialName("wind_speed_10m") val wind: List<Double?> = emptyList(),
        @SerialName("is_day") val isDay: List<Int?> = emptyList(),
    )
}
